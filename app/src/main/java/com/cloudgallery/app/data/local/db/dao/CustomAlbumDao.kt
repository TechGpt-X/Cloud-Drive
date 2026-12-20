package com.cloudgallery.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.cloudgallery.app.data.local.db.entity.CustomAlbumEntity
import com.cloudgallery.app.data.local.db.entity.CustomAlbumItemEntity
import kotlinx.coroutines.flow.Flow

data class CustomAlbumWithStatsRow(
    val albumId: String,
    val name: String,
    val description: String,
    val accountId: String?,
    val driveFolderId: String?,
    val createdAtMs: Long,
    val coverAccountId: String?,
    val coverDriveFileId: String?,
    val itemCount: Int,
    val coverThumbnailLink: String?
)

@Dao
interface CustomAlbumDao {
    @Query(
        """
        SELECT c.*,
               COUNT(i.driveFileId) AS itemCount,
               (SELECT df.thumbnailLink FROM drive_files df
                WHERE df.accountId = c.coverAccountId AND df.driveFileId = c.coverDriveFileId
                LIMIT 1) AS coverThumbnailLink
        FROM custom_albums c
        LEFT JOIN custom_album_items i ON c.albumId = i.albumId
        GROUP BY c.albumId
        ORDER BY c.createdAtMs DESC
        """
    )
    fun observeCustomAlbums(): Flow<List<CustomAlbumWithStatsRow>>

    @Query(
        """
        SELECT f.*, a.email AS accountEmail, a.displayName AS accountDisplayName
        FROM custom_album_items i
        INNER JOIN drive_files f ON i.accountId = f.accountId AND i.driveFileId = f.driveFileId
        INNER JOIN accounts a ON f.accountId = a.accountId
        WHERE i.albumId = :albumId AND f.isTrashed = 0
        ORDER BY f.modifiedTimeMs DESC
        """
    )
    fun observeAlbumFiles(albumId: String): Flow<List<DriveFileWithAccountRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlbum(album: CustomAlbumEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(item: CustomAlbumItemEntity)

    @Query("DELETE FROM custom_album_items WHERE albumId = :albumId AND accountId = :accountId AND driveFileId = :driveFileId")
    suspend fun removeItem(albumId: String, accountId: String, driveFileId: String)

    @Query("DELETE FROM custom_album_items WHERE albumId = :albumId")
    suspend fun deleteAllItems(albumId: String)

    @Query("DELETE FROM custom_albums WHERE albumId = :albumId")
    suspend fun deleteAlbum(albumId: String)
}
