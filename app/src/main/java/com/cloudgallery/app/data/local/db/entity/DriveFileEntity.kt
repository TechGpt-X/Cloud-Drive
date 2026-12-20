package com.cloudgallery.app.data.local.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "drive_files",
    primaryKeys = ["accountId", "driveFileId"],
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["accountId"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["accountId", "isTrashed", "category", "modifiedTimeMs"]),
        Index(value = ["accountId", "parentFolderId", "isTrashed"]),
        Index(value = ["md5Checksum", "sizeBytes"]),
        Index(value = ["name"]),
        Index(value = ["isFavouriteLocal"]),
        Index(value = ["cacheState"])
    ]
)
data class DriveFileEntity(
    val accountId: String,
    val driveFileId: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val category: String,
    val sizeBytes: Long,
    val parentFolderId: String?,
    val parentFolderName: String?,
    val createdTimeMs: Long,
    val modifiedTimeMs: Long,
    val thumbnailLink: String?,
    val hasThumbnail: Boolean,
    val md5Checksum: String?,
    val sha256Checksum: String?, // Added in DB v2 via MIGRATION_1_2
    val isFolder: Boolean,
    val isTrashed: Boolean,
    val isStarredRemote: Boolean,
    val isFavouriteLocal: Boolean,
    val widthPx: Int?,
    val heightPx: Int?,
    val durationMs: Long?,
    val cacheState: String,
    val offlineLocalPath: String?,
    val offlineSizeBytes: Long,
    val backupState: String,
    val syncState: String,
    val lastOpenedMs: Long?,
    val webViewLink: String?,
    val isGoogleWorkspaceDoc: Boolean
)
