package com.cloudgallery.app

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.cloudgallery.app.data.local.db.CloudGalleryDatabase
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.PhotosFilterTab
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.security.DiagnosticLogger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseMigrationAndIsolationTest {

    private val dbName = "migration_isolation_test.db"

    @After
    fun cleanup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(dbName)
    }

    @Test
    fun migration_1_to_2_preserves_records_and_enforces_account_isolation() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.deleteDatabase(dbName)

        // 1. Create exact v1 SQLite database before MIGRATION_1_2
        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `accounts` (
                            `accountId` TEXT NOT NULL, `email` TEXT NOT NULL, `displayName` TEXT NOT NULL,
                            `photoUrl` TEXT, `totalQuotaBytes` INTEGER NOT NULL, `usedBytes` INTEGER NOT NULL,
                            `usedInDriveBytes` INTEGER NOT NULL, `usedInTrashBytes` INTEGER NOT NULL,
                            `isDefault` INTEGER NOT NULL, `authState` TEXT NOT NULL, `lastError` TEXT,
                            `grantedScopes` TEXT NOT NULL, `addedAtEpochMs` INTEGER NOT NULL,
                            PRIMARY KEY(`accountId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `account_sync_states` (
                            `accountId` TEXT NOT NULL, `changesPageToken` TEXT, `nextListPageToken` TEXT,
                            `lastSyncEpochMs` INTEGER NOT NULL, `lastFullSyncEpochMs` INTEGER NOT NULL,
                            `syncInProgress` INTEGER NOT NULL, `indexedFileCount` INTEGER NOT NULL,
                            `lastError` TEXT, PRIMARY KEY(`accountId`),
                            FOREIGN KEY(`accountId`) REFERENCES `accounts`(`accountId`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `drive_files` (
                            `accountId` TEXT NOT NULL, `driveFileId` TEXT NOT NULL, `name` TEXT NOT NULL,
                            `extension` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `category` TEXT NOT NULL,
                            `sizeBytes` INTEGER NOT NULL, `parentFolderId` TEXT, `parentFolderName` TEXT,
                            `createdTimeMs` INTEGER NOT NULL, `modifiedTimeMs` INTEGER NOT NULL,
                            `thumbnailLink` TEXT, `hasThumbnail` INTEGER NOT NULL, `md5Checksum` TEXT,
                            `isFolder` INTEGER NOT NULL, `isTrashed` INTEGER NOT NULL, `isStarredRemote` INTEGER NOT NULL,
                            `isFavouriteLocal` INTEGER NOT NULL, `widthPx` INTEGER, `heightPx` INTEGER,
                            `durationMs` INTEGER, `cacheState` TEXT NOT NULL, `offlineLocalPath` TEXT,
                            `offlineSizeBytes` INTEGER NOT NULL, `backupState` TEXT NOT NULL, `syncState` TEXT NOT NULL,
                            `lastOpenedMs` INTEGER, `webViewLink` TEXT, `isGoogleWorkspaceDoc` INTEGER NOT NULL,
                            PRIMARY KEY(`accountId`, `driveFileId`),
                            FOREIGN KEY(`accountId`) REFERENCES `accounts`(`accountId`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_drive_files_accountId_isTrashed_category_modifiedTimeMs` ON `drive_files` (`accountId`, `isTrashed`, `category`, `modifiedTimeMs`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_drive_files_accountId_parentFolderId_isTrashed` ON `drive_files` (`accountId`, `parentFolderId`, `isTrashed`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_drive_files_md5Checksum_sizeBytes` ON `drive_files` (`md5Checksum`, `sizeBytes`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_drive_files_name` ON `drive_files` (`name`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_drive_files_isFavouriteLocal` ON `drive_files` (`isFavouriteLocal`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_drive_files_cacheState` ON `drive_files` (`cacheState`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `custom_albums` (`albumId` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `accountId` TEXT, `driveFolderId` TEXT, `createdAtMs` INTEGER NOT NULL, `coverAccountId` TEXT, `coverDriveFileId` TEXT, PRIMARY KEY(`albumId`))")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `custom_album_items` (`albumId` TEXT NOT NULL, `accountId` TEXT NOT NULL, `driveFileId` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`albumId`, `accountId`, `driveFileId`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_album_items_accountId_driveFileId` ON `custom_album_items` (`accountId`, `driveFileId`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `transfer_jobs` (`jobId` TEXT NOT NULL, `direction` TEXT NOT NULL, `accountId` TEXT NOT NULL, `driveFileId` TEXT, `parentFolderId` TEXT, `localUriOrPath` TEXT NOT NULL, `fileName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `totalBytes` INTEGER NOT NULL, `transferredBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `resumableSessionUri` TEXT, `errorMessage` TEXT, `verifyBackup` INTEGER NOT NULL, `saveToPublicMediaStore` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `workRequestId` TEXT, PRIMARY KEY(`jobId`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_jobs_status_direction` ON `transfer_jobs` (`status`, `direction`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_transfer_jobs_accountId_createdAtMs` ON `transfer_jobs` (`accountId`, `createdAtMs`)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `backup_records` (`recordId` TEXT NOT NULL, `accountId` TEXT NOT NULL, `driveFileId` TEXT, `localUri` TEXT NOT NULL, `localDisplayName` TEXT NOT NULL, `localSizeBytes` INTEGER NOT NULL, `localMd5` TEXT, `localSha256` TEXT, `remoteMd5` TEXT, `status` TEXT NOT NULL, `verifiedAtMs` INTEGER, `localDeletedAtMs` INTEGER, `errorMessage` TEXT, PRIMARY KEY(`recordId`))")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_records_localUri` ON `backup_records` (`localUri`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_records_accountId_driveFileId` ON `backup_records` (`accountId`, `driveFileId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_records_localSha256` ON `backup_records` (`localSha256`)")

                    // Seed 2 isolated accounts + identical driveFileId & filename in both accounts
                    db.execSQL("INSERT INTO accounts VALUES ('google:one@gmail.com', 'one@gmail.com', 'One', NULL, 15000000000, 1000, 900, 100, 1, 'CONNECTED', NULL, 'drive', 1000)")
                    db.execSQL("INSERT INTO accounts VALUES ('google:two@gmail.com', 'two@gmail.com', 'Two', NULL, 15000000000, 2000, 1900, 100, 0, 'CONNECTED', NULL, 'drive', 2000)")
                    db.execSQL("INSERT INTO drive_files VALUES ('google:one@gmail.com', 'shared_fid', 'IMG_001.jpg', 'jpg', 'image/jpeg', 'IMAGE', 1200, 'root', 'My Drive', 5000, 5000, NULL, 0, 'md5_1', 0, 0, 0, 0, 100, 100, NULL, 'NONE', NULL, 0, 'CLOUD_ONLY', 'SYNCED', NULL, NULL, 0)")
                    db.execSQL("INSERT INTO drive_files VALUES ('google:two@gmail.com', 'shared_fid', 'IMG_001.jpg', 'jpg', 'image/jpeg', 'IMAGE', 2400, 'root', 'My Drive', 6000, 6000, NULL, 0, 'md5_2', 0, 0, 0, 0, 200, 200, NULL, 'NONE', NULL, 0, 'CLOUD_ONLY', 'SYNCED', NULL, NULL, 0)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

        // 2. Open with Room v2 and MIGRATION_1_2
        val migratedDb = Room.databaseBuilder(ctx, CloudGalleryDatabase::class.java, dbName)
            .addMigrations(CloudGalleryDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        val accounts = migratedDb.accountDao().getAllAccounts()
        assertEquals(2, accounts.size)

        val f1 = migratedDb.driveFileDao().getFile("google:one@gmail.com", "shared_fid")
        val f2 = migratedDb.driveFileDao().getFile("google:two@gmail.com", "shared_fid")
        assertNotNull(f1)
        assertNotNull(f2)
        assertEquals(1200L, f1!!.sizeBytes)
        assertEquals(2400L, f2!!.sizeBytes)

        val dummyToken = object : AccountTokenProvider {
            override suspend fun getAccessToken(accountId: String) = "tok"
            override suspend fun invalidateToken(accountId: String, token: String) = Unit
        }
        val api = DriveApiClient(dummyToken, DiagnosticLogger(ctx))
        val fileRepo = FileRepository(
            context = ctx,
            driveFileDao = migratedDb.driveFileDao(),
            customAlbumDao = migratedDb.customAlbumDao(),
            driveApiClient = api,
            cacheRepository = CacheRepository(ctx, migratedDb.driveFileDao(), api)
        )

        // Single-account query returns ONLY account one's photo
        val accOnePhotos = fileRepo.observeGalleryMedia("google:one@gmail.com", PhotosFilterTab.ALL_PHOTOS, SortOrder.NEWEST).first()
        assertEquals(1, accOnePhotos.size)
        assertEquals("one@gmail.com", accOnePhotos.first().accountEmail)

        // Unified query returns BOTH accounts' photos
        val unifiedPhotos = fileRepo.observeGalleryMedia(null, PhotosFilterTab.ALL_PHOTOS, SortOrder.NEWEST).first()
        assertEquals(2, unifiedPhotos.size)

        // Disconnecting Account One deletes ONLY Account One's records
        migratedDb.accountDao().deleteAccount("google:one@gmail.com")
        val remaining = fileRepo.observeGalleryMedia(null, PhotosFilterTab.ALL_PHOTOS, SortOrder.NEWEST).first()
        assertEquals(1, remaining.size)
        assertEquals("two@gmail.com", remaining.first().accountEmail)

        migratedDb.close()
    }
}
