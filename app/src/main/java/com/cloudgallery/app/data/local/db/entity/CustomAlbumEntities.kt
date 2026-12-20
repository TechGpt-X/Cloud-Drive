package com.cloudgallery.app.data.local.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "custom_albums")
data class CustomAlbumEntity(
    @PrimaryKey
    val albumId: String,
    val name: String,
    val description: String,
    val accountId: String?,
    val driveFolderId: String?,
    val createdAtMs: Long,
    val coverAccountId: String?,
    val coverDriveFileId: String?
)

@Entity(
    tableName = "custom_album_items",
    primaryKeys = ["albumId", "accountId", "driveFileId"],
    indices = [
        Index(value = ["accountId", "driveFileId"])
    ]
)
data class CustomAlbumItemEntity(
    val albumId: String,
    val accountId: String,
    val driveFileId: String,
    val addedAtMs: Long
)
