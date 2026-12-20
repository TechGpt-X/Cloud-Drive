package com.cloudgallery.app.data.repository

import android.content.Context
import com.cloudgallery.app.data.local.db.dao.DriveFileDao
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.domain.model.CacheState
import com.cloudgallery.app.domain.model.CacheStats
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class CacheRepository(
    private val context: Context,
    private val driveFileDao: DriveFileDao,
    private val driveApiClient: DriveApiClient
) {
    val thumbCacheDir: File = File(context.cacheDir, "thumbs").apply { mkdirs() }
    val previewCacheDir: File = File(context.cacheDir, "previews").apply { mkdirs() }
    val sharedCacheDir: File = File(context.cacheDir, "shared").apply { mkdirs() }
    val offlineDir: File = File(context.filesDir, "offline").apply { mkdirs() }
    val downloadsDir: File = File(context.filesDir, "downloads").apply { mkdirs() }

    fun thumbFileFor(accountId: String, driveFileId: String, maxWidthPx: Int): File {
        val safeKey = "${accountId.hashCode()}_${driveFileId}_$maxWidthPx"
        return File(thumbCacheDir, "$safeKey.jpg")
    }

    fun previewFileFor(accountId: String, driveFileId: String, ext: String): File {
        val safeExt = ext.takeIf { it.isNotBlank() } ?: "bin"
        return File(previewCacheDir, "${accountId.hashCode()}_${driveFileId}.$safeExt")
    }

    fun offlineFileFor(accountId: String, driveFileId: String, fileName: String): File {
        val cleanName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(64)
        return File(offlineDir, "${accountId.hashCode()}_${driveFileId}_$cleanName")
    }

    suspend fun getCacheStats(): CacheStats = withContext(Dispatchers.IO) {
        val thumbSize = folderBytes(thumbCacheDir)
        val previewSize = folderBytes(previewCacheDir) + folderBytes(sharedCacheDir)
        val offlineFiles = offlineDir.listFiles()?.filter { it.isFile }.orEmpty()
        val offlineSize = offlineFiles.sumOf { it.length() }
        CacheStats(
            thumbnailBytes = thumbSize,
            previewBytes = previewSize,
            offlineBytes = offlineSize,
            offlineFileCount = offlineFiles.size
        )
    }

    suspend fun clearPreviewAndThumbCache() = withContext(Dispatchers.IO) {
        thumbCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        previewCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        sharedCacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    suspend fun pinOffline(item: FileItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val target = offlineFileFor(item.accountId, item.driveFileId, item.name)
            val exportMime = if (item.isGoogleWorkspaceDoc) {
                FileCategory.exportMimeType(item.mimeType)?.first
            } else null
            driveApiClient.downloadFileRange(
                accountId = item.accountId,
                fileId = item.driveFileId,
                destFile = target,
                startByte = 0L,
                expectedTotalBytes = item.sizeBytes,
                isWorkspaceExportMime = exportMime
            )
            driveFileDao.updateOfflineState(
                accountId = item.accountId,
                driveFileId = item.driveFileId,
                cacheState = CacheState.OFFLINE_PINNED.name,
                offlineLocalPath = target.absolutePath,
                offlineSizeBytes = target.length()
            )
            target
        }
    }

    suspend fun unpinOffline(item: FileItem) = withContext(Dispatchers.IO) {
        item.offlineLocalPath?.let { path ->
            runCatching { File(path).delete() }
        }
        driveFileDao.updateOfflineState(
            accountId = item.accountId,
            driveFileId = item.driveFileId,
            cacheState = CacheState.NONE.name,
            offlineLocalPath = null,
            offlineSizeBytes = 0L
        )
    }

    suspend fun removeOfflineFilesForAccount(accountId: String) = withContext(Dispatchers.IO) {
        val prefix = "${accountId.hashCode()}_"
        offlineDir.listFiles()?.forEach {
            if (it.name.startsWith(prefix)) it.delete()
        }
        thumbCacheDir.listFiles()?.forEach {
            if (it.name.startsWith(prefix)) it.delete()
        }
        previewCacheDir.listFiles()?.forEach {
            if (it.name.startsWith(prefix)) it.delete()
        }
    }

    private fun folderBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
