package com.cloudgallery.app.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.FileOutputStream

data class DriveImageRequest(
    val accountId: String,
    val driveFileId: String,
    val thumbnailLink: String?,
    val mimeType: String,
    val extension: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val offlineLocalPath: String?,
    val fullResolution: Boolean = false,
    val maxWidthPx: Int = 400
) {
    companion object {
        fun fromFileItem(
            item: FileItem,
            fullResolution: Boolean = false,
            maxWidthPx: Int = 400
        ) = DriveImageRequest(
            accountId = item.accountId,
            driveFileId = item.driveFileId,
            thumbnailLink = item.thumbnailLink,
            mimeType = item.mimeType,
            extension = item.extension,
            category = item.category,
            sizeBytes = item.sizeBytes,
            offlineLocalPath = item.offlineLocalPath,
            fullResolution = fullResolution,
            maxWidthPx = maxWidthPx
        )
    }
}

class DriveThumbnailFetcher(
    private val data: DriveImageRequest,
    private val options: Options,
    private val driveApiClient: DriveApiClient,
    private val tokenProvider: AccountTokenProvider,
    private val cacheRepository: CacheRepository
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        // 1. Offline-pinned file always takes precedence
        val offlinePath = data.offlineLocalPath
        if (!offlinePath.isNullOrBlank()) {
            val offlineFile = File(offlinePath)
            if (offlineFile.exists() && offlineFile.length() > 0L) {
                return SourceResult(
                    source = ImageSource(file = offlineFile.toOkioPath(), fileSystem = FileSystem.SYSTEM),
                    mimeType = data.mimeType,
                    dataSource = DataSource.DISK
                )
            }
        }

        // 2. Full-resolution viewer load (downloads once into preview cache)
        if (data.fullResolution) {
            val previewFile = cacheRepository.previewFileFor(data.accountId, data.driveFileId, data.extension)
            if (!previewFile.exists() || previewFile.length() == 0L) {
                driveApiClient.downloadFileRange(
                    accountId = data.accountId,
                    fileId = data.driveFileId,
                    destFile = previewFile,
                    startByte = 0L,
                    expectedTotalBytes = data.sizeBytes
                )
            }
            return SourceResult(
                source = ImageSource(file = previewFile.toOkioPath(), fileSystem = FileSystem.SYSTEM),
                mimeType = data.mimeType,
                dataSource = DataSource.NETWORK
            )
        }

        // 3. Cached thumbnail on disk
        val thumbFile = cacheRepository.thumbFileFor(data.accountId, data.driveFileId, data.maxWidthPx)
        if (thumbFile.exists() && thumbFile.length() > 0L) {
            return SourceResult(
                source = ImageSource(file = thumbFile.toOkioPath(), fileSystem = FileSystem.SYSTEM),
                mimeType = "image/jpeg",
                dataSource = DataSource.DISK
            )
        }

        // 4. Drive thumbnailLink (sized when googleusercontent URL supports =s{px})
        if (!data.thumbnailLink.isNullOrBlank()) {
            val sizedUrl = adjustThumbnailUrlSize(data.thumbnailLink, data.maxWidthPx)
            val bytes = runCatching {
                driveApiClient.fetchAuthenticatedBytes(data.accountId, sizedUrl, maxBytes = 1024 * 1024)
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                thumbFile.parentFile?.mkdirs()
                thumbFile.writeBytes(bytes)
                return SourceResult(
                    source = ImageSource(file = thumbFile.toOkioPath(), fileSystem = FileSystem.SYSTEM),
                    mimeType = "image/jpeg",
                    dataSource = DataSource.NETWORK
                )
            }
        }

        // 5. Fallback local generation ONLY for supported small images or video stream frame
        if (data.category == FileCategory.IMAGE && data.sizeBytes in 1L..(12L * 1024L * 1024L)) {
            val rawBytes = runCatching {
                driveApiClient.fetchAuthenticatedBytes(
                    accountId = data.accountId,
                    url = driveApiClient.buildMediaStreamUrl(data.driveFileId),
                    maxBytes = 12 * 1024 * 1024
                )
            }.getOrNull()
            if (rawBytes != null && rawBytes.isNotEmpty()) {
                val bmp = decodeDownsampled(rawBytes, data.maxWidthPx)
                if (bmp != null) {
                    saveJpeg(bmp, thumbFile)
                    bmp.recycle()
                    return SourceResult(
                        source = ImageSource(file = thumbFile.toOkioPath(), fileSystem = FileSystem.SYSTEM),
                        mimeType = "image/jpeg",
                        dataSource = DataSource.NETWORK
                    )
                }
            }
        }

        if (data.category == FileCategory.VIDEO) {
            val frameBmp = runCatching { extractVideoFrame(data.accountId, data.driveFileId) }.getOrNull()
            if (frameBmp != null) {
                saveJpeg(frameBmp, thumbFile)
                frameBmp.recycle()
                return SourceResult(
                    source = ImageSource(file = thumbFile.toOkioPath(), fileSystem = FileSystem.SYSTEM),
                    mimeType = "image/jpeg",
                    dataSource = DataSource.NETWORK
                )
            }
        }

        return null
    }

    private suspend fun extractVideoFrame(accountId: String, fileId: String): Bitmap? {
        val token = tokenProvider.getAccessToken(accountId)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(
                driveApiClient.buildMediaStreamUrl(fileId),
                mapOf("Authorization" to "Bearer $token")
            )
            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeDownsampled(bytes: ByteArray, targetSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > targetSize * 2 || bounds.outHeight / sample > targetSize * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun saveJpeg(bitmap: Bitmap, dest: File) {
        dest.parentFile?.mkdirs()
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
    }

    private fun adjustThumbnailUrlSize(url: String, widthPx: Int): String {
        return if (url.contains("=s")) {
            url.replace(Regex("=s\\d+"), "=s$widthPx")
        } else {
            url
        }
    }

    class Factory(
        private val driveApiClient: DriveApiClient,
        private val tokenProvider: AccountTokenProvider,
        private val cacheRepository: CacheRepository
    ) : Fetcher.Factory<DriveImageRequest> {
        override fun create(data: DriveImageRequest, options: Options, imageLoader: ImageLoader): Fetcher {
            return DriveThumbnailFetcher(
                data = data,
                options = options,
                driveApiClient = driveApiClient,
                tokenProvider = tokenProvider,
                cacheRepository = cacheRepository
            )
        }
    }
}
