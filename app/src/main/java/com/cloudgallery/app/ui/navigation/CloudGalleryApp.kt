package com.cloudgallery.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cloudgallery.app.di.AppContainer
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.VirtualAlbumType
import com.cloudgallery.app.ui.AppViewModelFactory
import com.cloudgallery.app.ui.screens.accounts.AccountsScreen
import com.cloudgallery.app.ui.screens.accounts.AccountsViewModel
import com.cloudgallery.app.ui.screens.accounts.CloudConsoleGuideScreen
import com.cloudgallery.app.ui.screens.albums.AlbumDetailScreen
import com.cloudgallery.app.ui.screens.albums.AlbumsScreen
import com.cloudgallery.app.ui.screens.albums.AlbumsViewModel
import com.cloudgallery.app.ui.screens.cleanup.FreeUpStorageScreen
import com.cloudgallery.app.ui.screens.cleanup.FreeUpStorageViewModel
import com.cloudgallery.app.ui.screens.duplicates.DuplicateFinderScreen
import com.cloudgallery.app.ui.screens.duplicates.DuplicateFinderViewModel
import com.cloudgallery.app.ui.screens.files.FilesScreen
import com.cloudgallery.app.ui.screens.files.FilesViewModel
import com.cloudgallery.app.ui.screens.photos.PhotosScreen
import com.cloudgallery.app.ui.screens.photos.PhotosViewModel
import com.cloudgallery.app.ui.screens.search.SearchScreen
import com.cloudgallery.app.ui.screens.search.SearchViewModel
import com.cloudgallery.app.ui.screens.settings.DiagnosticsScreen
import com.cloudgallery.app.ui.screens.settings.OfflineFilesScreen
import com.cloudgallery.app.ui.screens.settings.PrivacyPolicyScreen
import com.cloudgallery.app.ui.screens.settings.PrivateVaultScreen
import com.cloudgallery.app.ui.screens.settings.ProUpgradeScreen
import com.cloudgallery.app.ui.screens.settings.SettingsScreen
import com.cloudgallery.app.ui.screens.settings.SettingsViewModel
import com.cloudgallery.app.ui.screens.settings.StorageAnalyzerScreen
import com.cloudgallery.app.ui.screens.transfers.TransfersScreen
import com.cloudgallery.app.ui.screens.transfers.TransfersViewModel
import com.cloudgallery.app.ui.screens.trash.TrashScreen
import com.cloudgallery.app.ui.screens.trash.TrashViewModel
import com.cloudgallery.app.ui.screens.viewer.DocumentViewerScreen
import com.cloudgallery.app.ui.screens.viewer.PhotoViewerScreen
import com.cloudgallery.app.ui.screens.viewer.VideoPlayerScreen
import com.cloudgallery.app.ui.screens.viewer.ViewerViewModel

enum class BottomNavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    PHOTOS("photos", "Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    ALBUMS("albums", "Albums", Icons.Filled.PhotoAlbum, Icons.Outlined.PhotoAlbum),
    FILES("files", "Files", Icons.Filled.Folder, Icons.Outlined.Folder),
    ACCOUNTS("accounts", "Accounts", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

object Routes {
    const val PHOTO_VIEWER = "viewer/photo?accountId={accountId}&driveFileId={driveFileId}"
    const val VIDEO_PLAYER = "viewer/video?accountId={accountId}&driveFileId={driveFileId}"
    const val DOC_VIEWER = "viewer/document?accountId={accountId}&driveFileId={driveFileId}"
    const val VIRTUAL_ALBUM = "album/virtual/{type}"
    const val CUSTOM_ALBUM = "album/custom/{albumId}?name={name}"
    const val SEARCH = "search"
    const val FREE_UP = "freeup"
    const val DUPLICATES = "duplicates"
    const val TRANSFERS = "transfers"
    const val TRASH = "trash"
    const val OFFLINE = "offline"
    const val ANALYZER = "analyzer?accountId={accountId}"
    const val VAULT = "vault"
    const val GUIDE = "guide"
    const val PRIVACY = "privacy"
    const val DIAGNOSTICS = "diagnostics"
    const val PRO = "pro"

    fun photoViewer(item: FileItem) =
        "viewer/photo?accountId=${Uri.encode(item.accountId)}&driveFileId=${Uri.encode(item.driveFileId)}"

    fun videoPlayer(item: FileItem) =
        "viewer/video?accountId=${Uri.encode(item.accountId)}&driveFileId=${Uri.encode(item.driveFileId)}"

    fun docViewer(item: FileItem) =
        "viewer/document?accountId=${Uri.encode(item.accountId)}&driveFileId=${Uri.encode(item.driveFileId)}"

    fun virtualAlbum(type: VirtualAlbumType) = "album/virtual/${type.name}"
    fun customAlbum(albumId: String, name: String) = "album/custom/${Uri.encode(albumId)}?name=${Uri.encode(name)}"
    fun analyzer(accountId: String?) = if (accountId != null) "analyzer?accountId=${Uri.encode(accountId)}" else "analyzer"
}

@Composable
fun CloudGalleryApp(container: AppContainer) {
    val context = LocalContext.current
    val factory = AppViewModelFactory(context.applicationContext, container)
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val topLevelRoutes = BottomNavTab.entries.map { it.route }.toSet()
    val showBottomBar = currentRoute in topLevelRoutes

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openAnyFile(item: FileItem) {
        when (item.category) {
            FileCategory.IMAGE -> navController.navigate(Routes.photoViewer(item))
            FileCategory.VIDEO -> navController.navigate(Routes.videoPlayer(item))
            else -> navController.navigate(Routes.docViewer(item))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                Box {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        BottomNavTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.surfaceContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomNavTab.PHOTOS.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomNavTab.PHOTOS.route) {
                val vm: PhotosViewModel = viewModel(factory = factory)
                PhotosScreen(
                    viewModel = vm,
                    onOpenPhoto = { navController.navigate(Routes.photoViewer(it)) },
                    onOpenVideo = { navController.navigate(Routes.videoPlayer(it)) },
                    onOpenSearch = { navController.navigate(Routes.SEARCH) },
                    onOpenAccounts = { navigateTopLevel(BottomNavTab.ACCOUNTS.route) },
                    onOpenFreeUpStorage = { navController.navigate(Routes.FREE_UP) },
                    onOpenDuplicates = { navController.navigate(Routes.DUPLICATES) },
                    onOpenTransfers = { navController.navigate(Routes.TRANSFERS) },
                    onOpenSetupGuide = { navController.navigate(Routes.GUIDE) }
                )
            }

            composable(BottomNavTab.ALBUMS.route) {
                val vm: AlbumsViewModel = viewModel(factory = factory)
                AlbumsScreen(
                    viewModel = vm,
                    onOpenVirtualAlbum = { navController.navigate(Routes.virtualAlbum(it)) },
                    onOpenCustomAlbum = { id, name -> navController.navigate(Routes.customAlbum(id, name)) }
                )
            }

            composable(BottomNavTab.FILES.route) {
                val vm: FilesViewModel = viewModel(factory = factory)
                FilesScreen(
                    viewModel = vm,
                    onOpenPhoto = { navController.navigate(Routes.photoViewer(it)) },
                    onOpenVideo = { navController.navigate(Routes.videoPlayer(it)) },
                    onOpenDocument = { navController.navigate(Routes.docViewer(it)) },
                    onOpenTrash = { navController.navigate(Routes.TRASH) },
                    onOpenAccounts = { navigateTopLevel(BottomNavTab.ACCOUNTS.route) }
                )
            }

            composable(BottomNavTab.ACCOUNTS.route) {
                val vm: AccountsViewModel = viewModel(factory = factory)
                AccountsScreen(
                    viewModel = vm,
                    onOpenSetupGuide = { navController.navigate(Routes.GUIDE) },
                    onOpenStorageAnalyzer = { accId -> navController.navigate(Routes.analyzer(accId)) },
                    onOpenTransfers = { navController.navigate(Routes.TRANSFERS) }
                )
            }

            composable(BottomNavTab.SETTINGS.route) {
                val vm: SettingsViewModel = viewModel(factory = factory)
                SettingsScreen(
                    viewModel = vm,
                    onOpenAccounts = { navigateTopLevel(BottomNavTab.ACCOUNTS.route) },
                    onOpenOfflineFiles = { navController.navigate(Routes.OFFLINE) },
                    onOpenStorageAnalyzer = { accId -> navController.navigate(Routes.analyzer(accId)) },
                    onOpenFreeUpStorage = { navController.navigate(Routes.FREE_UP) },
                    onOpenVault = { navController.navigate(Routes.VAULT) },
                    onOpenPrivacyPolicy = { navController.navigate(Routes.PRIVACY) },
                    onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
                    onOpenPro = { navController.navigate(Routes.PRO) },
                    onOpenSetupGuide = { navController.navigate(Routes.GUIDE) }
                )
            }

            composable(
                route = Routes.VIRTUAL_ALBUM,
                arguments = listOf(navArgument("type") { type = NavType.StringType })
            ) { entry ->
                val typeName = entry.arguments?.getString("type").orEmpty()
                val type = runCatching { VirtualAlbumType.valueOf(typeName) }.getOrDefault(VirtualAlbumType.ALL_PHOTOS)
                val vm: AlbumsViewModel = viewModel(factory = factory)
                AlbumDetailScreen(
                    title = type.title,
                    viewModel = vm,
                    virtualAlbumType = type,
                    customAlbumId = null,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { openAnyFile(it) }
                )
            }

            composable(
                route = Routes.CUSTOM_ALBUM,
                arguments = listOf(
                    navArgument("albumId") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType; defaultValue = "Album" }
                )
            ) { entry ->
                val albumId = entry.arguments?.getString("albumId").orEmpty()
                val name = entry.arguments?.getString("name") ?: "Album"
                val vm: AlbumsViewModel = viewModel(factory = factory)
                AlbumDetailScreen(
                    title = name,
                    viewModel = vm,
                    virtualAlbumType = null,
                    customAlbumId = albumId,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { openAnyFile(it) }
                )
            }

            composable(
                route = Routes.PHOTO_VIEWER,
                arguments = listOf(
                    navArgument("accountId") { type = NavType.StringType },
                    navArgument("driveFileId") { type = NavType.StringType }
                )
            ) { entry ->
                val accId = entry.arguments?.getString("accountId").orEmpty()
                val fileId = entry.arguments?.getString("driveFileId").orEmpty()
                val vm: ViewerViewModel = viewModel(factory = factory)
                PhotoViewerScreen(
                    accountId = accId,
                    driveFileId = fileId,
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.VIDEO_PLAYER,
                arguments = listOf(
                    navArgument("accountId") { type = NavType.StringType },
                    navArgument("driveFileId") { type = NavType.StringType }
                )
            ) { entry ->
                val accId = entry.arguments?.getString("accountId").orEmpty()
                val fileId = entry.arguments?.getString("driveFileId").orEmpty()
                val vm: ViewerViewModel = viewModel(factory = factory)
                VideoPlayerScreen(
                    accountId = accId,
                    driveFileId = fileId,
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Routes.DOC_VIEWER,
                arguments = listOf(
                    navArgument("accountId") { type = NavType.StringType },
                    navArgument("driveFileId") { type = NavType.StringType }
                )
            ) { entry ->
                val accId = entry.arguments?.getString("accountId").orEmpty()
                val fileId = entry.arguments?.getString("driveFileId").orEmpty()
                val vm: ViewerViewModel = viewModel(factory = factory)
                DocumentViewerScreen(
                    accountId = accId,
                    driveFileId = fileId,
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.SEARCH) {
                val vm: SearchViewModel = viewModel(factory = factory)
                SearchScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { openAnyFile(it) }
                )
            }

            composable(Routes.FREE_UP) {
                val vm: FreeUpStorageViewModel = viewModel(factory = factory)
                FreeUpStorageScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenAccounts = { navigateTopLevel(BottomNavTab.ACCOUNTS.route) }
                )
            }

            composable(Routes.DUPLICATES) {
                val vm: DuplicateFinderViewModel = viewModel(factory = factory)
                DuplicateFinderScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.TRANSFERS) {
                val vm: TransfersViewModel = viewModel(factory = factory)
                TransfersScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.TRASH) {
                val vm: TrashViewModel = viewModel(factory = factory)
                TrashScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.OFFLINE) {
                OfflineFilesScreen(
                    fileRepository = container.fileRepository,
                    cacheRepository = container.cacheRepository,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { openAnyFile(it) }
                )
            }

            composable(
                route = Routes.ANALYZER,
                arguments = listOf(navArgument("accountId") { type = NavType.StringType; nullable = true; defaultValue = null })
            ) { entry ->
                StorageAnalyzerScreen(
                    initialAccountId = entry.arguments?.getString("accountId"),
                    accountRepository = container.accountRepository,
                    fileRepository = container.fileRepository,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { openAnyFile(it) }
                )
            }

            composable(Routes.VAULT) {
                PrivateVaultScreen(
                    vaultRepository = container.vaultRepository,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.GUIDE) {
                CloudConsoleGuideScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.PRIVACY) {
                PrivacyPolicyScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.DIAGNOSTICS) {
                DiagnosticsScreen(
                    logger = container.logger,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.PRO) {
                ProUpgradeScreen(
                    prefsRepo = container.prefsRepository,
                    billingRepository = container.billingRepository,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
