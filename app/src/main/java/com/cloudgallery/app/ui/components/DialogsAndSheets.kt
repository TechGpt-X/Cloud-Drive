package com.cloudgallery.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudgallery.app.data.repository.UploadCandidate
import com.cloudgallery.app.domain.model.CacheState
import com.cloudgallery.app.domain.model.CustomAlbumSummary
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionBottomSheet(
    item: FileItem,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onToggleOffline: () -> Unit,
    onShare: () -> Unit,
    onToggleFavourite: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onMove: () -> Unit,
    onAddToAlbum: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.accountEmail} • ${if (item.isFolder) "Folder" else FormatUtils.formatBytes(item.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (!item.isFolder) {
                SheetActionRow(Icons.Outlined.Download, "Download to device") { onDismiss(); onDownload() }
                SheetActionRow(
                    Icons.Outlined.OfflinePin,
                    if (item.cacheState == CacheState.OFFLINE_PINNED) "Remove offline copy" else "Keep offline in app"
                ) { onDismiss(); onToggleOffline() }
                SheetActionRow(Icons.Outlined.Share, "Share") { onDismiss(); onShare() }
                SheetActionRow(
                    if (item.isFavourite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                    if (item.isFavourite) "Remove from Favourites" else "Add to Favourites"
                ) { onDismiss(); onToggleFavourite() }
                SheetActionRow(Icons.Outlined.AddPhotoAlternate, "Add to custom album") { onDismiss(); onAddToAlbum() }
            }
            SheetActionRow(Icons.Outlined.Edit, "Rename") { onDismiss(); onRename() }
            if (!item.isFolder) {
                SheetActionRow(Icons.Outlined.ContentCopy, "Copy") { onDismiss(); onCopy() }
            }
            SheetActionRow(Icons.Outlined.ContentCut, "Cut") { onDismiss(); onCut() }
            SheetActionRow(Icons.AutoMirrored.Outlined.DriveFileMove, "Move to folder") { onDismiss(); onMove() }
            SheetActionRow(Icons.Outlined.Info, "File details") { onDismiss(); onDetails() }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)
            SheetActionRow(Icons.Outlined.DeleteOutline, "Move to Trash", tintError = true) { onDismiss(); onDelete() }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tintError: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (tintError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileDetailsBottomSheet(
    item: FileItem,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("File details", style = MaterialTheme.typography.titleLarge)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            DetailRow("Name", item.name)
            DetailRow("Account", "${item.accountDisplayName} (${item.accountEmail})")
            DetailRow("Category", item.category.label)
            DetailRow("MIME type", item.mimeType)
            if (!item.isFolder) {
                DetailRow("Size", "${FormatUtils.formatBytes(item.sizeBytes)} (${item.sizeBytes} bytes)")
            }
            if (item.widthPx != null && item.heightPx != null) {
                DetailRow("Resolution", "${item.widthPx} × ${item.heightPx}")
            }
            if ((item.durationMs ?: 0L) > 0L) {
                DetailRow("Duration", FormatUtils.formatDuration(item.durationMs!!))
            }
            DetailRow("Parent folder", item.parentFolderName ?: "My Drive")
            DetailRow("Modified", FormatUtils.formatDateTime(item.modifiedTimeMs))
            DetailRow("Created", FormatUtils.formatDateTime(item.createdTimeMs))
            DetailRow("Offline status", item.cacheState.name.replace('_', ' '))
            DetailRow("Backup state", item.backupState.label)
            if (!item.md5Checksum.isNullOrBlank()) {
                DetailRow("MD5 checksum", item.md5Checksum)
            }
            DetailRow("Drive ID", item.driveFileId)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun TextInputDialog(
    title: String,
    initialValue: String,
    label: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (value.isNotBlank()) onConfirm(value.trim()) },
                enabled = value.isNotBlank()
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FolderPickerDialog(
    title: String,
    folders: List<FileItem>,
    onDismiss: () -> Unit,
    onSelectFolder: (folderId: String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectFolder("root") }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("My Drive (Root)", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
                items(folders, key = { "${it.accountId}_${it.driveFileId}" }) { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectFolder(folder.driveFileId) }
                            .padding(vertical = 11.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!folder.parentFolderName.isNullOrBlank()) {
                                Text(
                                    "in ${folder.parentFolderName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AlbumPickerDialog(
    albums: List<CustomAlbumSummary>,
    onDismiss: () -> Unit,
    onSelectAlbum: (String) -> Unit,
    onCreateNewAlbum: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to custom album", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                if (albums.isEmpty()) {
                    Text(
                        "No custom albums yet. Create one to organize files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(albums, key = { it.albumId }) { album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectAlbum(album.albumId) }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(album.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(
                                    "${album.itemCount} items",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCreateNewAlbum) { Text("New album") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun DuplicateUploadWarningDialog(
    candidatesWithDupes: List<UploadCandidate>,
    onDismiss: () -> Unit,
    onSkipDuplicatesAndUploadRest: () -> Unit,
    onUploadAllAnyway: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Possible duplicate files detected", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "${candidatesWithDupes.size} selected file(s) match existing files in this Google Drive account:",
                    style = MaterialTheme.typography.bodyMedium
                )
                candidatesWithDupes.take(5).forEach { cand ->
                    Text(
                        "• ${cand.displayName} (${FormatUtils.formatBytes(cand.sizeBytes)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSkipDuplicatesAndUploadRest) {
                Text("Skip duplicates")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = onUploadAllAnyway) { Text("Upload anyway") }
            }
        }
    )
}
