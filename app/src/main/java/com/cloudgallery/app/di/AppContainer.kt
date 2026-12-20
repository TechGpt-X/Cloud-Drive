package com.cloudgallery.app.di

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.cloudgallery.app.data.local.db.CloudGalleryDatabase
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.local.prefs.cloudGalleryDataStore
import com.cloudgallery.app.data.remote.AccountTokenProvider
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.remote.GoogleAuthManager
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.BillingRepository
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.DriveSyncRepository
import com.cloudgallery.app.data.repository.DriveThumbnailFetcher
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.repository.StorageCleanupRepository
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.data.repository.VaultRepository
import com.cloudgallery.app.security.DiagnosticLogger
import com.cloudgallery.app.security.KeystoreCryptoManager
import java.io.File

class AppContainer(
    context: Context,
    databaseOverride: CloudGalleryDatabase? = null,
    driveBaseUrl: String = "https://www.googleapis.com",
    tokenProviderOverride: AccountTokenProvider? = null
) {
    private val appContext = context.applicationContext

    val logger = DiagnosticLogger(appContext)
    val cryptoManager = KeystoreCryptoManager()
    val database = databaseOverride ?: CloudGalleryDatabase.create(appContext)

    val accountDao = database.accountDao()
    val driveFileDao = database.driveFileDao()
    val customAlbumDao = database.customAlbumDao()
    val transferDao = database.transferDao()
    val backupRecordDao = database.backupRecordDao()
    val vaultDao = database.vaultDao()

    val prefsRepository = UserPreferencesRepository(appContext.cloudGalleryDataStore)
    val googleAuthManager = GoogleAuthManager(appContext, accountDao, logger)
    val activeTokenProvider: AccountTokenProvider = tokenProviderOverride ?: googleAuthManager
    val driveApiClient = DriveApiClient(activeTokenProvider, logger, baseUrl = driveBaseUrl)

    val cacheRepository = CacheRepository(appContext, driveFileDao, driveApiClient)
    val accountRepository = AccountRepository(
        accountDao = accountDao,
        transferDao = transferDao,
        prefsRepo = prefsRepository,
        googleAuthManager = googleAuthManager,
        cacheRepository = cacheRepository
    )
    val driveSyncRepository = DriveSyncRepository(
        accountDao = accountDao,
        driveFileDao = driveFileDao,
        driveApiClient = driveApiClient,
        logger = logger
    )
    val fileRepository = FileRepository(
        context = appContext,
        driveFileDao = driveFileDao,
        customAlbumDao = customAlbumDao,
        driveApiClient = driveApiClient,
        cacheRepository = cacheRepository
    )
    val transferRepository = TransferRepository(
        context = appContext,
        transferDao = transferDao,
        driveFileDao = driveFileDao,
        prefsRepo = prefsRepository
    )
    val storageCleanupRepository = StorageCleanupRepository(
        context = appContext,
        backupRecordDao = backupRecordDao,
        driveFileDao = driveFileDao,
        transferDao = transferDao,
        driveApiClient = driveApiClient,
        logger = logger
    )
    val vaultRepository = VaultRepository(
        context = appContext,
        vaultDao = vaultDao,
        cryptoProvider = cryptoManager
    )
    val billingRepository = BillingRepository(
        context = appContext,
        prefsRepo = prefsRepository,
        logger = logger
    )

    val imageLoader: ImageLoader = ImageLoader.Builder(appContext)
        .components {
            add(DriveThumbnailFetcher.Factory(driveApiClient, googleAuthManager, cacheRepository))
        }
        .memoryCache {
            MemoryCache.Builder(appContext)
                .maxSizePercent(0.22)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(appContext.cacheDir, "coil_image_cache"))
                .maxSizeBytes(120L * 1024L * 1024L)
                .build()
        }
        .crossfade(180)
        .build()
}
