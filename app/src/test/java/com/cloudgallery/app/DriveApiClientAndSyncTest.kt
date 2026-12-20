package com.cloudgallery.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cloudgallery.app.data.local.db.CloudGalleryDatabase
import com.cloudgallery.app.data.local.db.entity.AccountEntity
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.remote.ResumableChunkResult
import com.cloudgallery.app.data.repository.DriveSyncRepository
import com.cloudgallery.app.domain.model.AuthState
import com.cloudgallery.app.security.DiagnosticLogger
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DriveApiClientAndSyncTest {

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
    fun syncAllConnectedAccounts_isolates_auth_tokens_and_failed_account_does_not_break_healthy_account() = runBlocking {
        val accA = "google:expired@gmail.com"
        val accB = "google:healthy@gmail.com"
        db.accountDao().upsertAccountAndInitSync(
            AccountEntity(accA, "expired@gmail.com", "Expired", null, 0, 0, 0, 0, true, "CONNECTED", null, "drive", 100)
        )
        db.accountDao().upsertAccountAndInitSync(
            AccountEntity(accB, "healthy@gmail.com", "Healthy", null, 0, 0, 0, 0, false, "CONNECTED", null, "drive", 200)
        )

        val tokenProvider = object : AccountTokenProvider {
            override suspend fun getAccessToken(accountId: String) = when (accountId) {
                accA -> "token_A"
                accB -> "token_B"
                else -> error("unknown")
            }

            override suspend fun invalidateToken(accountId: String, token: String) = Unit
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val auth = request.getHeader("Authorization")
                if (auth == "Bearer token_A") {
                    return MockResponse().setResponseCode(401).setBody("""{"error":{"code":401,"message":"Invalid Credentials"}}""")
                }
                if (auth != "Bearer token_B") {
                    return MockResponse().setResponseCode(403)
                }
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/drive/v3/about") -> MockResponse().setBody(
                        """{"user":{"displayName":"Healthy User","emailAddress":"healthy@gmail.com"},"storageQuota":{"limit":"16106127360","usage":"1048576","usageInDrive":"1048576","usageInDriveTrash":"0"}}"""
                    )
                    path.startsWith("/drive/v3/changes/startPageToken") -> MockResponse().setBody("""{"startPageToken":"100"}""")
                    path.startsWith("/drive/v3/files") && !path.contains("pageToken=p2") -> MockResponse().setBody(
                        """{"nextPageToken":"p2","files":[{"id":"f1","name":"vacation.jpg","mimeType":"image/jpeg","size":"5120","parents":["root"],"createdTime":"2026-12-01T10:00:00Z","modifiedTime":"2026-12-01T10:00:00Z","hasThumbnail":true,"md5Checksum":"m1","trashed":false,"starred":false}]}"""
                    )
                    path.startsWith("/drive/v3/files") && path.contains("pageToken=p2") -> MockResponse().setBody(
                        """{"files":[{"id":"f2","name":"clip.mp4","mimeType":"video/mp4","size":"20480","parents":["root"],"createdTime":"2026-12-02T10:00:00Z","modifiedTime":"2026-12-02T10:00:00Z","hasThumbnail":true,"md5Checksum":"m2","trashed":false,"starred":true}]}"""
                    )
                    path.startsWith("/drive/v3/changes") -> MockResponse().setBody(
                        """{"newStartPageToken":"101","changes":[{"fileId":"f1","removed":true}]}"""
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val api = DriveApiClient(tokenProvider, DiagnosticLogger(ctx), baseUrl = server.url("/").toString().trimEnd('/'))
        val syncRepo = DriveSyncRepository(db.accountDao(), db.driveFileDao(), api, DiagnosticLogger(ctx))

        val results = syncRepo.syncAllConnectedAccounts()
        assertTrue(results[accA]!!.isFailure)
        assertTrue(results[accB]!!.isSuccess)

        val updatedA = db.accountDao().getAccount(accA)!!
        val updatedB = db.accountDao().getAccount(accB)!!
        assertEquals(AuthState.AUTH_EXPIRED.name, updatedA.authState)
        assertEquals(AuthState.CONNECTED.name, updatedB.authState)
        assertEquals(16106127360L, updatedB.totalQuotaBytes)
        assertEquals(2, db.driveFileDao().countNonTrashedForAccount(accB))

        // Incremental sync removes f1 when Drive reports removed=true
        val incResult = syncRepo.syncAccount(accB, forceFull = false)
        assertTrue(incResult.isSuccess)
        assertNull(db.driveFileDao().getFile(accB, "f1"))
        assertEquals("clip.mp4", db.driveFileDao().getFile(accB, "f2")?.name)
    }

    @Test
    fun resumableUpload_and_byteRangeDownload_work_end_to_end() = runBlocking {
        val tokenProvider = object : AccountTokenProvider {
            override suspend fun getAccessToken(accountId: String) = "tok_upload"
            override suspend fun invalidateToken(accountId: String, token: String) = Unit
        }
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/upload/drive/v3/files") && request.method == "POST" ->
                        MockResponse().setResponseCode(200).addHeader("Location", "$base/upload-session/xyz")
                    path == "/upload-session/xyz" && request.getHeader("Content-Range")?.startsWith("bytes 0-3/8") == true ->
                        MockResponse().setResponseCode(308).addHeader("Range", "bytes=0-3")
                    path == "/upload-session/xyz" && request.getHeader("Content-Range")?.startsWith("bytes 4-7/8") == true ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"id":"new_id","name":"hello.txt","mimeType":"text/plain","size":"8","trashed":false,"starred":false}"""
                        )
                    path.startsWith("/drive/v3/files/new_id") && request.getHeader("Range") == "bytes=4-" ->
                        MockResponse().setResponseCode(206).setBody("EFGH")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val api = DriveApiClient(tokenProvider, DiagnosticLogger(ctx), baseUrl = base)
        val session = api.initResumableUpload("acc1", "hello.txt", "text/plain", null, 8L)
        val r1 = api.uploadChunk("acc1", session, "text/plain", "ABCD".toByteArray(), 0L, 4, 8L)
        assertTrue(r1 is ResumableChunkResult.Continue)
        assertEquals(4L, (r1 as ResumableChunkResult.Continue).nextOffset)

        val r2 = api.uploadChunk("acc1", session, "text/plain", "EFGH".toByteArray(), 4L, 4, 8L)
        assertTrue(r2 is ResumableChunkResult.Completed)
        assertEquals("new_id", (r2 as ResumableChunkResult.Completed).file.id)

        val dest = File(ctx.cacheDir, "range_dl_test.txt").apply { writeText("ABCD") }
        api.downloadFileRange("acc1", "new_id", dest, startByte = 4L, expectedTotalBytes = 8L)
        assertEquals("ABCDEFGH", dest.readText())
        dest.delete()
        Unit
    }
}
