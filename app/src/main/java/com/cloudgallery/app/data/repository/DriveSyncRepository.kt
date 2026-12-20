package com.cloudgallery.app.data.repository

import com.cloudgallery.app.data.local.db.dao.AccountDao
import com.cloudgallery.app.data.local.db.dao.DriveFileDao
import com.cloudgallery.app.data.local.db.entity.AccountSyncStateEntity
import com.cloudgallery.app.data.local.db.entity.DriveFileEntity
import com.cloudgallery.app.data.remote.AccountAuthExpiredException
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.remote.DriveApiException
import com.cloudgallery.app.data.remote.toEntity
import com.cloudgallery.app.domain.model.AuthState
import com.cloudgallery.app.security.DiagnosticLogger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

class DriveSyncRepository(
    private val accountDao: AccountDao,
    private val driveFileDao: DriveFileDao,
    private val driveApiClient: DriveApiClient,
    private val logger: DiagnosticLogger
) {
    private val accountLocks = ConcurrentHashMap<String, Mutex>()

    private fun lockFor(accountId: String): Mutex =
        accountLocks.getOrPut(accountId) { Mutex() }

    /**
     * Syncs every connected account independently. One failing or auth-expired account
     * never interrupts synchronization of other connected accounts.
     */
    suspend fun syncAllConnectedAccounts(forceFull: Boolean = false): Map<String, Result<Int>> =
        coroutineScope {
            val accounts = accountDao.getAllAccounts()
            accounts.map { account ->
                async {
                    account.accountId to syncAccount(account.accountId, forceFull)
                }
            }.awaitAll().toMap()
        }

    suspend fun syncAccount(accountId: String, forceFull: Boolean = false): Result<Int> {
        val mutex = lockFor(accountId)
        if (!mutex.tryLock()) {
            return Result.success(0)
        }
        return try {
            performSyncLocked(accountId, forceFull)
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun performSyncLocked(accountId: String, forceFull: Boolean): Result<Int> {
        val account = accountDao.getAccount(accountId)
            ?: return Result.failure(IllegalArgumentException("Account not found: $accountId"))

        val currentSync = accountDao.getSyncState(accountId) ?: AccountSyncStateEntity(
            accountId = accountId,
            changesPageToken = null,
            nextListPageToken = null,
            lastSyncEpochMs = 0L,
            lastFullSyncEpochMs = 0L,
            syncInProgress = false,
            indexedFileCount = 0,
            lastError = null
        )

        accountDao.upsertSyncState(currentSync.copy(syncInProgress = true, lastError = null))

        return try {
            val about = driveApiClient.getAbout(accountId)
            accountDao.updateAccountProfileAndQuota(
                accountId = accountId,
                displayName = about.displayName.ifBlank { account.displayName },
                photoUrl = about.photoLink ?: account.photoUrl,
                totalQuotaBytes = about.limitBytes,
                usedBytes = about.usageBytes,
                usedInDriveBytes = about.usageInDriveBytes,
                usedInTrashBytes = about.usageInTrashBytes
            )

            val existingFolders = driveFileDao.getFolderNames(accountId)
                .associate { it.driveFileId to it.name }
                .toMutableMap()

            val canIncremental = !forceFull && !currentSync.changesPageToken.isNullOrBlank()
            val (newPageToken, upsertedCount, fullTimestamp) = if (canIncremental) {
                runIncrementalSync(accountId, currentSync.changesPageToken!!, existingFolders)
            } else {
                runFullSync(accountId, existingFolders)
            }

            val totalIndexed = driveFileDao.countNonTrashedForAccount(accountId)
            val now = System.currentTimeMillis()
            accountDao.upsertSyncState(
                currentSync.copy(
                    changesPageToken = newPageToken,
                    nextListPageToken = null,
                    lastSyncEpochMs = now,
                    lastFullSyncEpochMs = if (fullTimestamp > 0L) fullTimestamp else currentSync.lastFullSyncEpochMs,
                    syncInProgress = false,
                    indexedFileCount = totalIndexed,
                    lastError = null
                )
            )
            logger.i("DriveSyncRepository", "Synced $accountId ($upsertedCount updates, total=$totalIndexed)")
            Result.success(upsertedCount)
        } catch (authEx: AccountAuthExpiredException) {
            accountDao.updateAuthState(accountId, AuthState.AUTH_EXPIRED.name, authEx.message)
            accountDao.upsertSyncState(
                currentSync.copy(syncInProgress = false, lastError = authEx.message)
            )
            Result.failure(authEx)
        } catch (apiEx: DriveApiException) {
            if (apiEx.isAuthExpired) {
                accountDao.updateAuthState(accountId, AuthState.AUTH_EXPIRED.name, apiEx.message)
            } else {
                accountDao.updateAuthState(accountId, AuthState.ERROR.name, apiEx.message)
            }
            accountDao.upsertSyncState(
                currentSync.copy(syncInProgress = false, lastError = apiEx.message)
            )
            Result.failure(apiEx)
        } catch (t: Throwable) {
            logger.e("DriveSyncRepository", "Sync failed for $accountId", t)
            accountDao.upsertSyncState(
                currentSync.copy(syncInProgress = false, lastError = t.message ?: "Sync failed")
            )
            Result.failure(t)
        }
    }

    private suspend fun runFullSync(
        accountId: String,
        folderNames: MutableMap<String, String>
    ): Triple<String, Int, Long> {
        val startToken = driveApiClient.getChangesStartPageToken(accountId)
        val seenIds = HashSet<String>()
        var pageToken: String? = null
        var totalUpdated = 0

        do {
            val page = driveApiClient.listFiles(accountId = accountId, pageToken = pageToken, pageSize = 200)
            for (dto in page.files) {
                if (dto.mimeType == "application/vnd.google-apps.folder") {
                    folderNames[dto.id] = dto.name
                }
            }
            val entities = ArrayList<DriveFileEntity>(page.files.size)
            for (dto in page.files) {
                seenIds.add(dto.id)
                val existing = driveFileDao.getFile(accountId, dto.id)
                entities.add(dto.toEntity(accountId, existing, folderNames))
            }
            if (entities.isNotEmpty()) {
                driveFileDao.upsertAll(entities)
                totalUpdated += entities.size
            }
            pageToken = page.nextPageToken
        } while (!pageToken.isNullOrBlank())

        driveFileDao.pruneRemovedAfterFullSync(accountId, seenIds)
        return Triple(startToken, totalUpdated, System.currentTimeMillis())
    }

    private suspend fun runIncrementalSync(
        accountId: String,
        startPageToken: String,
        folderNames: MutableMap<String, String>
    ): Triple<String, Int, Long> {
        var token: String? = startPageToken
        var latestStartToken = startPageToken
        var changeCount = 0

        while (!token.isNullOrBlank()) {
            val resp = driveApiClient.listChanges(accountId, token)
            val toUpsert = mutableListOf<DriveFileEntity>()
            for (change in resp.changes) {
                if (change.removed || change.file == null) {
                    driveFileDao.deleteByIdentity(accountId, change.fileId)
                    changeCount++
                } else {
                    val dto = change.file
                    if (dto.mimeType == "application/vnd.google-apps.folder") {
                        folderNames[dto.id] = dto.name
                    }
                    val existing = driveFileDao.getFile(accountId, dto.id)
                    toUpsert.add(dto.toEntity(accountId, existing, folderNames))
                    changeCount++
                }
            }
            if (toUpsert.isNotEmpty()) {
                driveFileDao.upsertAll(toUpsert)
            }
            if (!resp.newStartPageToken.isNullOrBlank()) {
                latestStartToken = resp.newStartPageToken
            }
            token = resp.nextPageToken
        }
        return Triple(latestStartToken, changeCount, 0L)
    }
}
