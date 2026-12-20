package com.cloudgallery.app.data.local.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transfer_jobs",
    indices = [
        Index(value = ["status", "direction"]),
        Index(value = ["accountId", "createdAtMs"])
    ]
)
data class TransferJobEntity(
    @PrimaryKey
    val jobId: String,
    val direction: String,
    val accountId: String,
    val driveFileId: String?,
    val parentFolderId: String?,
    val localUriOrPath: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val status: String,
    val resumableSessionUri: String?,
    val errorMessage: String?,
    val verifyBackup: Boolean,
    val saveToPublicMediaStore: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val workRequestId: String?
)

@Entity(
    tableName = "backup_records",
    indices = [
        Index(value = ["localUri"]),
        Index(value = ["accountId", "driveFileId"]),
        Index(value = ["localSha256"])
    ]
)
data class BackupRecordEntity(
    @PrimaryKey
    val recordId: String,
    val accountId: String,
    val driveFileId: String?,
    val localUri: String,
    val localDisplayName: String,
    val localSizeBytes: Long,
    val localMd5: String?,
    val localSha256: String?,
    val remoteMd5: String?,
    val status: String,
    val verifiedAtMs: Long?,
    val localDeletedAtMs: Long?,
    val errorMessage: String?
)

@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey
    val vaultId: String,
    val originalName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val encryptedFilePath: String,
    val createdAtMs: Long,
    val sha256: String
)
