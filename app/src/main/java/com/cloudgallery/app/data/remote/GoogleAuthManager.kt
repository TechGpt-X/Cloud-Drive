package com.cloudgallery.app.data.remote

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.cloudgallery.app.data.local.db.dao.AccountDao
import com.cloudgallery.app.data.local.db.entity.AccountEntity
import com.cloudgallery.app.domain.model.AuthState
import com.cloudgallery.app.security.DiagnosticLogger
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

interface AccountTokenProvider {
    suspend fun getAccessToken(accountId: String): String
    suspend fun invalidateToken(accountId: String, token: String)
}

class AccountAuthExpiredException(
    val accountId: String,
    val recoveryIntent: Intent?,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

class GoogleAuthManager(
    private val context: Context,
    private val accountDao: AccountDao,
    private val logger: DiagnosticLogger
) : AccountTokenProvider {

    companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
        private const val OAUTH_SCOPE_STRING = "oauth2:$DRIVE_SCOPE"
        private const val TOKEN_TTL_MS = 45 * 60 * 1000L
    }

    private data class CachedToken(val token: String, val expiresAtMs: Long)

    private val tokenCache = ConcurrentHashMap<String, CachedToken>()
    private val _recoveryIntents = MutableStateFlow<Map<String, Intent>>(emptyMap())
    val recoveryIntents: StateFlow<Map<String, Intent>> = _recoveryIntents.asStateFlow()

    private fun buildSignInClient(): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestProfile()
            .requestScopes(Scope(DRIVE_SCOPE))
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    suspend fun createAddAccountSignInIntent(): Intent {
        val client = buildSignInClient()
        // Sign out the active GoogleSignInClient session before launching picker so
        // the user can select any existing or additional Google account on the device.
        runCatching {
            suspendCancellableCoroutine<Unit> { cont ->
                client.signOut().addOnCompleteListener {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
        return client.signInIntent
    }

    suspend fun handleSignInResult(data: Intent?): Result<AccountEntity> = withContext(Dispatchers.IO) {
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val signInAccount: GoogleSignInAccount = task.getResult(ApiException::class.java)
            val email = signInAccount.email
                ?: return@withContext Result.failure(IllegalStateException("Google account email was not returned."))

            val accountId = normalizeAccountId(email)
            val existing = accountDao.getAccount(accountId)
            val existingAccounts = accountDao.getAllAccounts()

            val entity = AccountEntity(
                accountId = accountId,
                email = email,
                displayName = signInAccount.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore('@'),
                photoUrl = signInAccount.photoUrl?.toString(),
                totalQuotaBytes = existing?.totalQuotaBytes ?: 0L,
                usedBytes = existing?.usedBytes ?: 0L,
                usedInDriveBytes = existing?.usedInDriveBytes ?: 0L,
                usedInTrashBytes = existing?.usedInTrashBytes ?: 0L,
                isDefault = existing?.isDefault ?: existingAccounts.isEmpty(),
                authState = AuthState.CONNECTED.name,
                lastError = null,
                grantedScopes = DRIVE_SCOPE,
                addedAtEpochMs = existing?.addedAtEpochMs ?: System.currentTimeMillis()
            )
            accountDao.upsertAccountAndInitSync(entity)
            _recoveryIntents.update { it - accountId }

            // Immediately prime and verify OAuth token retrieval for this specific account.
            getAccessToken(accountId)
            logger.i("GoogleAuthManager", "Connected account $accountId successfully")
            Result.success(entity)
        } catch (recoverable: UserRecoverableAuthException) {
            logger.w("GoogleAuthManager", "Additional consent required for Drive scope", recoverable)
            Result.failure(recoverable)
        } catch (apiEx: ApiException) {
            logger.e("GoogleAuthManager", "Google Sign-In failed with status=${apiEx.statusCode}", apiEx)
            val detail = when (apiEx.statusCode) {
                10 -> "Developer error (code 10): Verify package name & SHA-1 fingerprint in Google Cloud Console OAuth client."
                12501 -> "Sign-in cancelled."
                12500 -> "Sign-in failed (code 12500): Check OAuth consent screen & test user list in Google Cloud Console."
                7 -> "Network error while contacting Google authentication."
                else -> "Google Sign-In failed (status ${apiEx.statusCode})."
            }
            Result.failure(IllegalStateException(detail, apiEx))
        } catch (t: Throwable) {
            logger.e("GoogleAuthManager", "Unexpected error during sign-in", t)
            Result.failure(t)
        }
    }

    suspend fun onRecoveryConsentResult(accountId: String, granted: Boolean) {
        if (granted) {
            _recoveryIntents.update { it - accountId }
            tokenCache.remove(accountId)
            accountDao.updateAuthState(accountId, AuthState.CONNECTED.name, null)
        } else {
            accountDao.updateAuthState(accountId, AuthState.AUTH_EXPIRED.name, "Drive permission consent was declined.")
        }
    }

    override suspend fun getAccessToken(accountId: String): String = withContext(Dispatchers.IO) {
        val cached = tokenCache[accountId]
        val now = System.currentTimeMillis()
        if (cached != null && now < cached.expiresAtMs) {
            return@withContext cached.token
        }

        val accountEntity = accountDao.getAccount(accountId)
            ?: throw AccountAuthExpiredException(accountId, null, "Account is no longer connected.")

        val androidAccount = Account(accountEntity.email, "com.google")
        try {
            val token = GoogleAuthUtil.getToken(context, androidAccount, OAUTH_SCOPE_STRING)
            tokenCache[accountId] = CachedToken(token, now + TOKEN_TTL_MS)
            if (accountEntity.authState != AuthState.CONNECTED.name) {
                accountDao.updateAuthState(accountId, AuthState.CONNECTED.name, null)
            }
            _recoveryIntents.update { it - accountId }
            token
        } catch (recoverable: UserRecoverableAuthException) {
            tokenCache.remove(accountId)
            val intent = recoverable.intent
            if (intent != null) {
                _recoveryIntents.update { it + (accountId to intent) }
            }
            accountDao.updateAuthState(
                accountId,
                AuthState.AUTH_EXPIRED.name,
                "Google Drive authorization expired or requires consent."
            )
            logger.w("GoogleAuthManager", "Auth expired / consent needed for $accountId")
            throw AccountAuthExpiredException(
                accountId = accountId,
                recoveryIntent = intent,
                message = "Authorization required for ${accountEntity.email}.",
                cause = recoverable
            )
        } catch (t: Throwable) {
            tokenCache.remove(accountId)
            accountDao.updateAuthState(
                accountId,
                AuthState.ERROR.name,
                t.message ?: "Failed to retrieve OAuth token."
            )
            logger.e("GoogleAuthManager", "Token retrieval error for $accountId", t)
            throw AccountAuthExpiredException(
                accountId = accountId,
                recoveryIntent = null,
                message = "Unable to authenticate ${accountEntity.email}: ${t.message}",
                cause = t
            )
        }
    }

    override suspend fun invalidateToken(accountId: String, token: String) = withContext(Dispatchers.IO) {
        tokenCache.remove(accountId)
        runCatching { GoogleAuthUtil.clearToken(context, token) }
        Unit
    }

    suspend fun disconnectAccount(accountId: String) = withContext(Dispatchers.IO) {
        val removed = tokenCache.remove(accountId)
        if (removed != null) {
            runCatching { GoogleAuthUtil.clearToken(context, removed.token) }
        }
        _recoveryIntents.update { it - accountId }
        val wasDefault = accountDao.getAccount(accountId)?.isDefault == true
        accountDao.deleteAccount(accountId)
        if (wasDefault) {
            val remaining = accountDao.getAllAccounts().firstOrNull()
            if (remaining != null) {
                accountDao.setDefaultAccount(remaining.accountId)
            }
        }
        logger.i("GoogleAuthManager", "Disconnected account $accountId and cleared cached token")
    }

    fun normalizeAccountId(email: String): String =
        "google:${email.trim().lowercase(Locale.US)}"
}
