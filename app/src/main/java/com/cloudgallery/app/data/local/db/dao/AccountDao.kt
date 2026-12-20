package com.cloudgallery.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.cloudgallery.app.data.local.db.entity.AccountEntity
import com.cloudgallery.app.data.local.db.entity.AccountSyncStateEntity
import kotlinx.coroutines.flow.Flow

data class AccountWithSyncRow(
    @Embedded val account: AccountEntity,
    val changesPageToken: String?,
    val nextListPageToken: String?,
    val lastSyncEpochMs: Long?,
    val lastFullSyncEpochMs: Long?,
    val syncInProgress: Boolean?,
    val indexedFileCount: Int?,
    val syncLastError: String?
)

@Dao
interface AccountDao {
    @Query(
        """
        SELECT a.*, s.changesPageToken, s.nextListPageToken, s.lastSyncEpochMs,
               s.lastFullSyncEpochMs, s.syncInProgress, s.indexedFileCount,
               s.lastError AS syncLastError
        FROM accounts a
        LEFT JOIN account_sync_states s ON a.accountId = s.accountId
        ORDER BY a.isDefault DESC, a.addedAtEpochMs ASC
        """
    )
    fun observeAccountsWithSync(): Flow<List<AccountWithSyncRow>>

    @Query("SELECT * FROM accounts ORDER BY isDefault DESC, addedAtEpochMs ASC")
    suspend fun getAllAccounts(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE accountId = :accountId LIMIT 1")
    suspend fun getAccount(accountId: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE email = :email LIMIT 1")
    suspend fun getAccountByEmail(email: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: AccountEntity)

    @Query("UPDATE accounts SET isDefault = CASE WHEN accountId = :accountId THEN 1 ELSE 0 END")
    suspend fun setDefaultAccount(accountId: String)

    @Query(
        """
        UPDATE accounts
        SET totalQuotaBytes = :totalQuotaBytes,
            usedBytes = :usedBytes,
            usedInDriveBytes = :usedInDriveBytes,
            usedInTrashBytes = :usedInTrashBytes,
            displayName = :displayName,
            photoUrl = :photoUrl,
            authState = 'CONNECTED',
            lastError = NULL
        WHERE accountId = :accountId
        """
    )
    suspend fun updateAccountProfileAndQuota(
        accountId: String,
        displayName: String,
        photoUrl: String?,
        totalQuotaBytes: Long,
        usedBytes: Long,
        usedInDriveBytes: Long,
        usedInTrashBytes: Long
    )

    @Query("UPDATE accounts SET authState = :authState, lastError = :lastError WHERE accountId = :accountId")
    suspend fun updateAuthState(accountId: String, authState: String, lastError: String?)

    @Query("DELETE FROM accounts WHERE accountId = :accountId")
    suspend fun deleteAccount(accountId: String)

    @Query("SELECT * FROM account_sync_states WHERE accountId = :accountId LIMIT 1")
    suspend fun getSyncState(accountId: String): AccountSyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(syncState: AccountSyncStateEntity)

    @Query("UPDATE account_sync_states SET syncInProgress = :inProgress, lastError = :error WHERE accountId = :accountId")
    suspend fun setSyncInProgress(accountId: String, inProgress: Boolean, error: String? = null)

    @Transaction
    suspend fun upsertAccountAndInitSync(account: AccountEntity) {
        upsertAccount(account)
        if (getSyncState(account.accountId) == null) {
            upsertSyncState(
                AccountSyncStateEntity(
                    accountId = account.accountId,
                    changesPageToken = null,
                    nextListPageToken = null,
                    lastSyncEpochMs = 0L,
                    lastFullSyncEpochMs = 0L,
                    syncInProgress = false,
                    indexedFileCount = 0,
                    lastError = null
                )
            )
        }
    }
}
