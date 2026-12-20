package com.cloudgallery.app.ui.screens.duplicates

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FilterNone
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.domain.model.DuplicateGroup
import com.cloudgallery.app.domain.model.DuplicateMatchType
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.ui.components.ConfirmDialog
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.theme.CloudGalleryColors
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
class DuplicateFinderViewModel(
    accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {

    val groups: StateFlow<List<DuplicateGroup>> = combine(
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
        else fileRepository.observeDuplicates(acc)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun deleteDuplicateFile(item: FileItem): Result<Int> =
        fileRepository.trashFiles(listOf(item))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateFinderScreen(
    viewModel: DuplicateFinderViewModel,
    onBack: () -> Unit
) {
    val groups by viewModel.groups.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmTrash by remember { mutableStateOf<FileItem?>(null) }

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
                title = { Text("Duplicate Finder", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (groups.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.FilterNone,
                title = "No duplicate files detected",
                description = "Cloud Gallery compares MD5 content checksums and file sizes without automatically deleting anything.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(groups, key = { it.groupKey }) { group ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (group.matchType == DuplicateMatchType.EXACT_HASH)
                                        CloudGalleryColors.SuccessTint else CloudGalleryColors.WarningTint
                                ) {
                                    Text(
                                        text = group.matchType.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (group.matchType == DuplicateMatchType.EXACT_HASH)
                                            CloudGalleryColors.SuccessGreen else CloudGalleryColors.WarningAmber,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = "${FormatUtils.formatBytes(group.reclaimableBytes)} potential savings",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            group.files.forEach { file ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${FormatUtils.formatBytes(file.sizeBytes)} • ${file.accountEmail} • ${file.parentFolderName ?: "My Drive"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = FormatUtils.formatDateTime(file.modifiedTimeMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    IconButton(onClick = { confirmTrash = file }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Move duplicate to Trash",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmTrash?.let { target ->
        ConfirmDialog(
            title = "Move duplicate to Trash?",
            message = "Move \"${target.name}\" in ${target.accountEmail} (${target.parentFolderName ?: "My Drive"}) to Google Drive Trash?",
            confirmLabel = "Move to Trash",
            isDestructive = true,
            onDismiss = { confirmTrash = null },
            onConfirm = {
                confirmTrash = null
                scope.launch {
                    val res = viewModel.deleteDuplicateFile(target)
                    snackbarHostState.showSnackbar(
                        res.fold(onSuccess = { "Moved ${target.name} to Trash" }, onFailure = { "Failed: ${it.message}" })
                    )
                }
            }
        )
    }
}
