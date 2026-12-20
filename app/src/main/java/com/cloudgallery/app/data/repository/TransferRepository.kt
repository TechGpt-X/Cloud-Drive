package com.cloudgallery.app.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.cloudgallery.app.data.local.db.dao.DriveFileDao
import com.cloudgallery.app.data.local.db.dao.TransferDao
import com.cloudgallery.app.data.local.db.entity.DriveFileEntity
import com.cloudgallery.app.data.local.db.entity.TransferJobEntity
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.TransferDirection
import com.cloudgallery.app.domain.model.TransferStatus
import com.cloudgallery.app.util.FormatUtils
import com.cloudgallery.app.worker.DownloadWorker
import com.cloudgallery.app.worker.SyncWorker
import com.cloudgallery.app.worker.UploadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

data class UploadCandidate(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val md5: String?,
    val duplicateMatches: List<DriveFileEntity>
)

class TransferRepository(
    private val context: Context,
    private val transferDao: TransferDao,
    private val driveFileDao: DriveFileDao,
    private val prefsRepo: UserPreferencesRepository
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun observeAllTransfers(): Flow<List<TransferJobEntity>> = transferDao.observeAllTransfers()

    suspend fun inspectUploadCandidates(
        uris: List<Uri>,
        accountId: String,
        parentFolderId: String?
    ): List<UploadCandidate> = withContext(Dispatchers.IO) {
        uris.map { uri ->
            val (name, size) = queryDisplayNameAndSize(uri)
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val md5 = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    FormatUtils.computeMd5AndSha256(it).first
                }
            }.getOrNull()
            val dupes = driveFileDao.findPotentialUploadDuplicates(
                accountId = accountId,
                parentFolderId = parentFolderId,
                md5 = md5,
                name = name,
                sizeBytes = size
            )
            UploadCandidate(
                uri = uri,
                displayName = name,
                mimeType = mime,
                sizeBytes = size,
                md5 = md5,
                duplicateMatches = dupes
            )
        }
    }

    suspend fun enqueueUpload(
        accountId: String,
        uri: Uri,
        displayName: String,
        mimeType: String,
        sizeBytes: Long,
        parentFolderId: String?,
        verifyBackup: Boolean = false
    ): String {
        val prefs = prefsRepo.preferences.first()
        val jobId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val job = TransferJobEntity(
            jobId = jobId,
            direction = TransferDirection.UPLOAD.name,
            accountId = accountId,
            driveFileId = null,
            parentFolderId = parentFolderId,
            localUriOrPath = uri.toString(),
            fileName = displayName,
            mimeType = mimeType,
            totalBytes = sizeBytes,
            transferredBytes = 0L,
            status = TransferStatus.QUEUED.name,
            resumableSessionUri = null,
            errorMessage = null,
            verifyBackup = verifyBackup,
            saveToPublicMediaStore = false,
            createdAtMs = now,
            updatedAtMs = now,
            workRequestId = null
        )
        transferDao.upsert(job)
        scheduleUploadWorker(jobId, prefs.uploadWifiOnly)
        return jobId
    }

    suspend fun enqueueDownload(
        item: FileItem,
        saveToPublicMediaStore: Boolean = true
    ): String {
        val prefs = prefsRepo.preferences.first()
        val jobId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val job = TransferJobEntity(
            jobId = jobId,
            direction = TransferDirection.DOWNLOAD.name,
            accountId = item.accountId,
            driveFileId = item.driveFileId,
            parentFolderId = item.parentFolderId,
            localUriOrPath = "",
            fileName = item.name,
            mimeType = item.mimeType,
            totalBytes = item.sizeBytes,
            transferredBytes = 0L,
            status = TransferStatus.QUEUED.name,
            resumableSessionUri = null,
            errorMessage = null,
            verifyBackup = false,
            saveToPublicMediaStore = saveToPublicMediaStore,
            createdAtMs = now,
            updatedAtMs = now,
            workRequestId = null
        )
        transferDao.upsert(job)
        scheduleDownloadWorker(jobId, prefs.downloadWifiOnly)
        return jobId
    }

    suspend fun pauseTransfer(jobId: String) {
        val job = transferDao.getJob(jobId) ?: return
        transferDao.updateStatus(jobId, TransferStatus.PAUSED.name, System.currentTimeMillis())
        job.workRequestId?.let { runCatching { workManager.cancelWorkById(UUID.fromString(it)) } }
    }

    suspend fun cancelTransfer(jobId: String) {
        val job = transferDao.getJob(jobId) ?: return
        transferDao.updateStatus(jobId, TransferStatus.CANCELLED.name, System.currentTimeMillis())
        job.workRequestId?.let { runCatching { workManager.cancelWorkById(UUID.fromString(it)) } }
    }

    suspend fun retryOrResumeTransfer(jobId: String) {
        val job = transferDao.getJob(jobId) ?: return
        val prefs = prefsRepo.preferences.first()
        transferDao.updateStatus(jobId, TransferStatus.QUEUED.name, System.currentTimeMillis())
        if (job.direction == TransferDirection.UPLOAD.name) {
            scheduleUploadWorker(jobId, prefs.uploadWifiOnly)
        } else {
            scheduleDownloadWorker(jobId, prefs.downloadWifiOnly)
        }
    }

    suspend fun clearFinishedHistory() {
        transferDao.clearFinishedHistory()
    }

    fun enqueueBackgroundSync(accountId: String? = null, forceFull: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    SyncWorker.KEY_ACCOUNT_ID to accountId,
                    SyncWorker.KEY_FORCE_FULL to forceFull
                )
            )
            .build()
        val uniqueName = if (accountId != null) "sync_$accountId" else "sync_all"
        workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request)
    }

    fun schedulePeriodicSync(wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "cloud_gallery_periodic_sync",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    private suspend fun scheduleUploadWorker(jobId: String, wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(UploadWorker.KEY_JOB_ID to jobId))
            .build()
        val existing = transferDao.getJob(jobId)
        if (existing != null) {
            transferDao.upsert(existing.copy(workRequestId = request.id.toString()))
        }
        workManager.enqueueUniqueWork("upload_$jobId", ExistingWorkPolicy.REPLACE, request)
    }

    private suspend fun scheduleDownloadWorker(jobId: String, wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(DownloadWorker.KEY_JOB_ID to jobId))
            .build()
        val existing = transferDao.getJob(jobId)
        if (existing != null) {
            transferDao.upsert(existing.copy(workRequestId = request.id.toString()))
        }
        workManager.enqueueUniqueWork("download_$jobId", ExistingWorkPolicy.REPLACE, request)
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = "upload_${System.currentTimeMillis()}"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = c.getLong(sizeIdx)
            }
        }
        return name to size
    }
}
