package com.cloudgallery.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.cloudgallery.app.data.local.db.entity.DriveFileEntity
import kotlinx.coroutines.flow.Flow

data class DriveFileWithAccountRow(
    @Embedded val file: DriveFileEntity,
    val accountEmail: String,
    val accountDisplayName: String
)

@Dao
interface DriveFileDao {
    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.isTrashed = 0
          AND f.isFolder = 0
          AND (:accountId IS NULL OR f.accountId = :accountId)
          AND f.category IN (:categories)
          AND (:favouritesOnly = 0 OR f.isFavouriteLocal = 1 OR f.isStarredRemote = 1)
        ORDER BY f.modifiedTimeMs DESC
        """
    )
    fun observeGalleryMedia(
        accountId: String?,
        categories: List<String>,
        favouritesOnly: Boolean
    ): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.isTrashed = 0
          AND f.isFolder = 0
          AND (:accountId IS NULL OR f.accountId = :accountId)
        ORDER BY f.modifiedTimeMs DESC
        """
    )
    fun observeAllNonTrashedFiles(accountId: String?): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.accountId = :accountId
          AND f.isTrashed = 0
          AND (
            (:parentFolderId IS NULL AND (f.parentFolderId IS NULL OR f.parentFolderId = 'root'))
            OR f.parentFolderId = :parentFolderId
          )
        ORDER BY f.isFolder DESC, f.name COLLATE NOCASE ASC
        """
    )
    fun observeFolderChildren(accountId: String, parentFolderId: String?): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.accountId = :accountId
          AND f.isTrashed = 0
          AND f.isFolder = 1
        ORDER BY f.name COLLATE NOCASE ASC
        """
    )
    fun observeAccountFolders(accountId: String): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.isTrashed = 0
          AND f.isFolder = 0
          AND (:accountId IS NULL OR f.accountId = :accountId)
          AND (:category IS NULL OR f.category = :category)
          AND (
            :query = '' OR
            f.name LIKE '%' || :query || '%' OR
            f.extension LIKE '%' || :query || '%' OR
            f.mimeType LIKE '%' || :query || '%' OR
            COALESCE(f.parentFolderName, '') LIKE '%' || :query || '%' OR
            a.email LIKE '%' || :query || '%' OR
            a.displayName LIKE '%' || :query || '%'
          )
        ORDER BY f.modifiedTimeMs DESC
        """
    )
    fun observeSearch(accountId: String?, query: String, category: String?): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.isTrashed = 1
          AND (:accountId IS NULL OR f.accountId = :accountId)
        ORDER BY f.modifiedTimeMs DESC
        """
    )
    fun observeTrashed(accountId: String?): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.cacheState = 'OFFLINE_PINNED'
          AND f.isTrashed = 0
          AND (:accountId IS NULL OR f.accountId = :accountId)
        ORDER BY f.modifiedTimeMs DESC
        """
    )
    fun observeOfflinePinned(accountId: String?): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.lastOpenedMs IS NOT NULL
          AND f.isTrashed = 0
          AND (:accountId IS NULL OR f.accountId = :accountId)
        ORDER BY f.lastOpenedMs DESC
        LIMIT :limit
        """
    )
    fun observeRecentlyOpened(accountId: String?, limit: Int = 50): Flow<List<DriveFileWithAccountRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM drive_files f
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE f.accountId = :accountId AND f.driveFileId = :driveFileId
        LIMIT 1
        """
    )
    suspend fun getFileWithAccount(accountId: String, driveFileId: String): DriveFileWithAccountRow?

    @Query("SELECT * FROM drive_files WHERE accountId = :accountId AND driveFileId = :driveFileId LIMIT 1")
    suspend fun getFile(accountId: String, driveFileId: String): DriveFileEntity?

    @Query("SELECT driveFileId, name FROM drive_files WHERE accountId = :accountId AND isFolder = 1")
    suspend fun getFolderNames(accountId: String): List<FolderNameRow>

    @Query(
        """
        SELECT * FROM drive_files
        WHERE accountId = :accountId
          AND isTrashed = 0
          AND isFolder = 0
          AND (
            (:md5 IS NOT NULL AND md5Checksum = :md5)
            OR (name = :name AND sizeBytes = :sizeBytes AND COALESCE(parentFolderId, 'root') = COALESCE(:parentFolderId, 'root'))
          )
        LIMIT 5
        """
    )
    suspend fun findPotentialUploadDuplicates(
        accountId: String,
        parentFolderId: String?,
        md5: String?,
        name: String,
        sizeBytes: Long
    ): List<DriveFileEntity>

    @Query(
        """
        SELECT * FROM drive_files
        WHERE isTrashed = 0 AND isFolder = 0
          AND (
            (:md5 IS NOT NULL AND md5Checksum = :md5)
            OR (:sha256 IS NOT NULL AND sha256Checksum = :sha256)
            OR (name = :name AND sizeBytes = :sizeBytes)
          )
        LIMIT 10
        """
    )
    suspend fun findBackupMatches(md5: String?, sha256: String?, name: String, sizeBytes: Long): List<DriveFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(files: List<DriveFileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: DriveFileEntity)

    @Query("DELETE FROM drive_files WHERE accountId = :accountId AND driveFileId = :driveFileId")
    suspend fun deleteByIdentity(accountId: String, driveFileId: String)

    @Query("DELETE FROM drive_files WHERE accountId = :accountId")
    suspend fun deleteAllForAccount(accountId: String)

    @Query("SELECT driveFileId FROM drive_files WHERE accountId = :accountId")
    suspend fun getAllFileIdsForAccount(accountId: String): List<String>

    @Query("UPDATE drive_files SET isTrashed = :trashed WHERE accountId = :accountId AND driveFileId = :driveFileId")
    suspend fun setTrashed(accountId: String, driveFileId: String, trashed: Boolean)

    @Query(
        """
        UPDATE drive_files
        SET name = :newName, extension = :newExtension, category = :newCategory
        WHERE accountId = :accountId AND driveFileId = :driveFileId
        """
    )
    suspend fun renameFile(
        accountId: String,
        driveFileId: String,
        newName: String,
        newExtension: String,
        newCategory: String
    )

    @Query(
        """
        UPDATE drive_files
        SET parentFolderId = :parentFolderId, parentFolderName = :parentFolderName
        WHERE accountId = :accountId AND driveFileId = :driveFileId
        """
    )
    suspend fun moveFile(
        accountId: String,
        driveFileId: String,
        parentFolderId: String?,
        parentFolderName: String?
    )

    @Query("UPDATE drive_files SET isFavouriteLocal = :favourite, isStarredRemote = :favourite WHERE accountId = :accountId AND driveFileId = :driveFileId")
    suspend fun setFavourite(accountId: String, driveFileId: String, favourite: Boolean)

    @Query(
        """
        UPDATE drive_files
        SET cacheState = :cacheState, offlineLocalPath = :offlineLocalPath, offlineSizeBytes = :offlineSizeBytes
        WHERE accountId = :accountId AND driveFileId = :driveFileId
        """
    )
    suspend fun updateOfflineState(
        accountId: String,
        driveFileId: String,
        cacheState: String,
        offlineLocalPath: String?,
        offlineSizeBytes: Long
    )

    @Query("UPDATE drive_files SET lastOpenedMs = :openedMs WHERE accountId = :accountId AND driveFileId = :driveFileId")
    suspend fun updateLastOpened(accountId: String, driveFileId: String, openedMs: Long)

    @Query("UPDATE drive_files SET sha256Checksum = :sha256 WHERE accountId = :accountId AND driveFileId = :driveFileId")
    suspend fun updateSha256(accountId: String, driveFileId: String, sha256: String)

    @Query("SELECT COUNT(*) FROM drive_files WHERE accountId = :accountId AND isTrashed = 0")
    suspend fun countNonTrashedForAccount(accountId: String): Int

    @Transaction
    suspend fun pruneRemovedAfterFullSync(accountId: String, seenIds: Set<String>) {
        val existingIds = getAllFileIdsForAccount(accountId)
        for (id in existingIds) {
            if (id !in seenIds) {
                deleteByIdentity(accountId, id)
            }
        }
    }
}

data class FolderNameRow(
    val driveFileId: String,
    val name: String
)
