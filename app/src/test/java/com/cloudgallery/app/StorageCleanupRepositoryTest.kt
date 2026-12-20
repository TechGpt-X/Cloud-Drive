package com.cloudgallery.app

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cloudgallery.app.data.local.db.CloudGalleryDatabase
import com.cloudgallery.app.data.local.db.entity.AccountEntity
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.repository.StorageCleanupRepository
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.LocalMediaItem
import com.cloudgallery.app.security.DiagnosticLogger
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class StorageCleanupRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var db: CloudGalleryDatabase
    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start()
        db = Room.inMemoryDatabaseBuilder(ctx, CloudGalleryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun backupAndVerify_only_allows_deletion_after_server_and_range_probe_succeed() = runBlocking {
        val accId = "google:verify@gmail.com"
        db.accountDao().upsertAccountAndInitSync(
            AccountEntity(accId, "verify@gmail.com", "Verify", null, 0, 0, 0, 0, true, "CONNECTED", null, "drive", 100)
        )

        val payload = "CloudGalleryRealVerificationPayload123456".toByteArray()
        val md5 = MessageDigest.getInstance("MD5").digest(payload).joinToString("") { "%02x".format(it) }
        val localFile = tempFolder.newFile("photo_verify.jpg").apply { writeBytes(payload) }
        val localUri = Uri.fromFile(localFile)

        val tokenProvider = object : AccountTokenProvider {
            override suspend fun getAccessToken(accountId: String) = "tok_v"
            override suspend fun invalidateToken(accountId: String, token: String) = Unit
        }
        val base = server.url("/").toString().trimEnd('/')

        var failProbe = true
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/upload/drive/v3/files") && request.method == "POST" ->
                        MockResponse().setResponseCode(200).addHeader("Location", "$base/upload-sess/1")
                    path == "/upload-sess/1" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"id":"remote_v1","name":"photo_verify.jpg","mimeType":"image/jpeg","size":"${payload.size}","md5Checksum":"$md5","trashed":false,"starred":false}"""
                        )
                    path.startsWith("/drive/v3/files/remote_v1") && !path.contains("alt=media") ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"id":"remote_v1","name":"photo_verify.jpg","mimeType":"image/jpeg","size":"${payload.size}","md5Checksum":"$md5","trashed":false,"starred":false}"""
                        )
                    path.startsWith("/drive/v3/files/remote_v1") && path.contains("alt=media") ->
                        if (failProbe) MockResponse().setResponseCode(500)
                        else MockResponse().setResponseCode(206).setBody(String(payload))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val api = DriveApiClient(tokenProvider, DiagnosticLogger(ctx), baseUrl = base)
        val repo = StorageCleanupRepository(
            context = ctx,
            backupRecordDao = db.backupRecordDao(),
            driveFileDao = db.driveFileDao(),
            transferDao = db.transferDao(),
            driveApiClient = api,
            logger = DiagnosticLogger(ctx)
        )

        val item = LocalMediaItem(
            contentUri = localUri.toString(),
            displayName = "photo_verify.jpg",
            relativePath = "DCIM/Camera",
            mimeType = "image/jpeg",
            sizeBytes = payload.size.toLong(),
            dateModifiedMs = 1000L,
            localMd5 = null,
            localSha256 = null,
            backupState = BackupState.LOCAL_ONLY,
            linkedAccountId = null,
            linkedDriveFileId = null
        )

        // Attempt 1: probe fails -> MUST NOT be eligible for local deletion!
        val failedResult = repo.backupAndVerifyItem(item, accId, null)
        assertTrue(failedResult.isFailure)
        assertTrue(repo.filterOnlyVerifiedDeletableUris(listOf(localUri)).isEmpty())
        assertTrue("Local file MUST remain intact when verification fails", localFile.exists())

        // Attempt 2: server metadata + MD5 + byte-range probe succeed -> eligible for deletion
        failProbe = false
        val okResult = repo.backupAndVerifyItem(item, accId, null)
        assertTrue(okResult.isSuccess)
        assertEquals("VERIFIED", okResult.getOrNull()?.status)
        val deletable = repo.filterOnlyVerifiedDeletableUris(listOf(localUri))
        assertEquals(listOf(localUri), deletable)
    }
}
