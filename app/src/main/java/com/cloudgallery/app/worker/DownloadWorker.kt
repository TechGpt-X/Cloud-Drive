package com.cloudgallery.app.worker

import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.cloudgallery.app.CloudGalleryApplication
import com.cloudgallery.app.domain.model.CacheState
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.TransferStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_JOB_ID = "job_id"
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return@withContext Result.failure()
        val container = (applicationContext as CloudGalleryApplication).container
        val job = container.transferDao.getJob(jobId) ?: return@withContext Result.failure()
        val driveFileId = job.driveFileId ?: return@withContext Result.failure()

        if (job.status == TransferStatus.CANCELLED.name || job.status == TransferStatus.PAUSED.name) {
            return@withContext Result.success()
        }

        val notifId = jobId.hashCode()
        runCatching {
            setForeground(buildForegroundInfo(notifId, job.fileName, job.transferredBytes, job.totalBytes))
        }

        val partsDir = File(applicationContext.cacheDir, "download_parts").apply { mkdirs() }
        val partFile = File(partsDir, "$jobId.part")
        val existingBytes = if (partFile.exists()) partFile.length() else 0L

        return@withContext try {
            val fileEntity = container.driveFileDao.getFile(job.accountId, driveFileId)
            val exportMime = if (fileEntity?.isGoogleWorkspaceDoc == true) {
                FileCategory.exportMimeType(fileEntity.mimeType)?.first
            } else null

            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = existingBytes,
                totalBytes = job.totalBytes,
                status = TransferStatus.RUNNING.name,
                sessionUri = null,
                driveFileId = driveFileId,
                errorMessage = null,
                updatedAtMs = System.currentTimeMillis()
            )

            var lastUpdateMs = 0L
            container.driveApiClient.downloadFileRange(
                accountId = job.accountId,
                fileId = driveFileId,
                destFile = partFile,
                startByte = if (exportMime == null) existingBytes else 0L,
                expectedTotalBytes = job.totalBytes,
                isWorkspaceExportMime = exportMime,
                shouldAbort = { isStopped },
                onProgress = { downloaded, total ->
                    val now = System.currentTimeMillis()
                    if (now - lastUpdateMs >= 400L) {
                        lastUpdateMs = now
                        val current = container.transferDao.getJob(jobId)
                        if (current?.status == TransferStatus.PAUSED.name || current?.status == TransferStatus.CANCELLED.name) {
                            throw InterruptedException("Transfer paused or cancelled by user")
                        }
                        container.transferDao.updateProgress(
                            jobId = jobId,
                            transferredBytes = downloaded,
                            totalBytes = total,
                            status = TransferStatus.RUNNING.name,
                            sessionUri = null,
                            driveFileId = driveFileId,
                            errorMessage = null,
                            updatedAtMs = now
                        )
                        runCatching { setForeground(buildForegroundInfo(notifId, job.fileName, downloaded, total)) }
                    }
                }
            )

            val finalUriOrPath = commitDownloadedFile(
                partFile = partFile,
                fileName = job.fileName,
                mimeType = exportMime ?: job.mimeType,
                saveToPublic = job.saveToPublicMediaStore,
                accountId = job.accountId,
                driveFileId = driveFileId,
                container = container
            )
            partFile.delete()

            val finalSize = File(finalUriOrPath).takeIf { it.exists() }?.length() ?: job.totalBytes
            if (!job.saveToPublicMediaStore) {
                container.driveFileDao.updateOfflineState(
                    accountId = job.accountId,
                    driveFileId = driveFileId,
                    cacheState = CacheState.OFFLINE_PINNED.name,
                    offlineLocalPath = finalUriOrPath,
                    offlineSizeBytes = finalSize
                )
            }

            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = finalSize.coerceAtLeast(job.totalBytes),
                totalBytes = finalSize.coerceAtLeast(job.totalBytes),
                status = TransferStatus.COMPLETED.name,
                sessionUri = null,
                driveFileId = driveFileId,
                errorMessage = null,
                updatedAtMs = System.currentTimeMillis()
            )
            NotificationHelper.notifyTransferResult(
                context = applicationContext,
                notificationId = notifId + 1,
                title = "Download complete",
                message = job.fileName,
                isError = false
            )
            Result.success()
        } catch (_: InterruptedException) {
            val current = container.transferDao.getJob(jobId)
            val pausedBytes = if (partFile.exists()) partFile.length() else job.transferredBytes
            val nextStatus = if (current?.status == TransferStatus.CANCELLED.name) {
                partFile.delete()
                TransferStatus.CANCELLED.name
            } else {
                TransferStatus.PAUSED.name
            }
            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = pausedBytes,
                totalBytes = job.totalBytes,
                status = nextStatus,
                sessionUri = null,
                driveFileId = driveFileId,
                errorMessage = null,
                updatedAtMs = System.currentTimeMillis()
            )
            Result.success()
        } catch (t: Throwable) {
            container.logger.e("DownloadWorker", "Download failed for ${job.fileName}", t)
            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = if (partFile.exists()) partFile.length() else job.transferredBytes,
                totalBytes = job.totalBytes,
                status = TransferStatus.FAILED.name,
                sessionUri = null,
                driveFileId = driveFileId,
                errorMessage = t.message ?: "Download failed",
                updatedAtMs = System.currentTimeMillis()
            )
            NotificationHelper.notifyTransferResult(
                context = applicationContext,
                notificationId = notifId + 1,
                title = "Download failed",
                message = "${job.fileName}: ${t.message ?: "Error"}",
                isError = true
            )
            Result.failure()
        }
    }

    private fun commitDownloadedFile(
        partFile: File,
        fileName: String,
        mimeType: String,
        saveToPublic: Boolean,
        accountId: String,
        driveFileId: String,
        container: com.cloudgallery.app.di.AppContainer
    ): String {
        val safeName = fileName.replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "download" }
        if (!saveToPublic) {
            val dest = container.cacheRepository.offlineFileFor(accountId, driveFileId, safeName)
            dest.parentFile?.mkdirs()
            partFile.copyTo(dest, overwrite = true)
            return dest.absolutePath
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Cloud Gallery")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = applicationContext.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (itemUri != null) {
                resolver.openOutputStream(itemUri)?.use { os ->
                    FileInputStream(partFile).use { fis -> fis.copyTo(os) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                return itemUri.toString()
            }
        }

        val fallback = File(container.cacheRepository.downloadsDir, safeName)
        FileInputStream(partFile).use { fis ->
            FileOutputStream(fallback).use { fos -> fis.copyTo(fos) }
        }
        return fallback.absolutePath
    }

    private fun buildForegroundInfo(
        notifId: Int,
        fileName: String,
        transferred: Long,
        total: Long
    ): ForegroundInfo {
        val notification = NotificationHelper.buildTransferProgressNotification(
            context = applicationContext,
            title = "Downloading from Google Drive",
            fileName = fileName,
            transferredBytes = transferred,
            totalBytes = total
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }
}
