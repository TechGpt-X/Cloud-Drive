package com.cloudgallery.app.ui.screens.viewer

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.cloudgallery.app.data.repository.DriveImageRequest
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.ui.components.ConfirmDialog
import com.cloudgallery.app.ui.components.FileDetailsBottomSheet
import com.cloudgallery.app.ui.components.FolderPickerDialog
import kotlinx.coroutines.launch

@Composable
fun PhotoViewerScreen(
    accountId: String,
    driveFileId: String,
    viewModel: ViewerViewModel,
    onBack: () -> Unit
) {
    val items by viewModel.photoItems.collectAsState()
    val folders by viewModel.accountFolders.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var chromeVisible by remember { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showMovePicker by remember { mutableStateOf(false) }
    var showCopyPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isCurrentZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(accountId, driveFileId) {
        viewModel.loadPhotoContext(accountId, driveFileId)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is ViewerEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
                is ViewerEvent.ShareFile -> {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = ev.mimeType
                        putExtra(Intent.EXTRA_STREAM, ev.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share photo"))
                }
                is ViewerEvent.OpenExternal -> {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(ev.uri, ev.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(Intent.createChooser(intent, "Open original")) }
                }
                ViewerEvent.CloseViewer -> onBack()
            }
        }
    }

    val initialIdx = remember(items, accountId, driveFileId) {
        items.indexOfFirst { it.accountId == accountId && it.driveFileId == driveFileId }.coerceAtLeast(0)
    }

    Scaffold(
        containerColor = Color.Black,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.Black)
        ) {
            if (items.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color.White)
            } else {
                val pagerState = rememberPagerState(initialPage = initialIdx, pageCount = { items.size })
                val currentItem: FileItem = items[pagerState.currentPage]

                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isCurrentZoomed,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val pageItem = items[page]
                    ZoomableDrivePhoto(
                        item = pageItem,
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onZoomChanged = { zoomed ->
                            if (page == pagerState.currentPage) isCurrentZoomed = zoomed
                        }
                    )
                }

                if (chromeVisible) {
                    // Top Chrome
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .statusBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentItem.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentItem.accountEmail,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { showInfo = true }) {
                            Icon(Icons.Outlined.Info, contentDescription = "File details", tint = Color.White)
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More", tint = Color.White)
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Open original") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
                                    onClick = { showMenu = false; viewModel.openExternal(currentItem) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to folder") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                                    onClick = { showMenu = false; showMovePicker = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy to folder") },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                                    onClick = { showMenu = false; showCopyPicker = true }
                                )
                            }
                        }
                    }

                    // Bottom Action Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .navigationBarsPadding()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { viewModel.download(currentItem) }) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download", tint = Color.White)
                        }
                        IconButton(onClick = { viewModel.share(currentItem) }) {
                            Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Color.White)
                        }
                        IconButton(onClick = { viewModel.toggleFavourite(currentItem) }) {
                            Icon(
                                if (currentItem.isFavourite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Favourite",
                                tint = if (currentItem.isFavourite) Color(0xFFEF4444) else Color.White
                            )
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = Color.White)
                        }
                    }
                }

                if (showInfo) {
                    FileDetailsBottomSheet(item = currentItem, onDismiss = { showInfo = false })
                }

                if (showMovePicker) {
                    FolderPickerDialog(
                        title = "Move ${currentItem.name} to",
                        folders = folders,
                        onDismiss = { showMovePicker = false },
                        onSelectFolder = { folderId ->
                            showMovePicker = false
                            viewModel.moveItem(currentItem, folderId)
                        }
                    )
                }

                if (showCopyPicker) {
                    FolderPickerDialog(
                        title = "Copy ${currentItem.name} to",
                        folders = folders,
                        onDismiss = { showCopyPicker = false },
                        onSelectFolder = { folderId ->
                            showCopyPicker = false
                            viewModel.copyItem(currentItem, folderId)
                        }
                    )
                }

                if (showDeleteConfirm) {
                    ConfirmDialog(
                        title = "Move to Trash?",
                        message = "Move ${currentItem.name} to Google Drive Trash?",
                        confirmLabel = "Move to Trash",
                        isDestructive = true,
                        onDismiss = { showDeleteConfirm = false },
                        onConfirm = {
                            showDeleteConfirm = false
                            scope.launch { viewModel.trashItem(currentItem) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableDrivePhoto(
    item: FileItem,
    onToggleChrome: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    var scale by remember(item.identity) { mutableFloatStateOf(1f) }
    var offset by remember(item.identity) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.identity) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            scale = 2.5f
                            onZoomChanged(true)
                        }
                    }
                )
            }
            .pointerInput(item.identity) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                    if (newScale > 1.05f || zoom != 1f) {
                        scale = newScale
                        offset = if (scale > 1f) {
                            Offset(offset.x + pan.x, offset.y + pan.y)
                        } else {
                            Offset.Zero
                        }
                        onZoomChanged(scale > 1.05f)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        SubcomposeAsyncImage(
            model = DriveImageRequest.fromFileItem(item, fullResolution = true),
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                ),
            loading = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            },
            error = {
                Text("Unable to load full-resolution image", color = Color.White)
            }
        )
    }
}
