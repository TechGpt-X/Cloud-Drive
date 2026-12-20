package com.cloudgallery.app.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.cloudgallery.app.data.local.db.dao.BackupRecordDao
import com.cloudgallery.app.data.local.db.dao.DriveFileDao
import com.cloudgallery.app.data.local.db.dao.TransferDao
import com.cloudgallery.app.data.local.db.entity.BackupRecordEntity
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.remote.ResumableChunkResult
import com.cloudgallery.app.data.remote.toEntity
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.LocalMediaItem
import com.cloudgallery.app.domain.model.TransferDirection
import com.cloudgallery.app.security.DiagnosticLogger
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

class StorageCleanupRepository(
    private val context: Context,
    private val backupRecordDao: BackupRecordDao,
    private val driveFileDao: DriveFileDao,
    private val transferDao: TransferDao,
    private val driveApiClient: DriveApiClient,
    private val logger: DiagnosticLogger
) {
    fun observeBackupHistory(): Flow<List<BackupRecordEntity>> = backupRecordDao.observeAllRecords()

    suspend fun scanEligibleLocalMedia(limit: Int = 400): List<LocalMediaItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<LocalMediaItem>()
        val queries = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "image/",
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "video/"
        )

        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
        }.toTypedArray()

        for ((collectionUri, defaultMimePrefix) in queries) {
            runCatching {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    } else -1

                    while (cursor.moveToNext() && results.size < limit) {
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx) ?: continue
                        val mime = cursor.getString(mimeIdx) ?: "${defaultMimePrefix}jpeg"
                        val size = cursor.getLong(sizeIdx)
                        if (size <= 0L) continue
                        val modifiedSec = cursor.getLong(dateIdx)
                        val relPath = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""
                        val itemUri = ContentUris.withAppendedId(collectionUri, id).toString()

                        val record = backupRecordDao.getByLocalUri(itemUri)
                        val driveMatches = driveFileDao.findBackupMatches(
                            md5 = record?.localMd5,
                            sha256 = record?.localSha256,
                            name = name,
                            sizeBytes = size
                        )
                        val verifiedDriveMatch = driveMatches.firstOrNull {
                            it.backupState == BackupState.BACKUP_VERIFIED.name ||
                                (!record?.localMd5.isNullOrBlank() && it.md5Checksum == record?.localMd5)
                        }

                        val state = when {
                            record?.status == "LOCAL_DELETED" -> continue
                            record?.status == "VERIFIED" -> BackupState.BACKUP_VERIFIED
                            record?.status == "UPLOAD_FAILED" -> BackupState.UPLOAD_FAILED
                            record?.status == "UPLOADED" -> BackupState.BACKED_UP
                            verifiedDriveMatch != null -> BackupState.BACKED_UP
                            else -> BackupState.LOCAL_ONLY
                        }

                        results.add(
                            LocalMediaItem(
                                contentUri = itemUri,
                                displayName = name,
                                relativePath = relPath,
                                mimeType = mime,
                                sizeBytes = size,
                                dateModifiedMs = modifiedSec * 1000L,
                                localMd5 = record?.localMd5,
                                localSha256 = record?.localSha256,
                                backupState = state,
                                linkedAccountId = record?.accountId ?: verifiedDriveMatch?.accountId,
                                linkedDriveFileId = record?.driveFileId ?: verifiedDriveMatch?.driveFileId,
                                errorMessage = record?.errorMessage
                            )
                        )
                    }
                }
            }
        }
        results.sortedByDescending { it.dateModifiedMs }
    }

    /**
     * Uploads a local file to Google Drive (or links an exact verified MD5+size match on that account),
     * verifies server metadata + checksum + byte-range retrievability, and ONLY then marks
     * the local copy as VERIFIED and eligible for user-confirmed local deletion.
     */
    suspend fun backupAndVerifyItem(
        item: LocalMediaItem,
        accountId: String,
        parentFolderId: String?
    ): Result<BackupRecordEntity> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(item.contentUri)
        val recordId = backupRecordDao.getByLocalUri(item.contentUri)?.recordId ?: UUID.randomUUID().toString()
        try {
            val (localMd5, localSha256) = context.contentResolver.openInputStream(uri)?.use { stream ->
                FormatUtils.computeMd5AndSha256(stream)
            } ?: throw IllegalStateException("Unable to read local file ${item.displayName}")

            val prefixBytes = ByteArray(1024)
            val prefixRead = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.read(prefixBytes)
            }?.coerceAtLeast(0) ?: 0
            val exactPrefix = prefixBytes.copyOf(prefixRead)

            // Check if exact verified file (MD5 + size) already exists in this account
            val existingMatch = driveFileDao.findPotentialUploadDuplicates(
                accountId = accountId,
                parentFolderId = parentFolderId,
                md5 = localMd5,
                name = item.displayName,
                sizeBytes = item.sizeBytes
            ).firstOrNull { it.md5Checksum == localMd5 && it.sizeBytes == item.sizeBytes }

            val uploadedDto = if (existingMatch != null) {
                driveApiClient.getFileMetadata(accountId, existingMatch.driveFileId)
            } else {
                uploadLocalUriResumable(
                    accountId = accountId,
                    uri = uri,
                    displayName = item.displayName,
                    mimeType = item.mimeType,
                    totalBytes = item.sizeBytes,
                    parentFolderId = parentFolderId
                )
            }

            // Record preliminary UPLOADED state before verification
            backupRecordDao.upsert(
                BackupRecordEntity(
                    recordId = recordId,
                    accountId = accountId,
                    driveFileId = uploadedDto.id,
                    localUri = item.contentUri,
                    localDisplayName = item.displayName,
                    localSizeBytes = item.sizeBytes,
                    localMd5 = localMd5,
                    localSha256 = localSha256,
                    remoteMd5 = uploadedDto.md5Checksum,
                    status = "UPLOADED",
                    verifiedAtMs = null,
                    localDeletedAtMs = null,
                    errorMessage = null
                )
            )

            // Mandatory server + retrievability verification
            val verifiedMeta = verifyCloudBackupIntegrity(
                accountId = accountId,
                driveFileId = uploadedDto.id,
                expectedSizeBytes = item.sizeBytes,
                expectedMd5 = localMd5,
                expectedPrefixBytes = exactPrefix
            )

            val folders = driveFileDao.getFolderNames(accountId).associate { it.driveFileId to it.name }
            val entity = verifiedMeta.toEntity(accountId, null, folders).copy(
                sha256Checksum = localSha256,
                backupState = BackupState.BACKUP_VERIFIED.name
            )
            driveFileDao.upsert(entity)

            val verifiedRecord = BackupRecordEntity(
                recordId = recordId,
                accountId = accountId,
                driveFileId = verifiedMeta.id,
                localUri = item.contentUri,
                localDisplayName = item.displayName,
                localSizeBytes = item.sizeBytes,
                localMd5 = localMd5,
                localSha256 = localSha256,
                remoteMd5 = verifiedMeta.md5Checksum,
                status = "VERIFIED",
                verifiedAtMs = System.currentTimeMillis(),
                localDeletedAtMs = null,
                errorMessage = null
            )
            backupRecordDao.upsert(verifiedRecord)
            logger.i("StorageCleanup", "Verified backup for ${item.displayName} -> ${verifiedMeta.id}")
            Result.success(verifiedRecord)
        } catch (t: Throwable) {
            logger.e("StorageCleanup", "Backup/verification failed for ${item.displayName}", t)
            backupRecordDao.upsert(
                BackupRecordEntity(
                    recordId = recordId,
                    accountId = accountId,
                    driveFileId = null,
                    localUri = item.contentUri,
                    localDisplayName = item.displayName,
                    localSizeBytes = item.sizeBytes,
                    localMd5 = item.localMd5,
                    localSha256 = item.localSha256,
                    remoteMd5 = null,
                    status = "UPLOAD_FAILED",
                    verifiedAtMs = null,
                    localDeletedAtMs = null,
                    errorMessage = t.message ?: "Verification failed"
                )
            )
            Result.failure(t)
        }
    }

    suspend fun verifyCloudBackupIntegrity(
        accountId: String,
        driveFileId: String,
        expectedSizeBytes: Long,
        expectedMd5: String?,
        expectedPrefixBytes: ByteArray?
    ) = driveApiClient.verifyFileRetrievable(
        accountId = accountId,
        fileId = driveFileId,
        expectedSizeBytes = expectedSizeBytes,
        expectedPrefixBytes = expectedPrefixBytes
    ).also { meta ->
        if (!expectedMd5.isNullOrBlank() && !meta.md5Checksum.isNullOrBlank()) {
            if (!expectedMd5.equals(meta.md5Checksum, ignoreCase = true)) {
                throw IllegalStateException("Checksum mismatch between local file and Drive copy.")
            }
        }
    }

    /**
     * Strictly filters candidate URIs against verified backup records in Room.
     * Unverified URIs are NEVER returned for local deletion.
     */
    suspend fun filterOnlyVerifiedDeletableUris(candidateUris: List<Uri>): List<Uri> {
        val verifiedMap = backupRecordDao.getVerifiedPendingDeletion().associateBy { it.localUri }
        return candidateUris.filter { uri ->
            val rec = verifiedMap[uri.toString()]
            rec != null && rec.status == "VERIFIED" && !rec.driveFileId.isNullOrBlank() && rec.verifiedAtMs != null
        }
    }

    suspend fun markLocalFilesDeleted(uris: List<Uri>) {
        val now = System.currentTimeMillis()
        for (uri in uris) {
            val rec = backupRecordDao.getByLocalUri(uri.toString())
            if (rec != null && rec.status == "VERIFIED") {
                backupRecordDao.updateAfterDelete(rec.recordId, "LOCAL_DELETED", now, null)
                if (!rec.driveFileId.isNullOrBlank()) {
                    val existing = driveFileDao.getFile(rec.accountId, rec.driveFileId)
                    if (existing != null) {
                        driveFileDao.upsert(existing.copy(backupState = BackupState.CLOUD_ONLY.name))
                    }
                }
            }
        }
    }

    private suspend fun uploadLocalUriResumable(
        accountId: String,
        uri: Uri,
        displayName: String,
        mimeType: String,
        totalBytes: Long,
        parentFolderId: String?
    ) = withContext(Dispatchers.IO) {
        val sessionUri = driveApiClient.initResumableUpload(
            accountId = accountId,
            name = displayName,
            mimeType = mimeType,
            parentId = parentFolderId,
            totalBytes = totalBytes
        )
        val chunkSize = 512 * 1024
        val buffer = ByteArray(chunkSize)
        var offset = 0L
        context.contentResolver.openInputStream(uri)?.use { stream ->
            while (true) {
                var filled = 0
                while (filled < chunkSize) {
                    val n = stream.read(buffer, filled, chunkSize - filled)
                    if (n <= 0) break
                    filled += n
                }
                if (filled == 0 && totalBytes > 0) {
                    throw IllegalStateException("Unexpected EOF while uploading $displayName")
                }
                val result = driveApiClient.uploadChunk(
                    accountId = accountId,
                    sessionUri = sessionUri,
                    mimeType = mimeType,
                    chunk = buffer,
                    offset = offset,
                    length = filled,
                    totalBytes = totalBytes
                )
                offset += filled
                when (result) {
                    is ResumableChunkResult.Completed -> return@withContext result.file
                    is ResumableChunkResult.Continue -> { /* keep streaming */ }
                }
            }
        } ?: throw IllegalStateException("Could not open local stream for $displayName")
        @Suppress("UNREACHABLE_CODE")
        error("Upload terminated without server confirmation")
    }
}
