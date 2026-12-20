package com.cloudgallery.app.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.cloudgallery.app.data.local.db.dao.CustomAlbumDao
import com.cloudgallery.app.data.local.db.dao.CustomAlbumWithStatsRow
import com.cloudgallery.app.data.local.db.dao.DriveFileDao
import com.cloudgallery.app.data.local.db.dao.DriveFileWithAccountRow
import com.cloudgallery.app.data.local.db.entity.CustomAlbumEntity
import com.cloudgallery.app.data.local.db.entity.CustomAlbumItemEntity
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.remote.toEntity
import com.cloudgallery.app.domain.model.ApkPackageDetails
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.CacheState
import com.cloudgallery.app.domain.model.CustomAlbumSummary
import com.cloudgallery.app.domain.model.DuplicateGroup
import com.cloudgallery.app.domain.model.DuplicateMatchType
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.PhotosFilterTab
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.domain.model.StorageBreakdown
import com.cloudgallery.app.domain.model.VirtualAlbumType
import com.cloudgallery.app.security.ZipArchiveEntrySummary
import com.cloudgallery.app.security.ZipSafety
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID

class FileRepository(
    private val context: Context,
    private val driveFileDao: DriveFileDao,
    private val customAlbumDao: CustomAlbumDao,
    private val driveApiClient: DriveApiClient,
    private val cacheRepository: CacheRepository
) {
    fun observeGalleryMedia(
        accountId: String?,
        filterTab: PhotosFilterTab,
        sortOrder: SortOrder
    ): Flow<List<FileItem>> {
        val categories = when (filterTab) {
            PhotosFilterTab.ALL_PHOTOS -> listOf(FileCategory.IMAGE.name)
            PhotosFilterTab.VIDEOS -> listOf(FileCategory.VIDEO.name)
            PhotosFilterTab.FAVOURITES -> listOf(FileCategory.IMAGE.name, FileCategory.VIDEO.name)
        }
        return driveFileDao.observeGalleryMedia(
            accountId = accountId,
            categories = categories,
            favouritesOnly = filterTab == PhotosFilterTab.FAVOURITES
        ).map { rows -> sortItems(rows.map { it.toDomain() }, sortOrder) }
    }

    fun observeVirtualAlbumCounts(accountId: String?): Flow<Map<VirtualAlbumType, Int>> {
        return driveFileDao.observeAllNonTrashedFiles(accountId).map { rows ->
            val items = rows.map { it.toDomain() }
            val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            VirtualAlbumType.entries.associateWith { type ->
                items.count { matchesVirtualAlbum(it, type, thirtyDaysAgo) }
            }
        }
    }

    fun observeVirtualAlbumFiles(
        type: VirtualAlbumType,
        accountId: String?,
        sortOrder: SortOrder
    ): Flow<List<FileItem>> {
        return driveFileDao.observeAllNonTrashedFiles(accountId).map { rows ->
            val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            val matched = rows.map { it.toDomain() }.filter { matchesVirtualAlbum(it, type, thirtyDaysAgo) }
            sortItems(matched, sortOrder)
        }
    }

    fun observeFolderChildren(
        accountId: String,
        parentFolderId: String?,
        sortOrder: SortOrder
    ): Flow<List<FileItem>> {
        return driveFileDao.observeFolderChildren(accountId, parentFolderId).map { rows ->
            val folders = rows.filter { it.file.isFolder }.map { it.toDomain() }
            val files = rows.filter { !it.file.isFolder }.map { it.toDomain() }
            sortItems(folders, sortOrder) + sortItems(files, sortOrder)
        }
    }

    fun observeAccountFolders(accountId: String): Flow<List<FileItem>> =
        driveFileDao.observeAccountFolders(accountId).map { rows -> rows.map { it.toDomain() } }

    fun observeSearch(
        accountId: String?,
        query: String,
        category: FileCategory?,
        sortOrder: SortOrder
    ): Flow<List<FileItem>> {
        return driveFileDao.observeSearch(
            accountId = accountId,
            query = query.trim(),
            category = category?.name
        ).map { rows -> sortItems(rows.map { it.toDomain() }, sortOrder) }
    }

    fun observeTrashed(accountId: String?): Flow<List<FileItem>> =
        driveFileDao.observeTrashed(accountId).map { rows -> rows.map { it.toDomain() } }

    fun observeOfflinePinned(accountId: String?): Flow<List<FileItem>> =
        driveFileDao.observeOfflinePinned(accountId).map { rows -> rows.map { it.toDomain() } }

    fun observeRecentlyOpened(accountId: String?): Flow<List<FileItem>> =
        driveFileDao.observeRecentlyOpened(accountId).map { rows -> rows.map { it.toDomain() } }

    fun observeDuplicates(accountId: String?): Flow<List<DuplicateGroup>> {
        return driveFileDao.observeAllNonTrashedFiles(accountId).map { rows ->
            findDuplicateGroups(rows.map { it.toDomain() })
        }
    }

    fun observeCustomAlbums(): Flow<List<CustomAlbumSummary>> =
        customAlbumDao.observeCustomAlbums().map { rows -> rows.map { it.toDomain() } }

    fun observeCustomAlbumFiles(albumId: String, sortOrder: SortOrder): Flow<List<FileItem>> =
        customAlbumDao.observeAlbumFiles(albumId).map { rows -> sortItems(rows.map { it.toDomain() }, sortOrder) }

    fun observeStorageBreakdown(
        accountId: String,
        accountEmail: String,
        totalQuotaBytes: Long,
        usedBytes: Long
    ): Flow<StorageBreakdown> {
        return driveFileDao.observeAllNonTrashedFiles(accountId).map { rows ->
            val items = rows.map { it.toDomain() }
            val byCategory = items.groupBy { it.category }
                .mapValues { (_, list) -> list.sumOf { it.sizeBytes } }
            val largest = items.sortedByDescending { it.sizeBytes }.take(15)
            StorageBreakdown(
                accountId = accountId,
                accountEmail = accountEmail,
                totalQuotaBytes = totalQuotaBytes,
                usedBytes = usedBytes,
                availableBytes = if (totalQuotaBytes > 0) (totalQuotaBytes - usedBytes).coerceAtLeast(0L) else 0L,
                categorySizes = byCategory,
                largestFiles = largest
            )
        }
    }

    suspend fun getFile(accountId: String, driveFileId: String): FileItem? =
        driveFileDao.getFileWithAccount(accountId, driveFileId)?.toDomain()

    suspend fun markOpened(accountId: String, driveFileId: String) {
        driveFileDao.updateLastOpened(accountId, driveFileId, System.currentTimeMillis())
    }

    suspend fun createFolder(accountId: String, name: String, parentFolderId: String?): Result<FileItem> =
        runCatching {
            val dto = driveApiClient.createFolder(accountId, name.trim(), parentFolderId)
            val folders = driveFileDao.getFolderNames(accountId).associate { it.driveFileId to it.name }
            val entity = dto.toEntity(accountId, null, folders)
            driveFileDao.upsert(entity)
            driveFileDao.getFileWithAccount(accountId, entity.driveFileId)?.toDomain()
                ?: error("Created folder could not be indexed")
        }

    suspend fun renameFile(item: FileItem, newName: String): Result<Unit> = runCatching {
        val trimmed = newName.trim()
        require(trimmed.isNotBlank()) { "Filename cannot be blank." }
        val dto = driveApiClient.renameFile(item.accountId, item.driveFileId, trimmed)
        val ext = FileCategory.extractExtension(dto.name)
        val cat = FileCategory.classify(dto.mimeType, dto.name)
        driveFileDao.renameFile(item.accountId, item.driveFileId, dto.name, ext, cat.name)
    }

    suspend fun moveFiles(items: List<FileItem>, targetParentId: String?): Result<Int> = runCatching {
        val destParent = targetParentId?.takeIf { it.isNotBlank() } ?: "root"
        val firstAccountId = items.firstOrNull()?.accountId ?: return@runCatching 0
        val folders = driveFileDao.getFolderNames(firstAccountId).associate { it.driveFileId to it.name }
        var moved = 0
        for (item in items) {
            require(item.accountId == firstAccountId) { "Cannot move files across different accounts directly; copy or upload instead." }
            val existing = driveFileDao.getFile(item.accountId, item.driveFileId)
            val prevParents = listOfNotNull(existing?.parentFolderId)
            val dto = driveApiClient.moveFile(item.accountId, item.driveFileId, destParent, prevParents)
            val newParent = dto.parents.firstOrNull()
            driveFileDao.moveFile(
                accountId = item.accountId,
                driveFileId = item.driveFileId,
                parentFolderId = newParent,
                parentFolderName = newParent?.let { folders[it] }
            )
            moved++
        }
        moved
    }

    suspend fun copyFiles(items: List<FileItem>, targetParentId: String?): Result<Int> = runCatching {
        val destParent = targetParentId?.takeIf { it.isNotBlank() && it != "root" }
        var copied = 0
        for (item in items) {
            val folders = driveFileDao.getFolderNames(item.accountId).associate { it.driveFileId to it.name }
            val copyName = if (item.parentFolderId == destParent) "Copy of ${item.name}" else item.name
            val dto = driveApiClient.copyFile(item.accountId, item.driveFileId, copyName, destParent)
            driveFileDao.upsert(dto.toEntity(item.accountId, null, folders))
            copied++
        }
        copied
    }

    suspend fun trashFiles(items: List<FileItem>): Result<Int> = runCatching {
        var count = 0
        for (item in items) {
            driveApiClient.setTrashed(item.accountId, item.driveFileId, true)
            driveFileDao.setTrashed(item.accountId, item.driveFileId, true)
            count++
        }
        count
    }

    suspend fun restoreFiles(items: List<FileItem>): Result<Int> = runCatching {
        var count = 0
        for (item in items) {
            driveApiClient.setTrashed(item.accountId, item.driveFileId, false)
            driveFileDao.setTrashed(item.accountId, item.driveFileId, false)
            count++
        }
        count
    }

    suspend fun deletePermanently(items: List<FileItem>): Result<Int> = runCatching {
        var count = 0
        for (item in items) {
            driveApiClient.deletePermanently(item.accountId, item.driveFileId)
            driveFileDao.deleteByIdentity(item.accountId, item.driveFileId)
            count++
        }
        count
    }

    suspend fun toggleFavourite(item: FileItem): Result<Boolean> = runCatching {
        val next = !item.isFavourite
        driveApiClient.setStarred(item.accountId, item.driveFileId, next)
        driveFileDao.setFavourite(item.accountId, item.driveFileId, next)
        next
    }

    suspend fun createCustomAlbum(name: String, description: String, accountId: String?): String {
        val id = UUID.randomUUID().toString()
        customAlbumDao.upsertAlbum(
            CustomAlbumEntity(
                albumId = id,
                name = name.trim(),
                description = description.trim(),
                accountId = accountId,
                driveFolderId = null,
                createdAtMs = System.currentTimeMillis(),
                coverAccountId = null,
                coverDriveFileId = null
            )
        )
        return id
    }

    suspend fun addFilesToCustomAlbum(albumId: String, items: List<FileItem>) {
        val now = System.currentTimeMillis()
        items.forEach { item ->
            customAlbumDao.addItem(
                CustomAlbumItemEntity(
                    albumId = albumId,
                    accountId = item.accountId,
                    driveFileId = item.driveFileId,
                    addedAtMs = now
                )
            )
        }
    }

    suspend fun deleteCustomAlbum(albumId: String) {
        customAlbumDao.deleteAllItems(albumId)
        customAlbumDao.deleteAlbum(albumId)
    }

    suspend fun prepareLocalPreviewFile(item: FileItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val offlinePath = item.offlineLocalPath
            if (!offlinePath.isNullOrBlank()) {
                val f = File(offlinePath)
                if (f.exists() && f.length() > 0L) return@runCatching f
            }
            val exportInfo = if (item.isGoogleWorkspaceDoc) FileCategory.exportMimeType(item.mimeType) else null
            val ext = exportInfo?.second ?: item.extension.ifBlank { "bin" }
            val dest = cacheRepository.previewFileFor(item.accountId, item.driveFileId, ext)
            if (!dest.exists() || dest.length() == 0L) {
                driveApiClient.downloadFileRange(
                    accountId = item.accountId,
                    fileId = item.driveFileId,
                    destFile = dest,
                    startByte = 0L,
                    expectedTotalBytes = item.sizeBytes,
                    isWorkspaceExportMime = exportInfo?.first
                )
            }
            dest
        }
    }

    suspend fun stageShareUri(item: FileItem): Result<Pair<Uri, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val exportInfo = if (item.isGoogleWorkspaceDoc) FileCategory.exportMimeType(item.mimeType) else null
            val safeName = item.name.replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "file" }
            val shareName = if (exportInfo != null && !safeName.endsWith(".${exportInfo.second}", true)) {
                "$safeName.${exportInfo.second}"
            } else safeName
            val dest = File(cacheRepository.sharedCacheDir, "${item.driveFileId.take(8)}_$shareName")
            val existingOffline = item.offlineLocalPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            if (existingOffline != null && exportInfo == null) {
                existingOffline.copyTo(dest, overwrite = true)
            } else {
                driveApiClient.downloadFileRange(
                    accountId = item.accountId,
                    fileId = item.driveFileId,
                    destFile = dest,
                    startByte = 0L,
                    expectedTotalBytes = item.sizeBytes,
                    isWorkspaceExportMime = exportInfo?.first
                )
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
            val mime = exportInfo?.first ?: item.mimeType.ifBlank { "application/octet-stream" }
            uri to mime
        }
    }

    suspend fun inspectApk(item: FileItem): Result<Pair<ApkPackageDetails, Bitmap?>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = prepareLocalPreviewFile(item).getOrThrow()
            val pm = context.packageManager
            val flags = PackageManager.GET_META_DATA
            @Suppress("DEPRECATION")
            val info = pm.getPackageArchiveInfo(file.absolutePath, flags)
            var label: String? = null
            var iconBitmap: Bitmap? = null
            if (info?.applicationInfo != null) {
                info.applicationInfo!!.sourceDir = file.absolutePath
                info.applicationInfo!!.publicSourceDir = file.absolutePath
                label = runCatching { pm.getApplicationLabel(info.applicationInfo!!).toString() }.getOrNull()
                iconBitmap = runCatching {
                    val drawable = pm.getApplicationIcon(info.applicationInfo!!)
                    if (drawable is BitmapDrawable) drawable.bitmap
                    else {
                        val bmp = Bitmap.createBitmap(
                            drawable.intrinsicWidth.coerceAtLeast(96),
                            drawable.intrinsicHeight.coerceAtLeast(96),
                            Bitmap.Config.ARGB_8888
                        )
                        val canvas = Canvas(bmp)
                        drawable.setBounds(0, 0, canvas.width, canvas.height)
                        drawable.draw(canvas)
                        bmp
                    }
                }.getOrNull()
            }
            val versionCode = if (info != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
                else @Suppress("DEPRECATION") info.versionCode.toLong()
            } else null

            ApkPackageDetails(
                fileName = item.name,
                sizeBytes = item.sizeBytes,
                packageName = info?.packageName,
                versionName = info?.versionName,
                versionCode = versionCode,
                appLabel = label,
                localPath = file.absolutePath,
                hasIcon = iconBitmap != null
            ) to iconBitmap
        }
    }

    suspend fun inspectZip(item: FileItem): Result<List<ZipArchiveEntrySummary>> = withContext(Dispatchers.IO) {
        runCatching {
            require(item.sizeBytes <= 150L * 1024L * 1024L) {
                "Archive is too large for inline preview (${item.sizeBytes / (1024 * 1024)} MB). Download it instead."
            }
            val file = prepareLocalPreviewFile(item).getOrThrow()
            FileInputStream(file).use { fis ->
                ZipSafety.inspectZipStream(fis)
            }
        }
    }

    companion object {
        fun matchesVirtualAlbum(item: FileItem, type: VirtualAlbumType, thirtyDaysAgoMs: Long): Boolean {
            val lowerName = item.name.lowercase(Locale.US)
            val lowerParent = item.parentFolderName?.lowercase(Locale.US).orEmpty()
            return when (type) {
                VirtualAlbumType.ALL_PHOTOS -> item.category == FileCategory.IMAGE
                VirtualAlbumType.VIDEOS -> item.category == FileCategory.VIDEO
                VirtualAlbumType.SCREENSHOTS -> (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) &&
                    (lowerName.contains("screenshot") || lowerName.contains("screen_") || lowerParent.contains("screenshot"))
                VirtualAlbumType.CAMERA -> (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) &&
                    (lowerParent.contains("camera") || lowerParent.contains("dcim") ||
                        lowerName.startsWith("img_") || lowerName.startsWith("pxl_") ||
                        lowerName.startsWith("vid_") || lowerName.startsWith("mvimg_"))
                VirtualAlbumType.DOWNLOADS -> lowerParent.contains("download")
                VirtualAlbumType.DOCUMENTS -> item.category == FileCategory.DOCUMENT
                VirtualAlbumType.APKS -> item.category == FileCategory.APK
                VirtualAlbumType.FAVOURITES -> item.isFavourite
                VirtualAlbumType.RECENTLY_ADDED -> item.modifiedTimeMs >= thirtyDaysAgoMs
                VirtualAlbumType.LARGE_FILES -> item.sizeBytes >= 25L * 1024L * 1024L
            }
        }

        fun sortItems(items: List<FileItem>, sortOrder: SortOrder): List<FileItem> = when (sortOrder) {
            SortOrder.NEWEST -> items.sortedByDescending { it.modifiedTimeMs }
            SortOrder.OLDEST -> items.sortedBy { it.modifiedTimeMs }
            SortOrder.NAME_ASC -> items.sortedBy { it.name.lowercase(Locale.US) }
            SortOrder.NAME_DESC -> items.sortedByDescending { it.name.lowercase(Locale.US) }
            SortOrder.LARGEST -> items.sortedByDescending { it.sizeBytes }
            SortOrder.SMALLEST -> items.sortedBy { it.sizeBytes }
        }

        /**
         * Groups true content duplicates using verified (md5Checksum + sizeBytes) separately
         * from name+size candidates so identical filenames with different contents are never
         * misclassified as identical duplicates.
         */
        fun findDuplicateGroups(items: List<FileItem>): List<DuplicateGroup> {
            val nonFolders = items.filter { !it.isFolder && !it.isTrashed && it.sizeBytes > 0L }
            val exactGroups = nonFolders
                .filter { !it.md5Checksum.isNullOrBlank() }
                .groupBy { "${it.md5Checksum}:${it.sizeBytes}" }
                .filterValues { it.size > 1 }
                .map { (key, group) ->
                    DuplicateGroup(
                        groupKey = "hash:$key",
                        matchType = DuplicateMatchType.EXACT_HASH,
                        sizeBytes = group.first().sizeBytes,
                        files = group.sortedByDescending { it.modifiedTimeMs }
                    )
                }

            val exactIdentities = exactGroups.flatMap { it.files }.map { it.identity }.toSet()

            val nameGroups = nonFolders
                .filter { it.identity !in exactIdentities }
                .groupBy { "${it.name.lowercase(Locale.US)}:${it.sizeBytes}" }
                .filterValues { group ->
                    if (group.size <= 1) return@filterValues false
                    val hashes = group.mapNotNull { it.md5Checksum }.toSet()
                    // Exclude groups whose files have known *different* checksums from claiming content match;
                    // still surface them strictly as NAME_AND_SIZE (unverified / different hash) only if helpful,
                    // OR keep name+size candidates when hashes aren't identical.
                    hashes.size != 1
                }
                .map { (key, group) ->
                    DuplicateGroup(
                        groupKey = "name:$key",
                        matchType = DuplicateMatchType.NAME_AND_SIZE,
                        sizeBytes = group.first().sizeBytes,
                        files = group.sortedByDescending { it.modifiedTimeMs }
                    )
                }

            return (exactGroups + nameGroups).sortedByDescending { it.reclaimableBytes }
        }
    }
}

fun DriveFileWithAccountRow.toDomain(): FileItem {
    val cat = runCatching { FileCategory.valueOf(file.category) }
        .getOrElse { FileCategory.classify(file.mimeType, file.name) }
    val cache = runCatching { CacheState.valueOf(file.cacheState) }.getOrDefault(CacheState.NONE)
    val backup = runCatching { BackupState.valueOf(file.backupState) }.getOrDefault(BackupState.CLOUD_ONLY)
    return FileItem(
        accountId = file.accountId,
        driveFileId = file.driveFileId,
        accountEmail = accountEmail,
        accountDisplayName = accountDisplayName,
        name = file.name,
        extension = file.extension,
        mimeType = file.mimeType,
        category = cat,
        sizeBytes = file.sizeBytes,
        parentFolderId = file.parentFolderId,
        parentFolderName = file.parentFolderName,
        createdTimeMs = file.createdTimeMs,
        modifiedTimeMs = file.modifiedTimeMs,
        thumbnailLink = file.thumbnailLink,
        hasThumbnail = file.hasThumbnail,
        md5Checksum = file.md5Checksum,
        sha256Checksum = file.sha256Checksum,
        isFolder = file.isFolder,
        isTrashed = file.isTrashed,
        isFavourite = file.isFavouriteLocal || file.isStarredRemote,
        widthPx = file.widthPx,
        heightPx = file.heightPx,
        durationMs = file.durationMs,
        cacheState = cache,
        offlineLocalPath = file.offlineLocalPath,
        offlineSizeBytes = file.offlineSizeBytes,
        backupState = backup,
        lastOpenedMs = file.lastOpenedMs,
        webViewLink = file.webViewLink,
        isGoogleWorkspaceDoc = file.isGoogleWorkspaceDoc
    )
}

fun CustomAlbumWithStatsRow.toDomain() = CustomAlbumSummary(
    albumId = albumId,
    name = name,
    description = description,
    accountId = accountId,
    driveFolderId = driveFolderId,
    itemCount = itemCount,
    coverAccountId = coverAccountId,
    coverDriveFileId = coverDriveFileId,
    coverThumbnailLink = coverThumbnailLink
)
