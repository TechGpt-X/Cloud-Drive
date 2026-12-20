package com.cloudgallery.app.ui.screens.files

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreVert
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.ui.components.AccountFilterSelector
import com.cloudgallery.app.ui.components.AlbumPickerDialog
import com.cloudgallery.app.ui.components.ConfirmDialog
import com.cloudgallery.app.ui.components.DuplicateUploadWarningDialog
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.FileActionBottomSheet
import com.cloudgallery.app.ui.components.FileCategoryIcon
import com.cloudgallery.app.ui.components.FileDetailsBottomSheet
import com.cloudgallery.app.ui.components.FolderPickerDialog
import com.cloudgallery.app.ui.components.MediaGridTile
import com.cloudgallery.app.ui.components.TextInputDialog
import com.cloudgallery.app.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: FilesViewModel,
    onOpenPhoto: (FileItem) -> Unit,
    onOpenVideo: (FileItem) -> Unit,
    onOpenDocument: (FileItem) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenAccounts: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showUploadMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<FileItem?>(null) }
    var detailsTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var moveTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var copyTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var albumTargets by remember { mutableStateOf<List<FileItem>?>(null) }

    BackHandler(enabled = state.breadcrumbs.size > 1) {
        viewModel.navigateUp()
    }

    val openFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.prepareUploads(uris)
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) viewModel.uploadFolderTree(treeUri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is FilesEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
                is FilesEvent.ShareFile -> {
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
                    title = { Text("${state.selectedKeys.size} selected", style = MaterialTheme.typography.titleMedium) },
                    actions = {
                        IconButton(onClick = { viewModel.selectAll() }) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = { viewModel.copyToClipboard(viewModel.getSelectedItems()) }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy")
                        }
                        IconButton(onClick = { viewModel.cutItems(viewModel.getSelectedItems()) }) {
                            Icon(Icons.Outlined.ContentCut, contentDescription = "Cut")
                        }
                        IconButton(onClick = { viewModel.downloadItems(viewModel.getSelectedItems()) }) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download")
                        }
                        IconButton(onClick = { deleteTargets = viewModel.getSelectedItems() }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete")
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        if (state.breadcrumbs.size > 1) {
                            IconButton(onClick = { viewModel.navigateUp() }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Up folder")
                            }
                        }
                    },
                    title = {
                        Text(
                            "Files",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    actions = {
                        IconButton(onClick = { showCreateFolder = true }, enabled = state.activeAccountId != null) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New folder")
                        }
                        Box {
                            IconButton(onClick = { showUploadMenu = true }, enabled = state.activeAccountId != null) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = "Upload")
                            }
                            DropdownMenu(expanded = showUploadMenu, onDismissRequest = { showUploadMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Upload files (Docs, PDFs, APKs, ZIPs)") },
                                    onClick = {
                                        showUploadMenu = false
                                        openFilesLauncher.launch(arrayOf("*/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Upload entire folder") },
                                    onClick = {
                                        showUploadMenu = false
                                        openFolderLauncher.launch(null)
                                    }
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.toggleViewMode() }) {
                            Icon(
                                if (state.isGridMode) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                                contentDescription = "Switch view"
                            )
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Trash / Recently Deleted") },
                                    onClick = { showOverflowMenu = false; onOpenTrash() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sort") },
                                    onClick = { showOverflowMenu = false; showSortMenu = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Refresh folder") },
                                    onClick = { showOverflowMenu = false; viewModel.refresh() }
                                )
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.label) },
                                        onClick = { showSortMenu = false; viewModel.setSortOrder(order) }
                                    )
                                }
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
                        unifiedGalleryEnabled = false,
                        selectedAccountId = state.activeAccountId,
                        onSelectAccount = { viewModel.selectAccount(it) },
                        onAddAccountClick = onOpenAccounts,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onOpenTrash) {
                        Text("Trash", style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Breadcrumbs
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(state.breadcrumbs) { idx, crumb ->
                        if (idx > 0) {
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = crumb.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (idx == state.breadcrumbs.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (idx == state.breadcrumbs.lastIndex) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { viewModel.navigateToCrumb(idx) }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            state.clipboard?.let { clip ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${if (clip.isCut) "Move" else "Copy"} ${clip.items.size} item(s)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.pasteClipboardHere() }) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Paste")
                        }
                        IconButton(onClick = { viewModel.dismissClipboard() }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.refresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    state.accounts.isEmpty() -> {
                        EmptyStateView(
                            icon = Icons.Outlined.FolderOpen,
                            title = "No Google account connected",
                            description = "Connect a Google account to browse folders, PDFs, APKs, documents, and archives.",
                            actionLabel = "Connect Account",
                            onAction = onOpenAccounts,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    state.items.isEmpty() -> {
                        EmptyStateView(
                            icon = Icons.Outlined.FolderOpen,
                            title = "Empty folder",
                            description = "Upload files or pull down to sync this folder from Google Drive.",
                            actionLabel = "Sync Folder",
                            onAction = { viewModel.refresh() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    state.isGridMode -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.items, key = { "${it.accountId}_${it.driveFileId}" }) { item ->
                                Column(
                                    modifier = Modifier.clickable {
                                        if (state.selectionMode) viewModel.toggleSelection(item)
                                        else openFileItem(item, viewModel, onOpenPhoto, onOpenVideo, onOpenDocument)
                                    }
                                ) {
                                    MediaGridTile(
                                        item = item,
                                        maxThumbWidthPx = state.prefs.thumbnailQuality.maxWidthPx,
                                        selected = item.identity in state.selectedKeys,
                                        selectionMode = state.selectionMode,
                                        onClick = {
                                            if (state.selectionMode) viewModel.toggleSelection(item)
                                            else openFileItem(item, viewModel, onOpenPhoto, onOpenVideo, onOpenDocument)
                                        },
                                        onLongClick = { viewModel.toggleSelection(item) }
                                    )
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(state.items, key = { "${it.accountId}_${it.driveFileId}" }) { item ->
                                val isSelected = item.identity in state.selectedKeys
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (state.selectionMode) viewModel.toggleSelection(item)
                                            else openFileItem(item, viewModel, onOpenPhoto, onOpenVideo, onOpenDocument)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (state.selectionMode) {
                                        IconButton(onClick = { viewModel.toggleSelection(item) }, modifier = Modifier.size(28.dp)) {
                                            Icon(
                                                if (isSelected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                                contentDescription = null
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    FileCategoryIcon(category = item.category, isPdf = item.isPdf)
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = if (item.isFolder) {
                                            "Folder • ${FormatUtils.formatDateTime(item.modifiedTimeMs)}"
                                        } else {
                                            "${FormatUtils.formatBytes(item.sizeBytes)} • ${FormatUtils.formatDateTime(item.modifiedTimeMs)}"
                                        }
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { actionTarget = item }) {
                                        Icon(Icons.Outlined.MoreVert, contentDescription = "File actions")
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolder) {
        TextInputDialog(
            title = "Create Drive folder",
            initialValue = "",
            label = "Folder name",
            confirmText = "Create",
            onDismiss = { showCreateFolder = false },
            onConfirm = { name ->
                showCreateFolder = false
                viewModel.createFolder(name)
            }
        )
    }

    actionTarget?.let { target ->
        FileActionBottomSheet(
            item = target,
            onDismiss = { actionTarget = null },
            onDownload = { viewModel.downloadItems(listOf(target)) },
            onToggleOffline = { viewModel.toggleOffline(target) },
            onShare = { viewModel.shareItem(target) },
            onToggleFavourite = { viewModel.toggleFavourite(target) },
            onRename = { renameTarget = target },
            onCopy = { copyTargets = listOf(target) },
            onCut = { viewModel.cutItems(listOf(target)) },
            onMove = { moveTargets = listOf(target) },
            onAddToAlbum = { albumTargets = listOf(target) },
            onDetails = { detailsTarget = target },
            onDelete = { deleteTargets = listOf(target) }
        )
    }

    detailsTarget?.let { FileDetailsBottomSheet(item = it, onDismiss = { detailsTarget = null }) }

    renameTarget?.let { item ->
        TextInputDialog(
            title = "Rename",
            initialValue = item.name,
            label = "Name",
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
            title = "Move to folder",
            folders = state.allFolders,
            onDismiss = { moveTargets = null },
            onSelectFolder = { folderId ->
                moveTargets = null
                viewModel.moveItems(items, folderId)
            }
        )
    }

    copyTargets?.let { items ->
        FolderPickerDialog(
            title = "Copy to folder",
            folders = state.allFolders,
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
            message = "Move ${items.size} item(s) to Google Drive Trash?",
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
            onCreateNewAlbum = { albumTargets = null }
        )
    }

    state.pendingUploadCandidates?.let { candidates ->
        DuplicateUploadWarningDialog(
            candidatesWithDupes = candidates.filter { it.duplicateMatches.isNotEmpty() },
            onDismiss = { viewModel.dismissPendingUploads() },
            onSkipDuplicatesAndUploadRest = { viewModel.resolvePendingUploads(skipDuplicates = true) },
            onUploadAllAnyway = { viewModel.resolvePendingUploads(skipDuplicates = false) }
        )
    }
}

private fun openFileItem(
    item: FileItem,
    viewModel: FilesViewModel,
    onOpenPhoto: (FileItem) -> Unit,
    onOpenVideo: (FileItem) -> Unit,
    onOpenDocument: (FileItem) -> Unit
) {
    when (item.category) {
        FileCategory.FOLDER -> viewModel.openFolder(item)
        FileCategory.IMAGE -> onOpenPhoto(item)
        FileCategory.VIDEO -> onOpenVideo(item)
        else -> onOpenDocument(item)
    }
}
