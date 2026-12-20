package com.cloudgallery.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cloudgallery.app.CloudGalleryApplication

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_FORCE_FULL = "force_full"
    }

    override suspend fun doWork(): Result {
        val container = (applicationContext as CloudGalleryApplication).container
        val accountId = inputData.getString(KEY_ACCOUNT_ID)
        val forceFull = inputData.getBoolean(KEY_FORCE_FULL, false)

        return if (!accountId.isNullOrBlank()) {
            val res = container.driveSyncRepository.syncAccount(accountId, forceFull)
            if (res.isSuccess) Result.success() else Result.retry()
        } else {
            val results = container.driveSyncRepository.syncAllConnectedAccounts(forceFull)
            val anySuccess = results.values.any { it.isSuccess }
            if (results.isEmpty() || anySuccess) Result.success() else Result.retry()
        }
    }
}
