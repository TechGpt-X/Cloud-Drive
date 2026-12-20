package com.cloudgallery.app.data.remote

import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.security.DiagnosticLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class DriveApiClient(
    private val tokenProvider: AccountTokenProvider,
    private val logger: DiagnosticLogger,
    private val baseUrl: String = "https://www.googleapis.com",
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val FILE_FIELDS =
            "id,name,mimeType,size,parents,createdTime,modifiedTime,thumbnailLink,hasThumbnail," +
                "md5Checksum,sha256Checksum,trashed,starred,webViewLink," +
                "imageMediaMetadata(width,height),videoMediaMetadata(width,height,durationMillis)"
    }

    suspend fun getAbout(accountId: String): DriveAboutDto =
        DriveRetryPolicy.withBackoff {
            val url = "$baseUrl/drive/v3/about".toHttpUrl().newBuilder()
                .addQueryParameter(
                    "fields",
                    "user(displayName,emailAddress,photoLink,permissionId),storageQuota(limit,usage,usageInDrive,usageInDriveTrash)"
                )
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            }
            DriveJsonParser.parseAbout(body)
        }

    suspend fun listFiles(
        accountId: String,
        pageToken: String? = null,
        query: String? = null,
        pageSize: Int = 200
    ): DriveFileListResponse = DriveRetryPolicy.withBackoff {
        val urlBuilder = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("pageSize", pageSize.coerceIn(1, 1000).toString())
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("fields", "nextPageToken,files($FILE_FIELDS)")
        if (!pageToken.isNullOrBlank()) {
            urlBuilder.addQueryParameter("pageToken", pageToken)
        }
        if (!query.isNullOrBlank()) {
            urlBuilder.addQueryParameter("q", query)
        }
        val body = executeString(accountId) { token ->
            Request.Builder().url(urlBuilder.build()).header("Authorization", "Bearer $token").get().build()
        }
        DriveJsonParser.parseFileList(body)
    }

    suspend fun getChangesStartPageToken(accountId: String): String =
        DriveRetryPolicy.withBackoff {
            val url = "$baseUrl/drive/v3/changes/startPageToken".toHttpUrl().newBuilder()
                .addQueryParameter("spaces", "drive")
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            }
            JSONObject(body).getString("startPageToken")
        }

    suspend fun listChanges(accountId: String, pageToken: String): DriveChangeListResponse =
        DriveRetryPolicy.withBackoff {
            val url = "$baseUrl/drive/v3/changes".toHttpUrl().newBuilder()
                .addQueryParameter("pageToken", pageToken)
                .addQueryParameter("spaces", "drive")
                .addQueryParameter("includeRemoved", "true")
                .addQueryParameter("pageSize", "200")
                .addQueryParameter("fields", "nextPageToken,newStartPageToken,changes(fileId,removed,file($FILE_FIELDS))")
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            }
            DriveJsonParser.parseChangeList(body)
        }

    suspend fun getFileMetadata(accountId: String, fileId: String): DriveFileDto =
        DriveRetryPolicy.withBackoff {
            val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("fields", FILE_FIELDS)
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            }
            DriveJsonParser.parseFileObject(JSONObject(body))
        }

    suspend fun createFolder(accountId: String, name: String, parentId: String?): DriveFileDto =
        DriveRetryPolicy.withBackoff {
            val json = JSONObject().apply {
                put("name", name)
                put("mimeType", FileCategory.MIME_DRIVE_FOLDER)
                if (!parentId.isNullOrBlank() && parentId != "root") {
                    put("parents", JSONArray().put(parentId))
                }
            }
            val url = "$baseUrl/drive/v3/files".toHttpUrl().newBuilder()
                .addQueryParameter("fields", FILE_FIELDS)
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .post(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            DriveJsonParser.parseFileObject(JSONObject(body))
        }

    suspend fun renameFile(accountId: String, fileId: String, newName: String): DriveFileDto =
        DriveRetryPolicy.withBackoff {
            val json = JSONObject().put("name", newName)
            val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("fields", FILE_FIELDS)
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .patch(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            DriveJsonParser.parseFileObject(JSONObject(body))
        }

    suspend fun moveFile(
        accountId: String,
        fileId: String,
        newParentId: String,
        previousParents: List<String>
    ): DriveFileDto = DriveRetryPolicy.withBackoff {
        val urlBuilder = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("addParents", newParentId)
            .addQueryParameter("fields", FILE_FIELDS)
        val remove = previousParents.filter { it.isNotBlank() }.joinToString(",")
        if (remove.isNotBlank()) {
            urlBuilder.addQueryParameter("removeParents", remove)
        }
        val body = executeString(accountId) { token ->
            Request.Builder()
                .url(urlBuilder.build())
                .header("Authorization", "Bearer $token")
                .patch("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }
        DriveJsonParser.parseFileObject(JSONObject(body))
    }

    suspend fun copyFile(
        accountId: String,
        fileId: String,
        newName: String,
        targetParentId: String?
    ): DriveFileDto = DriveRetryPolicy.withBackoff {
        val json = JSONObject().apply {
            put("name", newName)
            if (!targetParentId.isNullOrBlank()) {
                put("parents", JSONArray().put(targetParentId))
            }
        }
        val url = "$baseUrl/drive/v3/files/$fileId/copy".toHttpUrl().newBuilder()
            .addQueryParameter("fields", FILE_FIELDS)
            .build()
        val body = executeString(accountId) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }
        DriveJsonParser.parseFileObject(JSONObject(body))
    }

    suspend fun setTrashed(accountId: String, fileId: String, trashed: Boolean): DriveFileDto =
        DriveRetryPolicy.withBackoff {
            val json = JSONObject().put("trashed", trashed)
            val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("fields", FILE_FIELDS)
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .patch(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            DriveJsonParser.parseFileObject(JSONObject(body))
        }

    suspend fun setStarred(accountId: String, fileId: String, starred: Boolean): DriveFileDto =
        DriveRetryPolicy.withBackoff {
            val json = JSONObject().put("starred", starred)
            val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("fields", FILE_FIELDS)
                .build()
            val body = executeString(accountId) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .patch(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            }
            DriveJsonParser.parseFileObject(JSONObject(body))
        }

    suspend fun deletePermanently(accountId: String, fileId: String) {
        DriveRetryPolicy.withBackoff {
            val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl()
            executeVoid(accountId) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
            }
        }
    }

    suspend fun downloadFileRange(
        accountId: String,
        fileId: String,
        destFile: File,
        startByte: Long = 0L,
        expectedTotalBytes: Long = -1L,
        isWorkspaceExportMime: String? = null,
        shouldAbort: () -> Boolean = { false },
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val url = if (isWorkspaceExportMime != null) {
            "$baseUrl/drive/v3/files/$fileId/export".toHttpUrl().newBuilder()
                .addQueryParameter("mimeType", isWorkspaceExportMime)
                .build()
        } else {
            "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
                .addQueryParameter("alt", "media")
                .build()
        }

        var token = tokenProvider.getAccessToken(accountId)
        var attempt = 0
        while (attempt < 2) {
            attempt++
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
            if (startByte > 0L && isWorkspaceExportMime == null) {
                reqBuilder.header("Range", "bytes=$startByte-")
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 && attempt == 1) {
                    tokenProvider.invalidateToken(accountId, token)
                    token = tokenProvider.getAccessToken(accountId)
                    return@use
                }
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string()
                    throw buildApiException(resp.code, errBody)
                }
                val respBody = resp.body ?: throw DriveApiException(500, null, "Empty response body")
                val append = startByte > 0L && resp.code == 206
                val baseOffset = if (append) startByte else 0L
                val contentLength = respBody.contentLength()
                val totalBytes = when {
                    expectedTotalBytes > 0L -> expectedTotalBytes
                    contentLength > 0L -> baseOffset + contentLength
                    else -> -1L
                }
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile, append).use { fos ->
                    val buffer = ByteArray(32 * 1024)
                    var written = baseOffset
                    val input = respBody.byteStream()
                    while (true) {
                        if (shouldAbort()) {
                            throw InterruptedException("Download paused or cancelled")
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        fos.write(buffer, 0, read)
                        written += read
                        onProgress(written, totalBytes)
                    }
                    fos.flush()
                }
                return@withContext
            }
        }
    }

    /**
     * Probes Google Drive directly to verify a backed-up file can be retrieved after upload
     * before allowing deletion of local originals.
     */
    suspend fun verifyFileRetrievable(
        accountId: String,
        fileId: String,
        expectedSizeBytes: Long,
        expectedPrefixBytes: ByteArray? = null
    ): DriveFileDto = withContext(Dispatchers.IO) {
        val meta = getFileMetadata(accountId, fileId)
        if (meta.trashed) {
            throw IllegalStateException("Uploaded file is marked trashed on Drive.")
        }
        if (expectedSizeBytes >= 0 && meta.sizeBytes != expectedSizeBytes) {
            throw IllegalStateException("Remote size (${meta.sizeBytes}) does not match local size ($expectedSizeBytes).")
        }
        if (expectedSizeBytes == 0L) {
            return@withContext meta
        }

        val probeEnd = minOf(expectedSizeBytes - 1L, 1023L)
        val url = "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val bytes = executeBytes(accountId) { token ->
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Range", "bytes=0-$probeEnd")
                .get()
                .build()
        }
        if (bytes.isEmpty()) {
            throw IllegalStateException("Drive returned 0 bytes during retrievability probe.")
        }
        if (expectedPrefixBytes != null && expectedPrefixBytes.isNotEmpty()) {
            val checkLen = minOf(expectedPrefixBytes.size, bytes.size)
            for (i in 0 until checkLen) {
                if (expectedPrefixBytes[i] != bytes[i]) {
                    throw IllegalStateException("Drive byte-range content mismatch at byte $i.")
                }
            }
        }
        meta
    }

    suspend fun initResumableUpload(
        accountId: String,
        name: String,
        mimeType: String,
        parentId: String?,
        totalBytes: Long
    ): String = withContext(Dispatchers.IO) {
        val metadata = JSONObject().apply {
            put("name", name)
            if (!parentId.isNullOrBlank() && parentId != "root") {
                put("parents", JSONArray().put(parentId))
            }
        }
        val url = "$baseUrl/upload/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "resumable")
            .addQueryParameter("fields", FILE_FIELDS)
            .build()

        var token = tokenProvider.getAccessToken(accountId)
        for (attempt in 1..2) {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Content-Type", mimeType)
                .apply {
                    if (totalBytes >= 0) header("X-Upload-Content-Length", totalBytes.toString())
                }
                .post(metadata.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 && attempt == 1) {
                    tokenProvider.invalidateToken(accountId, token)
                    token = tokenProvider.getAccessToken(accountId)
                    return@use
                }
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, resp.body?.string())
                }
                val location = resp.header("Location")
                if (location.isNullOrBlank()) {
                    throw DriveApiException(500, null, "Drive did not return resumable upload Location header.")
                }
                return@withContext location
            }
        }
        throw DriveApiException(401, null, "Authentication failed while initiating upload.", isAuthExpired = true)
    }

    suspend fun queryResumableUploadOffset(
        accountId: String,
        sessionUri: String,
        totalBytes: Long
    ): Long = withContext(Dispatchers.IO) {
        val emptyBody = ByteArray(0).toRequestBody(null)
        val token = tokenProvider.getAccessToken(accountId)
        val req = Request.Builder()
            .url(sessionUri)
            .header("Authorization", "Bearer $token")
            .header("Content-Range", "bytes */$totalBytes")
            .put(emptyBody)
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            when (resp.code) {
                308 -> parseRangeEndPlusOne(resp.header("Range"))
                200, 201 -> totalBytes
                else -> 0L
            }
        }
    }

    suspend fun uploadChunk(
        accountId: String,
        sessionUri: String,
        mimeType: String,
        chunk: ByteArray,
        offset: Long,
        length: Int,
        totalBytes: Long
    ): ResumableChunkResult = withContext(Dispatchers.IO) {
        val mediaType = mimeType.toMediaType()
        val body = object : RequestBody() {
            override fun contentType() = mediaType
            override fun contentLength(): Long = length.toLong()
            override fun writeTo(sink: BufferedSink) {
                sink.write(chunk, 0, length)
            }
        }

        var token = tokenProvider.getAccessToken(accountId)
        for (attempt in 1..2) {
            val reqBuilder = Request.Builder()
                .url(sessionUri)
                .header("Authorization", "Bearer $token")
                .put(body)
            if (totalBytes > 0) {
                val end = offset + length - 1
                reqBuilder.header("Content-Range", "bytes $offset-$end/$totalBytes")
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 401 && attempt == 1) {
                    tokenProvider.invalidateToken(accountId, token)
                    token = tokenProvider.getAccessToken(accountId)
                    return@use
                }
                if (resp.code == 308) {
                    val nextOffset = parseRangeEndPlusOne(resp.header("Range"))
                        .takeIf { it > offset } ?: (offset + length)
                    return@withContext ResumableChunkResult.Continue(nextOffset)
                }
                if (resp.isSuccessful) {
                    val respText = resp.body?.string().orEmpty()
                    val dto = DriveJsonParser.parseFileObject(JSONObject(respText))
                    return@withContext ResumableChunkResult.Completed(dto)
                }
                throw buildApiException(resp.code, resp.body?.string())
            }
        }
        throw DriveApiException(401, null, "Authentication expired during upload.", isAuthExpired = true)
    }

    suspend fun fetchAuthenticatedBytes(accountId: String, url: String, maxBytes: Int = 2 * 1024 * 1024): ByteArray =
        withContext(Dispatchers.IO) {
            executeBytes(accountId, maxBytes = maxBytes) { token ->
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
            }
        }

    fun buildMediaStreamUrl(fileId: String): String =
        "$baseUrl/drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
            .toString()

    private fun parseRangeEndPlusOne(rangeHeader: String?): Long {
        if (rangeHeader.isNullOrBlank()) return 0L
        val dashIdx = rangeHeader.lastIndexOf('-')
        if (dashIdx < 0) return 0L
        val end = rangeHeader.substring(dashIdx + 1).trim().toLongOrNull() ?: return 0L
        return end + 1L
    }

    private suspend fun executeString(accountId: String, requestFactory: (String) -> Request): String =
        withContext(Dispatchers.IO) {
            var token = tokenProvider.getAccessToken(accountId)
            for (attempt in 1..2) {
                okHttpClient.newCall(requestFactory(token)).execute().use { resp ->
                    if (resp.code == 401 && attempt == 1) {
                        tokenProvider.invalidateToken(accountId, token)
                        token = tokenProvider.getAccessToken(accountId)
                        return@use
                    }
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw buildApiException(resp.code, bodyStr)
                    }
                    return@withContext bodyStr
                }
            }
            throw DriveApiException(401, null, "Authentication expired", isAuthExpired = true)
        }

    private suspend fun executeVoid(accountId: String, requestFactory: (String) -> Request) =
        withContext(Dispatchers.IO) {
            var token = tokenProvider.getAccessToken(accountId)
            for (attempt in 1..2) {
                okHttpClient.newCall(requestFactory(token)).execute().use { resp ->
                    if (resp.code == 401 && attempt == 1) {
                        tokenProvider.invalidateToken(accountId, token)
                        token = tokenProvider.getAccessToken(accountId)
                        return@use
                    }
                    if (!resp.isSuccessful) {
                        throw buildApiException(resp.code, resp.body?.string())
                    }
                    return@withContext
                }
            }
        }

    private suspend fun executeBytes(
        accountId: String,
        maxBytes: Int = 4 * 1024 * 1024,
        requestFactory: (String) -> Request
    ): ByteArray = withContext(Dispatchers.IO) {
        var token = tokenProvider.getAccessToken(accountId)
        for (attempt in 1..2) {
            okHttpClient.newCall(requestFactory(token)).execute().use { resp ->
                if (resp.code == 401 && attempt == 1) {
                    tokenProvider.invalidateToken(accountId, token)
                    token = tokenProvider.getAccessToken(accountId)
                    return@use
                }
                if (!resp.isSuccessful) {
                    throw buildApiException(resp.code, resp.body?.string())
                }
                val stream = resp.body?.byteStream() ?: return@withContext ByteArray(0)
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < maxBytes) {
                    val toRead = minOf(buf.size, maxBytes - total)
                    val n = stream.read(buf, 0, toRead)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                return@withContext out.toByteArray()
            }
        }
        throw DriveApiException(401, null, "Authentication expired", isAuthExpired = true)
    }

    private fun buildApiException(code: Int, body: String?): DriveApiException {
        val (reason, msg) = DriveJsonParser.parseErrorReason(body)
        val safeMessage = msg ?: "Google Drive request failed (HTTP $code)"
        logger.w("DriveApiClient", "Drive HTTP $code reason=$reason msg=$safeMessage")
        return DriveApiException(
            httpCode = code,
            reason = reason,
            message = safeMessage
        )
    }
}
