package com.cloudgallery.app.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.cloudgallery.app.di.AppContainer
import com.cloudgallery.app.ui.screens.accounts.AccountsViewModel
import com.cloudgallery.app.ui.screens.albums.AlbumsViewModel
import com.cloudgallery.app.ui.screens.cleanup.FreeUpStorageViewModel
import com.cloudgallery.app.ui.screens.duplicates.DuplicateFinderViewModel
import com.cloudgallery.app.ui.screens.files.FilesViewModel
import com.cloudgallery.app.ui.screens.photos.PhotosViewModel
import com.cloudgallery.app.ui.screens.search.SearchViewModel
import com.cloudgallery.app.ui.screens.settings.SettingsViewModel
import com.cloudgallery.app.ui.screens.transfers.TransfersViewModel
import com.cloudgallery.app.ui.screens.trash.TrashViewModel
import com.cloudgallery.app.ui.screens.viewer.ViewerViewModel

class AppViewModelFactory(
    private val appContext: Context,
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when (modelClass) {
            PhotosViewModel::class.java -> PhotosViewModel(
                accountRepository = container.accountRepository,
                fileRepository = container.fileRepository,
                syncRepository = container.driveSyncRepository,
                transferRepository = container.transferRepository,
                cacheRepository = container.cacheRepository,
                prefsRepo = container.prefsRepository,
                authManager = container.googleAuthManager
            ) as T

            AlbumsViewModel::class.java -> AlbumsViewModel(
                accountRepository = container.accountRepository,
                fileRepository = container.fileRepository,
                prefsRepo = container.prefsRepository
            ) as T

            FilesViewModel::class.java -> FilesViewModel(
                application = appContext.applicationContext as Application,
                accountRepository = container.accountRepository,
                fileRepository = container.fileRepository,
                syncRepository = container.driveSyncRepository,
                transferRepository = container.transferRepository,
                cacheRepository = container.cacheRepository,
                prefsRepo = container.prefsRepository
            ) as T

            AccountsViewModel::class.java -> AccountsViewModel(
                accountRepository = container.accountRepository,
                syncRepository = container.driveSyncRepository,
                authManager = container.googleAuthManager,
                prefsRepo = container.prefsRepository
            ) as T

            SettingsViewModel::class.java -> SettingsViewModel(
                prefsRepo = container.prefsRepository,
                accountRepository = container.accountRepository,
                cacheRepository = container.cacheRepository,
                transferRepository = container.transferRepository
            ) as T

            ViewerViewModel::class.java -> ViewerViewModel(
                fileRepository = container.fileRepository,
                transferRepository = container.transferRepository,
                cacheRepository = container.cacheRepository,
                prefsRepo = container.prefsRepository,
                driveApiClient = container.driveApiClient,
                tokenProvider = container.googleAuthManager
            ) as T

            SearchViewModel::class.java -> SearchViewModel(
                accountRepository = container.accountRepository,
                fileRepository = container.fileRepository,
                prefsRepo = container.prefsRepository
            ) as T

            FreeUpStorageViewModel::class.java -> FreeUpStorageViewModel(
                accountRepository = container.accountRepository,
                cleanupRepository = container.storageCleanupRepository,
                prefsRepo = container.prefsRepository
            ) as T

            DuplicateFinderViewModel::class.java -> DuplicateFinderViewModel(
                accountRepository = container.accountRepository,
                fileRepository = container.fileRepository,
                prefsRepo = container.prefsRepository
            ) as T

            TransfersViewModel::class.java -> TransfersViewModel(
                transferRepository = container.transferRepository
            ) as T

            TrashViewModel::class.java -> TrashViewModel(
                accountRepository = container.accountRepository,
                fileRepository = container.fileRepository,
                prefsRepo = container.prefsRepository
            ) as T

            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
