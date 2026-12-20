package com.cloudgallery.app.ui.screens.search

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.FileCategoryIcon
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class SearchFilterChip(val label: String, val category: FileCategory?, val pdfOnly: Boolean = false) {
    ALL("All", null),
    IMAGES("Images", FileCategory.IMAGE),
    VIDEOS("Videos", FileCategory.VIDEO),
    PDFS("PDFs", FileCategory.DOCUMENT, pdfOnly = true),
    DOCUMENTS("Documents", FileCategory.DOCUMENT),
    APKS("APKs", FileCategory.APK),
    ARCHIVES("Archives", FileCategory.ARCHIVE),
    AUDIO("Audio", FileCategory.AUDIO),
    OTHER("Other", FileCategory.OTHER)
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(
    accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {
    val query = MutableStateFlow("")
    val selectedChip = MutableStateFlow(SearchFilterChip.ALL)
    val sortOrder = MutableStateFlow(SortOrder.NEWEST)

    private val effectiveAccountFlow = combine(
        accountRepository.observeAccounts(),
        prefsRepo.preferences
    ) { accounts, prefs ->
        if (accounts.isEmpty()) "__NONE__"
        else if (prefs.unifiedGalleryEnabled) prefs.selectedAccountId?.takeIf { id -> accounts.any { it.accountId == id } }
        else accounts.firstOrNull { it.accountId == prefs.selectedAccountId }?.accountId
            ?: accounts.firstOrNull { it.accountId == prefs.defaultAccountId }?.accountId
            ?: accounts.firstOrNull { it.isDefault }?.accountId
            ?: accounts.first().accountId
    }

    val results: StateFlow<List<FileItem>> = combine(
        effectiveAccountFlow,
        query,
        selectedChip,
        sortOrder
    ) { acc, q, chip, sort ->
        Quad(acc, q, chip, sort)
    }.flatMapLatest { (acc, q, chip, sort) ->
        if (acc == "__NONE__") flowOf(emptyList())
        else fileRepository.observeSearch(acc, q, chip.category, sort).map { list ->
            if (chip.pdfOnly) list.filter { it.isPdf } else list
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onBack: () -> Unit,
    onOpenItem: (FileItem) -> Unit
) {
    val query by viewModel.query.collectAsState()
    val chip by viewModel.selectedChip.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val results by viewModel.results.collectAsState()
    var showSort by remember { mutableStateOf(false) }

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
                    TextField(
                        value = query,
                        onValueChange = { viewModel.query.value = it },
                        placeholder = { Text("Search files, folders, types, accounts…") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                actions = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.query.value = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear")
                        }
                    }
                    Box {
                        IconButton(onClick = { showSort = true }) {
                            Icon(Icons.Outlined.SwapVert, contentDescription = "Sort")
                        }
                        DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    onClick = { showSort = false; viewModel.sortOrder.value = order }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SearchFilterChip.entries) { entry ->
                    val selected = chip == entry
                    Surface(
                        onClick = { viewModel.selectedChip.value = entry },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (results.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.Search,
                    title = "No matching files",
                    description = "Try searching by filename, extension (pdf, apk, mp4), folder name, or account email.",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(results, key = { "${it.accountId}_${it.driveFileId}" }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenItem(item) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileCategoryIcon(category = item.category, isPdf = item.isPdf)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${FormatUtils.formatBytes(item.sizeBytes)} • ${item.parentFolderName ?: "My Drive"} • ${item.accountEmail}",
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
