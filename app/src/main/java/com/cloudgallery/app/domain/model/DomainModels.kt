package com.cloudgallery.app.domain.model

data class FileIdentity(
    val accountId: String,
    val driveFileId: String
)

data class FileItem(
    val accountId: String,
    val driveFileId: String,
    val accountEmail: String,
    val accountDisplayName: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val parentFolderId: String?,
    val parentFolderName: String?,
    val createdTimeMs: Long,
    val modifiedTimeMs: Long,
    val thumbnailLink: String?,
    val hasThumbnail: Boolean,
    val md5Checksum: String?,
    val sha256Checksum: String?,
    val isFolder: Boolean,
    val isTrashed: Boolean,
    val isFavourite: Boolean,
    val widthPx: Int?,
    val heightPx: Int?,
    val durationMs: Long?,
    val cacheState: CacheState,
    val offlineLocalPath: String?,
    val offlineSizeBytes: Long,
    val backupState: BackupState,
    val lastOpenedMs: Long?,
    val webViewLink: String?,
    val isGoogleWorkspaceDoc: Boolean
) {
    val identity: FileIdentity get() = FileIdentity(accountId, driveFileId)
    val isPdf: Boolean get() = mimeType.equals("application/pdf", ignoreCase = true) || extension == "pdf"
    val isImage: Boolean get() = category == FileCategory.IMAGE
    val isVideo: Boolean get() = category == FileCategory.VIDEO
    val isApk: Boolean get() = category == FileCategory.APK
    val isArchive: Boolean get() = category == FileCategory.ARCHIVE
}

data class AccountSummary(
    val accountId: String,
    val email: String,
    val displayName: String,
    val photoUrl: String?,
    val totalQuotaBytes: Long,
    val usedBytes: Long,
    val usedInDriveBytes: Long,
    val usedInTrashBytes: Long,
    val isDefault: Boolean,
    val authState: AuthState,
    val lastError: String?,
    val lastSyncEpochMs: Long,
    val syncInProgress: Boolean,
    val indexedFileCount: Int,
    val activeUploadCount: Int = 0,
    val activeDownloadCount: Int = 0
) {
    val availableBytes: Long
        get() = if (totalQuotaBytes > 0) (totalQuotaBytes - usedBytes).coerceAtLeast(0L) else 0L
}

enum class DuplicateMatchType(val label: String) {
    EXACT_HASH("Exact content match (checksum + size)"),
    NAME_AND_SIZE("Same filename & size (content unverified)")
}

data class DuplicateGroup(
    val groupKey: String,
    val matchType: DuplicateMatchType,
    val sizeBytes: Long,
    val files: List<FileItem>
) {
    val reclaimableBytes: Long
        get() = if (files.size > 1) sizeBytes * (files.size - 1) else 0L
}

data class LocalMediaItem(
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateModifiedMs: Long,
    val localMd5: String?,
    val localSha256: String?,
    val backupState: BackupState,
    val linkedAccountId: String?,
    val linkedDriveFileId: String?,
    val errorMessage: String? = null
)

data class ApkPackageDetails(
    val fileName: String,
    val sizeBytes: Long,
    val packageName: String?,
    val versionName: String?,
    val versionCode: Long?,
    val appLabel: String?,
    val localPath: String,
    val hasIcon: Boolean
)

data class StorageBreakdown(
    val accountId: String,
    val accountEmail: String,
    val totalQuotaBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long,
    val categorySizes: Map<FileCategory, Long>,
    val largestFiles: List<FileItem>
)

data class CacheStats(
    val thumbnailBytes: Long,
    val previewBytes: Long,
    val offlineBytes: Long,
    val offlineFileCount: Int
) {
    val totalCacheOnlyBytes: Long get() = thumbnailBytes + previewBytes
    val totalAllBytes: Long get() = thumbnailBytes + previewBytes + offlineBytes
}

data class CustomAlbumSummary(
    val albumId: String,
    val name: String,
    val description: String,
    val accountId: String?,
    val driveFolderId: String?,
    val itemCount: Int,
    val coverAccountId: String?,
    val coverDriveFileId: String?,
    val coverThumbnailLink: String?
)

data class ClipboardOperation(
    val isCut: Boolean,
    val sourceAccountId: String,
    val items: List<FileItem>
)

data class CloudGalleryError(
    val message: String,
    val isAuthExpired: Boolean = false,
    val accountId: String? = null
)
