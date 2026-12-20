package com.cloudgallery.app

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.cloudgallery.app.data.local.db.CloudGalleryDatabase
import com.cloudgallery.app.data.local.db.entity.AccountEntity
import com.cloudgallery.app.data.local.db.entity.TransferJobEntity
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.di.AppContainer
import com.cloudgallery.app.domain.model.TransferDirection
import com.cloudgallery.app.domain.model.TransferStatus
import com.cloudgallery.app.worker.DownloadWorker
import com.cloudgallery.app.worker.UploadWorker
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class TransferWorkerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: CloudGalleryApplication
    private lateinit var db: CloudGalleryDatabase
    private lateinit var server: MockWebServer

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start()
        db = Room.inMemoryDatabaseBuilder(app, CloudGalleryDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val tokenProvider = object : AccountTokenProvider {
            override suspend fun getAccessToken(accountId: String) = "worker_tok"
            override suspend fun invalidateToken(accountId: String, token: String) = Unit
        }
        val testContainer = AppContainer(
            context = app,
            databaseOverride = db,
            driveBaseUrl = server.url("/").toString().trimEnd('/'),
            tokenProviderOverride = tokenProvider
        )
        app.overrideContainerForTest(testContainer)
    }

    @After
    fun teardown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun downloadWorker_completes_and_persists_offline_file() = runBlocking {
        val accId = "google:dl@gmail.com"
        db.accountDao().upsertAccountAndInitSync(
            AccountEntity(accId, "dl@gmail.com", "DL", null, 0, 0, 0, 0, true, "CONNECTED", null, "drive", 1)
        )
        val payload = "DownloadedBytesFromDrive".toByteArray()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.path.orEmpty().contains("/drive/v3/files/fid_dl")) {
                    MockResponse().setResponseCode(200).setBody(String(payload))
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }

        val jobId = "job_dl_1"
        db.transferDao().upsert(
            TransferJobEntity(
                jobId = jobId,
                direction = TransferDirection.DOWNLOAD.name,
                accountId = accId,
                driveFileId = "fid_dl",
                parentFolderId = null,
                localUriOrPath = "",
                fileName = "offline_note.txt",
                mimeType = "text/plain",
                totalBytes = payload.size.toLong(),
                transferredBytes = 0L,
                status = TransferStatus.QUEUED.name,
                resumableSessionUri = null,
                errorMessage = null,
                verifyBackup = false,
                saveToPublicMediaStore = false,
                createdAtMs = 1L,
                updatedAtMs = 1L,
                workRequestId = null
            )
        )

        val worker = TestListenableWorkerBuilder<DownloadWorker>(app)
            .setInputData(workDataOf(DownloadWorker.KEY_JOB_ID to jobId))
            .build()

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        val completed = db.transferDao().getJob(jobId)!!
        assertEquals(TransferStatus.COMPLETED.name, completed.status)
        assertEquals(payload.size.toLong(), completed.transferredBytes)

        val expectedOffline = app.container.cacheRepository.offlineFileFor(accId, "fid_dl", "offline_note.txt")
        assertTrue(expectedOffline.exists())
        assertEquals("DownloadedBytesFromDrive", expectedOffline.readText())
    }

    @Test
    fun uploadWorker_uploads_and_verifies_backup_record() = runBlocking {
        val accId = "google:ul@gmail.com"
        db.accountDao().upsertAccountAndInitSync(
            AccountEntity(accId, "ul@gmail.com", "UL", null, 0, 0, 0, 0, true, "CONNECTED", null, "drive", 1)
        )
        val payload = "VerifiedUploadWorkerBytes".toByteArray()
        val md5 = MessageDigest.getInstance("MD5").digest(payload).joinToString("") { "%02x".format(it) }
        val localFile = tempFolder.newFile("worker_up.jpg").apply { writeBytes(payload) }
        val base = server.url("/").toString().trimEnd('/')

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/upload/drive/v3/files") ->
                        MockResponse().setResponseCode(200).addHeader("Location", "$base/upload-w/1")
                    path == "/upload-w/1" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"id":"up_fid_1","name":"worker_up.jpg","mimeType":"image/jpeg","size":"${payload.size}","md5Checksum":"$md5","trashed":false,"starred":false}"""
                        )
                    path.startsWith("/drive/v3/files/up_fid_1") && !path.contains("alt=media") ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"id":"up_fid_1","name":"worker_up.jpg","mimeType":"image/jpeg","size":"${payload.size}","md5Checksum":"$md5","trashed":false,"starred":false}"""
                        )
                    path.startsWith("/drive/v3/files/up_fid_1") && path.contains("alt=media") ->
                        MockResponse().setResponseCode(206).setBody(String(payload))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val jobId = "job_ul_1"
        db.transferDao().upsert(
            TransferJobEntity(
                jobId = jobId,
                direction = TransferDirection.UPLOAD.name,
                accountId = accId,
                driveFileId = null,
                parentFolderId = null,
                localUriOrPath = Uri.fromFile(localFile).toString(),
                fileName = "worker_up.jpg",
                mimeType = "image/jpeg",
                totalBytes = payload.size.toLong(),
                transferredBytes = 0L,
                status = TransferStatus.QUEUED.name,
                resumableSessionUri = null,
                errorMessage = null,
                verifyBackup = true,
                saveToPublicMediaStore = false,
                createdAtMs = 1L,
                updatedAtMs = 1L,
                workRequestId = null
            )
        )

        val worker = TestListenableWorkerBuilder<UploadWorker>(app)
            .setInputData(workDataOf(UploadWorker.KEY_JOB_ID to jobId))
            .build()

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        val job = db.transferDao().getJob(jobId)!!
        assertEquals(TransferStatus.COMPLETED.name, job.status)
        assertEquals("up_fid_1", job.driveFileId)
        val backupRecord = db.backupRecordDao().getByLocalUri(Uri.fromFile(localFile).toString())
        assertNotNull(backupRecord)
        assertEquals("VERIFIED", backupRecord!!.status)
    }
}
