package com.cloudgallery.app.ui.screens.trash

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.ui.components.ConfirmDialog
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.FileCategoryIcon
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class TrashViewModel(
    accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {
    val trashedItems: StateFlow<List<FileItem>> = combine(
        accountRepository.observeAccounts(),
        prefsRepo.preferences
    ) { accounts, prefs ->
        if (accounts.isEmpty()) "__NONE__"
        else if (prefs.unifiedGalleryEnabled) prefs.selectedAccountId?.takeIf { id -> accounts.any { it.accountId == id } }
        else accounts.firstOrNull { it.accountId == prefs.selectedAccountId }?.accountId
            ?: accounts.firstOrNull { it.isDefault }?.accountId
            ?: accounts.first().accountId
    }.flatMapLatest { acc ->
        if (acc == "__NONE__") flowOf(emptyList())
        else fileRepository.observeTrashed(acc)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun restore(item: FileItem) = fileRepository.restoreFiles(listOf(item))
    suspend fun deleteForever(item: FileItem) = fileRepository.deletePermanently(listOf(item))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    viewModel: TrashViewModel,
    onBack: () -> Unit
) {
    val items by viewModel.trashedItems.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var permDeleteTarget by remember { mutableStateOf<FileItem?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Trash", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.DeleteOutline,
                title = "Trash is empty",
                description = "Files moved to Trash can be restored or permanently deleted here.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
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
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FileCategoryIcon(category = item.category, isPdf = item.isPdf)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatBytes(item.sizeBytes)} • ${item.accountEmail}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val res = viewModel.restore(item)
                                    snackbarHostState.showSnackbar(
                                        res.fold(onSuccess = { "Restored ${item.name}" }, onFailure = { "Restore failed: ${it.message}" })
                                    )
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restore")
                        }
                        IconButton(onClick = { permDeleteTarget = item }) {
                            Icon(
                                Icons.Outlined.DeleteForever,
                                contentDescription = "Delete permanently",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    permDeleteTarget?.let { item ->
        ConfirmDialog(
            title = "Delete permanently?",
            message = "\"${item.name}\" will be permanently deleted from ${item.accountEmail}'s Google Drive and cannot be recovered.",
            confirmLabel = "Delete forever",
            isDestructive = true,
            onDismiss = { permDeleteTarget = null },
            onConfirm = {
                permDeleteTarget = null
                scope.launch {
                    val res = viewModel.deleteForever(item)
                    snackbarHostState.showSnackbar(
                        res.fold(onSuccess = { "Permanently deleted ${item.name}" }, onFailure = { "Delete failed: ${it.message}" })
                    )
                }
            }
        )
    }
}
