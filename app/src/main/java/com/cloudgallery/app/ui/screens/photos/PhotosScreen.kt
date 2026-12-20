package com.cloudgallery.app.ui.screens.photos

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cloudgallery.app.domain.model.AuthState
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.PhotosFilterTab
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.ui.components.AccountFilterSelector
import com.cloudgallery.app.ui.components.AccountIssueBanner
import com.cloudgallery.app.ui.components.AlbumPickerDialog
import com.cloudgallery.app.ui.components.ConfirmDialog
import com.cloudgallery.app.ui.components.DuplicateUploadWarningDialog
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.FileActionBottomSheet
import com.cloudgallery.app.ui.components.FileDetailsBottomSheet
import com.cloudgallery.app.ui.components.FolderPickerDialog
import com.cloudgallery.app.ui.components.MediaGridTile
import com.cloudgallery.app.ui.components.TextInputDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    viewModel: PhotosViewModel,
    onOpenPhoto: (FileItem) -> Unit,
    onOpenVideo: (FileItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenFreeUpStorage: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenTransfers: () -> Unit,
    onOpenSetupGuide: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<FileItem?>(null) }
    var detailsTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var moveTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var copyTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var albumTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var showNewAlbumForItems by remember { mutableStateOf<List<FileItem>?>(null) }
    var pendingRecoveryAccountId by remember { mutableStateOf<String?>(null) }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val accId = pendingRecoveryAccountId
        pendingRecoveryAccountId = null
        if (accId != null) {
            viewModel.onRecoveryConsent(accId, res.resultCode == Activity.RESULT_OK)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        viewModel.prepareMediaUploads(uris)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is PhotosEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
                is PhotosEvent.ShareFile -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = ev.mimeType
                        putExtra(Intent.EXTRA_STREAM, ev.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share via"))
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (state.selectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                        }
                    },
                    title = {
                        Text(
                            "${state.selectedKeys.size} selected",
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAll() }) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = { viewModel.downloadItems(viewModel.getSelectedItems()) }) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download selected")
                        }
                        IconButton(onClick = { viewModel.toggleFavourite(viewModel.getSelectedItems()) }) {
                            Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Favourite selected")
                        }
                        IconButton(onClick = { albumTargets = viewModel.getSelectedItems() }) {
                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Add to album")
                        }
                        IconButton(onClick = { deleteTargets = viewModel.getSelectedItems() }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete selected")
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Text(
                            "Photos",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    actions = {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search")
                        }
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            }
                        ) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = "Upload photos or videos")
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Free up device storage") },
                                    leadingIcon = { Icon(Icons.Outlined.CleaningServices, contentDescription = null) },
                                    onClick = { showOverflowMenu = false; onOpenFreeUpStorage() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Duplicate finder") },
                                    leadingIcon = { Icon(Icons.Outlined.FilterList, contentDescription = null) },
                                    onClick = { showOverflowMenu = false; onOpenDuplicates() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Uploads & downloads") },
                                    leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                    onClick = { showOverflowMenu = false; onOpenTransfers() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Refresh library") },
                                    onClick = { showOverflowMenu = false; viewModel.refresh() }
                                )
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.accounts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AccountFilterSelector(
                        accounts = state.accounts,
                        unifiedGalleryEnabled = state.prefs.unifiedGalleryEnabled,
                        selectedAccountId = state.effectiveAccountId,
                        onSelectAccount = { viewModel.selectAccountFilter(it) },
                        onAddAccountClick = onOpenAccounts,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box {
                        Surface(
                            onClick = { showSortMenu = true },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(state.sortOrder.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    onClick = {
                                        showSortMenu = false
                                        viewModel.setSortOrder(order)
                                    }
                                )
                            }
                        }
                    }
                }

                // Minimal Filter Bar: All Photos | Videos | Favourites
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PhotosFilterTab.entries.forEach { tab ->
                        val selected = state.filterTab == tab
                        Surface(
                            onClick = { viewModel.setFilterTab(tab) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                val issueAccounts = state.accounts.filter { it.authState != AuthState.CONNECTED }
                AccountIssueBanner(
                    accountsWithIssues = issueAccounts,
                    onReconnect = { acc ->
                        val intent = state.recoveryIntents[acc.accountId]
                        if (intent != null) {
                            pendingRecoveryAccountId = acc.accountId
                            consentLauncher.launch(intent)
                        } else {
                            onOpenAccounts()
                        }
                    }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    state.accounts.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            EmptyStateView(
                                icon = Icons.Outlined.PhotoLibrary,
                                title = "Connect Google Drive",
                                description = "Sign in with one or more Google accounts to browse your photos, videos, documents, and folders in a fast gallery.",
                                actionLabel = "Connect Account",
                                onAction = onOpenAccounts
                            )
                            Text(
                                text = "Google Cloud Console & SHA-1 setup guide",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .clickable { onOpenSetupGuide() }
                                    .padding(8.dp)
                            )
                        }
                    }

                    state.sections.isEmpty() -> {
                        EmptyStateView(
                            icon = Icons.Outlined.PhotoLibrary,
                            title = if (state.isRefreshing) "Syncing Google Drive…" else "No media items yet",
                            description = "Pull down to sync your connected Google Drive account or upload photos and videos.",
                            actionLabel = "Sync Now",
                            onAction = { viewModel.refresh() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    else -> {
                        val cols = state.prefs.gridColumns.coerceIn(2, 5)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            state.sections.forEach { section ->
                                item(
                                    key = "header_${section.title}",
                                    span = { GridItemSpan(cols) }
                                ) {
                                    Text(
                                        text = section.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                    )
                                }
                                items(
                                    items = section.items,
                                    key = { "${it.accountId}_${it.driveFileId}" }
                                ) { item ->
                                    val isSelected = item.identity in state.selectedKeys
                                    MediaGridTile(
                                        item = item,
                                        maxThumbWidthPx = state.prefs.thumbnailQuality.maxWidthPx,
                                        selected = isSelected,
                                        selectionMode = state.selectionMode,
                                        onClick = {
                                            if (state.selectionMode) {
                                                viewModel.toggleSelection(item)
                                            } else if (item.isVideo) {
                                                onOpenVideo(item)
                                            } else {
                                                onOpenPhoto(item)
                                            }
                                        },
                                        onLongClick = {
                                            if (state.selectionMode) {
                                                viewModel.toggleSelection(item)
                                            } else {
                                                actionTarget = item
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        FileActionBottomSheet(
            item = target,
            onDismiss = { actionTarget = null },
            onDownload = { viewModel.downloadItems(listOf(target)) },
            onToggleOffline = { viewModel.toggleOffline(target) },
            onShare = { viewModel.shareItem(target) },
            onToggleFavourite = { viewModel.toggleFavourite(listOf(target)) },
            onRename = { renameTarget = target },
            onCopy = { copyTargets = listOf(target) },
            onCut = { viewModel.toggleSelection(target) },
            onMove = { moveTargets = listOf(target) },
            onAddToAlbum = { albumTargets = listOf(target) },
            onDetails = { detailsTarget = target },
            onDelete = { deleteTargets = listOf(target) }
        )
    }

    detailsTarget?.let { item ->
        FileDetailsBottomSheet(item = item, onDismiss = { detailsTarget = null })
    }

    renameTarget?.let { item ->
        TextInputDialog(
            title = "Rename file",
            initialValue = item.name,
            label = "File name",
            confirmText = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                viewModel.renameItem(item, newName)
            }
        )
    }

    moveTargets?.let { items ->
        FolderPickerDialog(
            title = "Move ${items.size} item(s) to",
            folders = state.accountFolders,
            onDismiss = { moveTargets = null },
            onSelectFolder = { folderId ->
                moveTargets = null
                viewModel.moveItems(items, folderId)
            }
        )
    }

    copyTargets?.let { items ->
        FolderPickerDialog(
            title = "Copy ${items.size} item(s) to",
            folders = state.accountFolders,
            onDismiss = { copyTargets = null },
            onSelectFolder = { folderId ->
                copyTargets = null
                viewModel.copyItems(items, folderId)
            }
        )
    }

    deleteTargets?.let { items ->
        ConfirmDialog(
            title = "Move to Trash?",
            message = "Move ${items.size} item(s) to Google Drive Trash? You can restore them later from Trash.",
            confirmLabel = "Move to Trash",
            isDestructive = true,
            onDismiss = { deleteTargets = null },
            onConfirm = {
                deleteTargets = null
                viewModel.trashItems(items)
            }
        )
    }

    albumTargets?.let { items ->
        AlbumPickerDialog(
            albums = state.customAlbums,
            onDismiss = { albumTargets = null },
            onSelectAlbum = { albumId ->
                albumTargets = null
                viewModel.addToAlbum(albumId, items)
            },
            onCreateNewAlbum = {
                albumTargets = null
                showNewAlbumForItems = items
            }
        )
    }

    showNewAlbumForItems?.let { items ->
        TextInputDialog(
            title = "Create custom album",
            initialValue = "",
            label = "Album name",
            confirmText = "Create",
            onDismiss = { showNewAlbumForItems = null },
            onConfirm = { name ->
                showNewAlbumForItems = null
                viewModel.createAlbumAndAdd(name, items)
            }
        )
    }

    state.pendingUploadCandidates?.let { candidates ->
        val withDupes = candidates.filter { it.duplicateMatches.isNotEmpty() }
        DuplicateUploadWarningDialog(
            candidatesWithDupes = withDupes,
            onDismiss = { viewModel.dismissPendingUploads() },
            onSkipDuplicatesAndUploadRest = { viewModel.resolvePendingUploads(skipDuplicates = true) },
            onUploadAllAnyway = { viewModel.resolvePendingUploads(skipDuplicates = false) }
        )
    }
}
