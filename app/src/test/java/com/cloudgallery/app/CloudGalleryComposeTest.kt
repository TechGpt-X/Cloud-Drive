package com.cloudgallery.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cloudgallery.app.data.local.db.CloudGalleryDatabase
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.remote.DriveApiClient
import com.cloudgallery.app.data.remote.GoogleAuthManager
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.DriveSyncRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.security.DiagnosticLogger
import com.cloudgallery.app.ui.screens.accounts.CloudConsoleGuideScreen
import com.cloudgallery.app.ui.screens.photos.PhotosScreen
import com.cloudgallery.app.ui.screens.photos.PhotosViewModel
import com.cloudgallery.app.ui.screens.settings.SettingsScreen
import com.cloudgallery.app.ui.screens.settings.SettingsViewModel
import com.cloudgallery.app.ui.theme.CloudGalleryTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class CloudGalleryComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: CloudGalleryDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var accountRepo: AccountRepository
    private lateinit var fileRepo: FileRepository
    private lateinit var syncRepo: DriveSyncRepository
    private lateinit var transferRepo: TransferRepository
    private lateinit var cacheRepo: CacheRepository
    private lateinit var authManager: GoogleAuthManager

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, CloudGalleryDatabase::class.java).allowMainThreadQueries().build()
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds = PreferenceDataStoreFactory.create(scope = prefsScope) {
            File(tempFolder.newFolder(), "ui_test_prefs.preferences_pb")
        }
        val logger = DiagnosticLogger(ctx)
        prefsRepo = UserPreferencesRepository(ds)
        authManager = GoogleAuthManager(ctx, db.accountDao(), logger)
        val api = DriveApiClient(authManager, logger)
        cacheRepo = CacheRepository(ctx, db.driveFileDao(), api)
        accountRepo = AccountRepository(db.accountDao(), db.transferDao(), prefsRepo, authManager, cacheRepo)
        fileRepo = FileRepository(ctx, db.driveFileDao(), db.customAlbumDao(), api, cacheRepo)
        syncRepo = DriveSyncRepository(db.accountDao(), db.driveFileDao(), api, logger)
        transferRepo = TransferRepository(ctx, db.transferDao(), db.driveFileDao(), prefsRepo)
    }

    @After
    fun teardown() {
        db.close()
        prefsScope.cancel()
    }

    @Test
    fun photosScreen_shows_connect_prompt_and_guide_when_empty() {
        val vm = PhotosViewModel(accountRepo, fileRepo, syncRepo, transferRepo, cacheRepo, prefsRepo, authManager)
        composeRule.setContent {
            CloudGalleryTheme {
                PhotosScreen(
                    viewModel = vm,
                    onOpenPhoto = {},
                    onOpenVideo = {},
                    onOpenSearch = {},
                    onOpenAccounts = {},
                    onOpenFreeUpStorage = {},
                    onOpenDuplicates = {},
                    onOpenTransfers = {},
                    onOpenSetupGuide = {}
                )
            }
        }
        composeRule.onNodeWithText("Photos").assertIsDisplayed()
        composeRule.onNodeWithText("Connect Google Drive").assertIsDisplayed()
        composeRule.onNodeWithText("Google Cloud Console & SHA-1 setup guide").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_displays_unified_gallery_toggle() {
        val vm = SettingsViewModel(prefsRepo, accountRepo, cacheRepo, transferRepo)
        composeRule.setContent {
            CloudGalleryTheme {
                SettingsScreen(
                    viewModel = vm,
                    onOpenAccounts = {},
                    onOpenOfflineFiles = {},
                    onOpenStorageAnalyzer = {},
                    onOpenFreeUpStorage = {},
                    onOpenVault = {},
                    onOpenPrivacyPolicy = {},
                    onOpenDiagnostics = {},
                    onOpenPro = {}
                )
            }
        }
        composeRule.onNodeWithText("Show all accounts together").assertIsDisplayed()
        composeRule.onNodeWithText("Combine photos and videos from all connected Google accounts into one gallery.").assertIsDisplayed()
    }

    @Test
    fun cloudConsoleGuideScreen_displays_identity_clickable_links_and_sha1_instructions() {
        composeRule.setContent {
            CloudGalleryTheme {
                CloudConsoleGuideScreen(onBack = {})
            }
        }
        composeRule.onNodeWithText("Installed APK Signing Identity").assertIsDisplayed()
        composeRule.onNodeWithText("Google Cloud Console Pages (Tap to Open)").assertIsDisplayed()
        composeRule.onNodeWithText("Open Project Creation").assertIsDisplayed()
    }
}
