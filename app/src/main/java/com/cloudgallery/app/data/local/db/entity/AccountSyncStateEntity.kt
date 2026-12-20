package com.cloudgallery.app.data.local.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "account_sync_states",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["accountId"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class AccountSyncStateEntity(
    @PrimaryKey
    val accountId: String,
    val changesPageToken: String?,
    val nextListPageToken: String?,
    val lastSyncEpochMs: Long,
    val lastFullSyncEpochMs: Long,
    val syncInProgress: Boolean,
    val indexedFileCount: Int,
    val lastError: String?
)
