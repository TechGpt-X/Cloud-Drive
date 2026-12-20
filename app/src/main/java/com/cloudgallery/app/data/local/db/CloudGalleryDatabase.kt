package com.cloudgallery.app.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cloudgallery.app.data.local.db.dao.AccountDao
import com.cloudgallery.app.data.local.db.dao.BackupRecordDao
import com.cloudgallery.app.data.local.db.dao.CustomAlbumDao
import com.cloudgallery.app.data.local.db.dao.DriveFileDao
import com.cloudgallery.app.data.local.db.dao.TransferDao
import com.cloudgallery.app.data.local.db.dao.VaultDao
import com.cloudgallery.app.data.local.db.entity.AccountEntity
import com.cloudgallery.app.data.local.db.entity.AccountSyncStateEntity
import com.cloudgallery.app.data.local.db.entity.BackupRecordEntity
import com.cloudgallery.app.data.local.db.entity.CustomAlbumEntity
import com.cloudgallery.app.data.local.db.entity.CustomAlbumItemEntity
import com.cloudgallery.app.data.local.db.entity.DriveFileEntity
import com.cloudgallery.app.data.local.db.entity.TransferJobEntity
import com.cloudgallery.app.data.local.db.entity.VaultItemEntity

@Database(
    entities = [
        AccountEntity::class,
        AccountSyncStateEntity::class,
        DriveFileEntity::class,
        CustomAlbumEntity::class,
        CustomAlbumItemEntity::class,
        TransferJobEntity::class,
        BackupRecordEntity::class,
        VaultItemEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class CloudGalleryDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun driveFileDao(): DriveFileDao
    abstract fun customAlbumDao(): CustomAlbumDao
    abstract fun transferDao(): TransferDao
    abstract fun backupRecordDao(): BackupRecordDao
    abstract fun vaultDao(): VaultDao

    companion object {
        const val DB_NAME = "cloud_gallery.db"

        /**
         * Preserves all existing account, sync, file, album, transfer, and backup records
         * while adding `vault_items` and `drive_files.sha256Checksum` introduced in v2.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `drive_files` ADD COLUMN `sha256Checksum` TEXT DEFAULT NULL")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_items` (
                        `vaultId` TEXT NOT NULL,
                        `originalName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `encryptedFilePath` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `sha256` TEXT NOT NULL,
                        PRIMARY KEY(`vaultId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun create(context: Context): CloudGalleryDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CloudGalleryDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
