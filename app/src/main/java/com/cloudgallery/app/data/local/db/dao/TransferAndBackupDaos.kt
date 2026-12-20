package com.cloudgallery.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.cloudgallery.app.data.local.db.entity.BackupRecordEntity
import com.cloudgallery.app.data.local.db.entity.TransferJobEntity
import com.cloudgallery.app.data.local.db.entity.VaultItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfer_jobs ORDER BY updatedAtMs DESC")
    fun observeAllTransfers(): Flow<List<TransferJobEntity>>

    @Query("SELECT * FROM transfer_jobs WHERE status IN ('QUEUED', 'RUNNING', 'PAUSED', 'VERIFYING') ORDER BY createdAtMs ASC")
    fun observeActiveTransfers(): Flow<List<TransferJobEntity>>

    @Query("SELECT * FROM transfer_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getJob(jobId: String): TransferJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: TransferJobEntity)

    @Query(
        """
        UPDATE transfer_jobs
        SET transferredBytes = :transferredBytes,
            totalBytes = :totalBytes,
            status = :status,
            resumableSessionUri = COALESCE(:sessionUri, resumableSessionUri),
            driveFileId = COALESCE(:driveFileId, driveFileId),
            errorMessage = :errorMessage,
            updatedAtMs = :updatedAtMs
        WHERE jobId = :jobId
        """
    )
    suspend fun updateProgress(
        jobId: String,
        transferredBytes: Long,
        totalBytes: Long,
        status: String,
        sessionUri: String?,
        driveFileId: String?,
        errorMessage: String?,
        updatedAtMs: Long
    )

    @Query("UPDATE transfer_jobs SET status = :status, updatedAtMs = :updatedAtMs WHERE jobId = :jobId")
    suspend fun updateStatus(jobId: String, status: String, updatedAtMs: Long)

    @Query("DELETE FROM transfer_jobs WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinishedHistory()
}

@Dao
interface BackupRecordDao {
    @Query("SELECT * FROM backup_records ORDER BY COALESCE(verifiedAtMs, 0) DESC")
    fun observeAllRecords(): Flow<List<BackupRecordEntity>>

    @Query("SELECT * FROM backup_records WHERE localUri = :localUri LIMIT 1")
    suspend fun getByLocalUri(localUri: String): BackupRecordEntity?

    @Query("SELECT * FROM backup_records WHERE status = 'VERIFIED' AND localDeletedAtMs IS NULL")
    suspend fun getVerifiedPendingDeletion(): List<BackupRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: BackupRecordEntity)

    @Query("UPDATE backup_records SET status = :status, localDeletedAtMs = :deletedAtMs, errorMessage = :error WHERE recordId = :recordId")
    suspend fun updateAfterDelete(recordId: String, status: String, deletedAtMs: Long?, error: String?)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_items ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE vaultId = :vaultId LIMIT 1")
    suspend fun getItem(vaultId: String): VaultItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE vaultId = :vaultId")
    suspend fun delete(vaultId: String)
}
