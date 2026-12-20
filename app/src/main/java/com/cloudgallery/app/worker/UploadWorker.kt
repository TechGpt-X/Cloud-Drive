package com.cloudgallery.app.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.cloudgallery.app.CloudGalleryApplication
import com.cloudgallery.app.data.local.db.entity.BackupRecordEntity
import com.cloudgallery.app.data.remote.ResumableChunkResult
import com.cloudgallery.app.data.remote.toEntity
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.TransferStatus
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class UploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_JOB_ID = "job_id"
        private const val CHUNK_SIZE = 512 * 1024 // 512 KB (multiple of 256 KB Drive requirement)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return@withContext Result.failure()
        val container = (applicationContext as CloudGalleryApplication).container
        val job = container.transferDao.getJob(jobId) ?: return@withContext Result.failure()

        if (job.status == TransferStatus.CANCELLED.name || job.status == TransferStatus.PAUSED.name) {
            return@withContext Result.success()
        }

        val notifId = jobId.hashCode()
        runCatching {
            setForeground(
                buildForegroundInfo(
                    notifId = notifId,
                    fileName = job.fileName,
                    transferred = job.transferredBytes,
                    total = job.totalBytes
                )
            )
        }

        return@withContext try {
            val uri = Uri.parse(job.localUriOrPath)
            val totalBytes = job.totalBytes.takeIf { it >= 0L } ?: 0L
            val (localMd5, localSha256) = applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
                FormatUtils.computeMd5AndSha256(stream)
            } ?: throw IllegalStateException("Cannot read local source URI.")

            val prefixBuf = ByteArray(1024)
            val prefixRead = applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
                stream.read(prefixBuf)
            }?.coerceAtLeast(0) ?: 0
            val exactPrefix = prefixBuf.copyOf(prefixRead)

            var sessionUri = job.resumableSessionUri
            var offset = 0L
            if (sessionUri.isNullOrBlank()) {
                sessionUri = container.driveApiClient.initResumableUpload(
                    accountId = job.accountId,
                    name = job.fileName,
                    mimeType = job.mimeType,
                    parentId = job.parentFolderId,
                    totalBytes = totalBytes
                )
            } else if (totalBytes > 0L) {
                offset = container.driveApiClient.queryResumableUploadOffset(job.accountId, sessionUri, totalBytes)
            }

            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = offset,
                totalBytes = totalBytes,
                status = TransferStatus.RUNNING.name,
                sessionUri = sessionUri,
                driveFileId = null,
                errorMessage = null,
                updatedAtMs = System.currentTimeMillis()
            )

            var completedDto: com.cloudgallery.app.data.remote.DriveFileDto? = null
            applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
                var skipped = 0L
                while (skipped < offset) {
                    val s = stream.skip(offset - skipped)
                    if (s <= 0) break
                    skipped += s
                }
                val buf = ByteArray(CHUNK_SIZE)
                var lastNotifMs = 0L
                while (true) {
                    val latestJob = container.transferDao.getJob(jobId)
                    if (isStopped || latestJob?.status == TransferStatus.CANCELLED.name) {
                        return@withContext Result.failure()
                    }
                    if (latestJob?.status == TransferStatus.PAUSED.name) {
                        return@withContext Result.success()
                    }

                    var filled = 0
                    while (filled < CHUNK_SIZE) {
                        val n = stream.read(buf, filled, CHUNK_SIZE - filled)
                        if (n <= 0) break
                        filled += n
                    }
                    if (filled == 0 && totalBytes > 0L) break

                    val chunkResult = container.driveApiClient.uploadChunk(
                        accountId = job.accountId,
                        sessionUri = sessionUri,
                        mimeType = job.mimeType,
                        chunk = buf,
                        offset = offset,
                        length = filled,
                        totalBytes = totalBytes
                    )

                    when (chunkResult) {
                        is ResumableChunkResult.Continue -> {
                            offset = chunkResult.nextOffset
                            val now = System.currentTimeMillis()
                            container.transferDao.updateProgress(
                                jobId = jobId,
                                transferredBytes = offset,
                                totalBytes = totalBytes,
                                status = TransferStatus.RUNNING.name,
                                sessionUri = sessionUri,
                                driveFileId = null,
                                errorMessage = null,
                                updatedAtMs = now
                            )
                            if (now - lastNotifMs > 450L) {
                                lastNotifMs = now
                                runCatching {
                                    setForeground(buildForegroundInfo(notifId, job.fileName, offset, totalBytes))
                                }
                            }
                        }

                        is ResumableChunkResult.Completed -> {
                            completedDto = chunkResult.file
                            break
                        }
                    }
                }
            } ?: throw IllegalStateException("Failed to open upload stream.")

            val dto = completedDto ?: throw IllegalStateException("Upload ended without Drive response.")
            var backupState = BackupState.BACKED_UP

            if (job.verifyBackup) {
                container.transferDao.updateProgress(
                    jobId = jobId,
                    transferredBytes = totalBytes,
                    totalBytes = totalBytes,
                    status = TransferStatus.VERIFYING.name,
                    sessionUri = sessionUri,
                    driveFileId = dto.id,
                    errorMessage = null,
                    updatedAtMs = System.currentTimeMillis()
                )
                val verifiedMeta = container.storageCleanupRepository.verifyCloudBackupIntegrity(
                    accountId = job.accountId,
                    driveFileId = dto.id,
                    expectedSizeBytes = totalBytes,
                    expectedMd5 = localMd5,
                    expectedPrefixBytes = exactPrefix
                )
                backupState = BackupState.BACKUP_VERIFIED
                val recordId = container.backupRecordDao.getByLocalUri(job.localUriOrPath)?.recordId
                    ?: UUID.randomUUID().toString()
                container.backupRecordDao.upsert(
                    BackupRecordEntity(
                        recordId = recordId,
                        accountId = job.accountId,
                        driveFileId = verifiedMeta.id,
                        localUri = job.localUriOrPath,
                        localDisplayName = job.fileName,
                        localSizeBytes = totalBytes,
                        localMd5 = localMd5,
                        localSha256 = localSha256,
                        remoteMd5 = verifiedMeta.md5Checksum,
                        status = "VERIFIED",
                        verifiedAtMs = System.currentTimeMillis(),
                        localDeletedAtMs = null,
                        errorMessage = null
                    )
                )
            }

            val folders = container.driveFileDao.getFolderNames(job.accountId).associate { it.driveFileId to it.name }
            container.driveFileDao.upsert(
                dto.toEntity(job.accountId, null, folders).copy(
                    sha256Checksum = localSha256,
                    backupState = backupState.name
                )
            )
            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = totalBytes,
                totalBytes = totalBytes,
                status = TransferStatus.COMPLETED.name,
                sessionUri = sessionUri,
                driveFileId = dto.id,
                errorMessage = null,
                updatedAtMs = System.currentTimeMillis()
            )
            NotificationHelper.notifyTransferResult(
                context = applicationContext,
                notificationId = notifId + 1,
                title = "Upload complete",
                message = job.fileName,
                isError = false
            )
            Result.success()
        } catch (t: Throwable) {
            container.logger.e("UploadWorker", "Upload failed for ${job.fileName}", t)
            container.transferDao.updateProgress(
                jobId = jobId,
                transferredBytes = job.transferredBytes,
                totalBytes = job.totalBytes,
                status = TransferStatus.FAILED.name,
                sessionUri = null,
                driveFileId = null,
                errorMessage = t.message ?: "Upload failed",
                updatedAtMs = System.currentTimeMillis()
            )
            NotificationHelper.notifyTransferResult(
                context = applicationContext,
                notificationId = notifId + 1,
                title = "Upload failed",
                message = "${job.fileName}: ${t.message ?: "Error"}",
                isError = true
            )
            Result.failure()
        }
    }

    private fun buildForegroundInfo(
        notifId: Int,
        fileName: String,
        transferred: Long,
        total: Long
    ): ForegroundInfo {
        val notification = NotificationHelper.buildTransferProgressNotification(
            context = applicationContext,
            title = "Uploading to Google Drive",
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
