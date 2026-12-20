package com.cloudgallery.app.ui.screens.albums

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.VirtualAlbumType
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.FileCategoryIcon
import com.cloudgallery.app.ui.components.MediaGridTile
import com.cloudgallery.app.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    title: String,
    viewModel: AlbumsViewModel,
    virtualAlbumType: VirtualAlbumType?,
    customAlbumId: String?,
    onBack: () -> Unit,
    onOpenItem: (FileItem) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val itemsFlow = if (virtualAlbumType != null) {
        viewModel.observeVirtualAlbumItems(virtualAlbumType)
    } else {
        viewModel.observeCustomAlbumItems(customAlbumId.orEmpty())
    }
    val items by itemsFlow.collectAsState(initial = emptyList())

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${items.size} items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.PhotoLibrary,
                title = "No items in $title",
                description = "Synced items matching this album will appear here automatically.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            val isMediaFocused = items.all { it.category == FileCategory.IMAGE || it.category == FileCategory.VIDEO }
            if (isMediaFocused) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(state.prefs.gridColumns.coerceIn(2, 5)),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    items(items, key = { "${it.accountId}_${it.driveFileId}" }) { item ->
                        MediaGridTile(
                            item = item,
                            maxThumbWidthPx = state.prefs.thumbnailQuality.maxWidthPx,
                            selected = false,
                            selectionMode = false,
                            onClick = { onOpenItem(item) },
                            onLongClick = { onOpenItem(item) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    items(items, key = { "${it.accountId}_${it.driveFileId}" }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenItem(item) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileCategoryIcon(category = item.category, isPdf = item.isPdf)
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${FormatUtils.formatBytes(item.sizeBytes)} • ${item.accountEmail} • ${FormatUtils.formatDateTime(item.modifiedTimeMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}
