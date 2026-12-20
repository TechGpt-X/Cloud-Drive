package com.cloudgallery.app.data.local.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey
    val accountId: String,
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val totalQuotaBytes: Long,
    val usedBytes: Long,
    val usedInDriveBytes: Long,
    val usedInTrashBytes: Long,
    val isDefault: Boolean,
    val authState: String,
    val lastError: String?,
    val grantedScopes: String,
    val addedAtEpochMs: Long
)
