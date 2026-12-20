package com.cloudgallery.app.data.remote

import com.cloudgallery.app.data.local.db.entity.DriveFileEntity
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.CacheState
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.SyncState
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class DriveAboutDto(
    val displayName: String,
    val emailAddress: String,
    val photoLink: String?,
    val limitBytes: Long,
    val usageBytes: Long,
    val usageInDriveBytes: Long,
    val usageInTrashBytes: Long
)

data class DriveFileDto(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val parents: List<String>,
    val createdTimeMs: Long,
    val modifiedTimeMs: Long,
    val thumbnailLink: String?,
    val hasThumbnail: Boolean,
    val md5Checksum: String?,
    val sha256Checksum: String?,
    val trashed: Boolean,
    val starred: Boolean,
    val webViewLink: String?,
    val widthPx: Int?,
    val heightPx: Int?,
    val durationMs: Long?
)

data class DriveFileListResponse(
    val files: List<DriveFileDto>,
    val nextPageToken: String?
)

data class DriveChangeDto(
    val fileId: String,
    val removed: Boolean,
    val file: DriveFileDto?
)

data class DriveChangeListResponse(
    val changes: List<DriveChangeDto>,
    val nextPageToken: String?,
    val newStartPageToken: String?
)

sealed class ResumableChunkResult {
    data class Continue(val nextOffset: Long) : ResumableChunkResult()
    data class Completed(val file: DriveFileDto) : ResumableChunkResult()
}

class DriveApiException(
    val httpCode: Int,
    val reason: String?,
    message: String,
    val isAuthExpired: Boolean = httpCode == 401,
    val isRateLimited: Boolean = httpCode == 429 || (httpCode == 403 && reason in setOf("rateLimitExceeded", "userRateLimitExceeded")),
    cause: Throwable? = null
) : Exception(message, cause)

object DriveJsonParser {
    fun parseAbout(json: String): DriveAboutDto {
        val root = JSONObject(json)
        val user = root.optJSONObject("user") ?: JSONObject()
        val quota = root.optJSONObject("storageQuota") ?: JSONObject()
        return DriveAboutDto(
            displayName = user.optString("displayName").ifBlank { user.optString("emailAddress") },
            emailAddress = user.optString("emailAddress"),
            photoLink = user.optString("photoLink").takeIf { it.isNotBlank() },
            limitBytes = quota.optString("limit").toLongOrNull() ?: 0L,
            usageBytes = quota.optString("usage").toLongOrNull() ?: 0L,
            usageInDriveBytes = quota.optString("usageInDrive").toLongOrNull() ?: 0L,
            usageInTrashBytes = quota.optString("usageInDriveTrash").toLongOrNull() ?: 0L
        )
    }

    fun parseFileList(json: String): DriveFileListResponse {
        val root = JSONObject(json)
        val arr = root.optJSONArray("files") ?: JSONArray()
        val list = ArrayList<DriveFileDto>(arr.length())
        for (i in 0 until arr.length()) {
            list.add(parseFileObject(arr.getJSONObject(i)))
        }
        return DriveFileListResponse(
            files = list,
            nextPageToken = root.optString("nextPageToken").takeIf { it.isNotBlank() }
        )
    }

    fun parseChangeList(json: String): DriveChangeListResponse {
        val root = JSONObject(json)
        val arr = root.optJSONArray("changes") ?: JSONArray()
        val changes = ArrayList<DriveChangeDto>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val fileObj = obj.optJSONObject("file")
            changes.add(
                DriveChangeDto(
                    fileId = obj.optString("fileId"),
                    removed = obj.optBoolean("removed", false),
                    file = fileObj?.let { parseFileObject(it) }
                )
            )
        }
        return DriveChangeListResponse(
            changes = changes,
            nextPageToken = root.optString("nextPageToken").takeIf { it.isNotBlank() },
            newStartPageToken = root.optString("newStartPageToken").takeIf { it.isNotBlank() }
        )
    }

    fun parseFileObject(obj: JSONObject): DriveFileDto {
        val parentsArr = obj.optJSONArray("parents")
        val parents = buildList {
            if (parentsArr != null) {
                for (i in 0 until parentsArr.length()) {
                    val p = parentsArr.optString(i)
                    if (p.isNotBlank()) add(p)
                }
            }
        }
        val imageMeta = obj.optJSONObject("imageMediaMetadata")
        val videoMeta = obj.optJSONObject("videoMediaMetadata")
        val width = videoMeta?.optInt("width")?.takeIf { it > 0 }
            ?: imageMeta?.optInt("width")?.takeIf { it > 0 }
        val height = videoMeta?.optInt("height")?.takeIf { it > 0 }
            ?: imageMeta?.optInt("height")?.takeIf { it > 0 }
        val duration = videoMeta?.optString("durationMillis")?.toLongOrNull()
            ?: videoMeta?.optLong("durationMillis")?.takeIf { it > 0 }

        return DriveFileDto(
            id = obj.getString("id"),
            name = obj.optString("name", "Untitled"),
            mimeType = obj.optString("mimeType", "application/octet-stream"),
            sizeBytes = obj.optString("size").toLongOrNull() ?: obj.optLong("size", 0L),
            parents = parents,
            createdTimeMs = parseRfc3339(obj.optString("createdTime")),
            modifiedTimeMs = parseRfc3339(obj.optString("modifiedTime")),
            thumbnailLink = obj.optString("thumbnailLink").takeIf { it.isNotBlank() },
            hasThumbnail = obj.optBoolean("hasThumbnail", false),
            md5Checksum = obj.optString("md5Checksum").takeIf { it.isNotBlank() },
            sha256Checksum = obj.optString("sha256Checksum").takeIf { it.isNotBlank() },
            trashed = obj.optBoolean("trashed", false),
            starred = obj.optBoolean("starred", false),
            webViewLink = obj.optString("webViewLink").takeIf { it.isNotBlank() },
            widthPx = width,
            heightPx = height,
            durationMs = duration
        )
    }

    fun parseErrorReason(body: String?): Pair<String?, String?> {
        if (body.isNullOrBlank()) return null to null
        return runCatching {
            val root = JSONObject(body)
            val err = root.optJSONObject("error") ?: return null to null
            val message = err.optString("message").takeIf { it.isNotBlank() }
            val errorsArr = err.optJSONArray("errors")
            val reason = errorsArr?.optJSONObject(0)?.optString("reason")?.takeIf { it.isNotBlank() }
            reason to message
        }.getOrDefault(null to null)
    }

    private fun parseRfc3339(value: String): Long {
        if (value.isBlank()) return 0L
        return runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(0L)
    }
}

fun DriveFileDto.toEntity(
    accountId: String,
    existing: DriveFileEntity? = null,
    folderNames: Map<String, String> = emptyMap()
): DriveFileEntity {
    val category = FileCategory.classify(mimeType, name)
    val ext = FileCategory.extractExtension(name)
    val parentId = parents.firstOrNull()
    val parentName = parentId?.let { folderNames[it] } ?: existing?.parentFolderName
    return DriveFileEntity(
        accountId = accountId,
        driveFileId = id,
        name = name,
        extension = ext,
        mimeType = mimeType,
        category = category.name,
        sizeBytes = sizeBytes,
        parentFolderId = parentId,
        parentFolderName = parentName,
        createdTimeMs = createdTimeMs,
        modifiedTimeMs = modifiedTimeMs,
        thumbnailLink = thumbnailLink,
        hasThumbnail = hasThumbnail || !thumbnailLink.isNullOrBlank(),
        md5Checksum = md5Checksum,
        sha256Checksum = sha256Checksum ?: existing?.sha256Checksum,
        isFolder = category == FileCategory.FOLDER,
        isTrashed = trashed,
        isStarredRemote = starred,
        isFavouriteLocal = existing?.isFavouriteLocal ?: starred,
        widthPx = widthPx,
        heightPx = heightPx,
        durationMs = durationMs,
        cacheState = existing?.cacheState ?: CacheState.NONE.name,
        offlineLocalPath = existing?.offlineLocalPath,
        offlineSizeBytes = existing?.offlineSizeBytes ?: 0L,
        backupState = existing?.backupState ?: BackupState.CLOUD_ONLY.name,
        syncState = SyncState.SYNCED.name,
        lastOpenedMs = existing?.lastOpenedMs,
        webViewLink = webViewLink,
        isGoogleWorkspaceDoc = FileCategory.isGoogleWorkspaceType(mimeType)
    )
}
