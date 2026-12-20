package com.cloudgallery.app.data.repository

import com.cloudgallery.app.data.local.db.dao.AccountDao
import com.cloudgallery.app.data.local.db.dao.AccountWithSyncRow
import com.cloudgallery.app.data.local.db.dao.TransferDao
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.remote.GoogleAuthManager
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.AuthState
import com.cloudgallery.app.domain.model.TransferDirection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

class AccountRepository(
    private val accountDao: AccountDao,
    private val transferDao: TransferDao,
    private val prefsRepo: UserPreferencesRepository,
    private val googleAuthManager: GoogleAuthManager,
    private val cacheRepository: CacheRepository
) {
    fun observeAccounts(): Flow<List<AccountSummary>> {
        return combine(
            accountDao.observeAccountsWithSync(),
            transferDao.observeActiveTransfers()
        ) { rows, activeTransfers ->
            val uploadsByAcc = activeTransfers
                .filter { it.direction == TransferDirection.UPLOAD.name }
                .groupingBy { it.accountId }.eachCount()
            val downloadsByAcc = activeTransfers
                .filter { it.direction == TransferDirection.DOWNLOAD.name }
                .groupingBy { it.accountId }.eachCount()

            rows.map { row ->
                row.toAccountSummary(
                    activeUploads = uploadsByAcc[row.account.accountId] ?: 0,
                    activeDownloads = downloadsByAcc[row.account.accountId] ?: 0
                )
            }
        }
    }

    suspend fun setDefaultAccount(accountId: String) {
        accountDao.setDefaultAccount(accountId)
        prefsRepo.setDefaultAccountId(accountId)
        prefsRepo.setSelectedAccountId(accountId)
    }

    suspend fun selectAccount(accountId: String?) {
        prefsRepo.setSelectedAccountId(accountId)
    }

    suspend fun disconnectAccount(accountId: String, clearLocalOfflineFiles: Boolean) {
        val prefs = prefsRepo.preferences.first()
        googleAuthManager.disconnectAccount(accountId)
        if (clearLocalOfflineFiles) {
            cacheRepository.removeOfflineFilesForAccount(accountId)
        }
        val remaining = accountDao.getAllAccounts()
        if (prefs.selectedAccountId == accountId) {
            prefsRepo.setSelectedAccountId(remaining.firstOrNull()?.accountId)
        }
        if (prefs.defaultAccountId == accountId) {
            prefsRepo.setDefaultAccountId(remaining.firstOrNull()?.accountId)
        }
    }

    private fun AccountWithSyncRow.toAccountSummary(
        activeUploads: Int,
        activeDownloads: Int
    ): AccountSummary {
        val auth = runCatching { AuthState.valueOf(account.authState) }.getOrDefault(AuthState.CONNECTED)
        return AccountSummary(
            accountId = account.accountId,
            email = account.email,
            displayName = account.displayName,
            photoUrl = account.photoUrl,
            totalQuotaBytes = account.totalQuotaBytes,
            usedBytes = account.usedBytes,
            usedInDriveBytes = account.usedInDriveBytes,
            usedInTrashBytes = account.usedInTrashBytes,
            isDefault = account.isDefault,
            authState = auth,
            lastError = account.lastError ?: syncLastError,
            lastSyncEpochMs = lastSyncEpochMs ?: 0L,
            syncInProgress = syncInProgress == true,
            indexedFileCount = indexedFileCount ?: 0,
            activeUploadCount = activeUploads,
            activeDownloadCount = activeDownloads
        )
    }
}
