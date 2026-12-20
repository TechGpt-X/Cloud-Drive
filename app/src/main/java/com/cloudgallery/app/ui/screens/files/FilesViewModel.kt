package com.cloudgallery.app.ui.screens.files

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferences
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.DriveSyncRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.data.repository.UploadCandidate
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.ClipboardOperation
import com.cloudgallery.app.domain.model.CustomAlbumSummary
import com.cloudgallery.app.domain.model.FileIdentity
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.util.SafFolderEnumerator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FolderCrumb(val folderId: String?, val label: String)

data class FilesUiState(
    val accounts: List<AccountSummary> = emptyList(),
    val activeAccountId: String? = null,
    val prefs: UserPreferences = UserPreferences(),
    val breadcrumbs: List<FolderCrumb> = listOf(FolderCrumb(null, "My Drive")),
    val items: List<FileItem> = emptyList(),
    val allFolders: List<FileItem> = emptyList(),
    val customAlbums: List<CustomAlbumSummary> = emptyList(),
    val selectedKeys: Set<FileIdentity> = emptySet(),
    val clipboard: ClipboardOperation? = null,
    val isGridMode: Boolean = false,
    val isRefreshing: Boolean = false,
    val pendingUploadCandidates: List<UploadCandidate>? = null
) {
    val currentFolderId: String? get() = breadcrumbs.lastOrNull()?.folderId
    val selectionMode: Boolean get() = selectedKeys.isNotEmpty()
}

sealed class FilesEvent {
    data class ShowMessage(val message: String) : FilesEvent()
    data class ShareFile(val uri: Uri, val mimeType: String) : FilesEvent()
}

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModel(
    application: Application,
    private val accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    private val syncRepository: DriveSyncRepository,
    private val transferRepository: TransferRepository,
    private val cacheRepository: CacheRepository,
    private val prefsRepo: UserPreferencesRepository
) : AndroidViewModel(application) {

    private val breadcrumbs = MutableStateFlow(listOf(FolderCrumb(null, "My Drive")))
    private val selectedKeys = MutableStateFlow<Set<FileIdentity>>(emptySet())
    private val clipboard = MutableStateFlow<ClipboardOperation?>(null)
    private val isGridMode = MutableStateFlow(false)
    private val isRefreshing = MutableStateFlow(false)
    private val pendingUpload = MutableStateFlow<List<UploadCandidate>?>(null)

    private val _events = MutableSharedFlow<FilesEvent>()
    val events = _events.asSharedFlow()

    private val activeAccountFlow = combine(
        accountRepository.observeAccounts(),
        prefsRepo.preferences
    ) { accounts, prefs ->
        accounts.firstOrNull { it.accountId == prefs.selectedAccountId }?.accountId
            ?: accounts.firstOrNull { it.accountId == prefs.defaultAccountId }?.accountId
            ?: accounts.firstOrNull { it.isDefault }?.accountId
            ?: accounts.firstOrNull()?.accountId
    }

    private val itemsFlow = combine(
        activeAccountFlow,
        breadcrumbs,
        prefsRepo.preferences
    ) { accId, crumbs, prefs ->
        Triple(accId, crumbs.lastOrNull()?.folderId, prefs.sortOrder)
    }.flatMapLatest { (accId, folderId, sortOrder) ->
        if (accId == null) flowOf(emptyList())
        else fileRepository.observeFolderChildren(accId, folderId, sortOrder)
    }

    private val foldersFlow = activeAccountFlow.flatMapLatest { accId ->
        if (accId == null) flowOf(emptyList())
        else fileRepository.observeAccountFolders(accId)
    }

    val uiState: StateFlow<FilesUiState> = combine(
        combine(accountRepository.observeAccounts(), activeAccountFlow, prefsRepo.preferences) { a, act, p ->
            Triple(a, act, p)
        },
        combine(breadcrumbs, itemsFlow, foldersFlow, fileRepository.observeCustomAlbums()) { b, i, f, al ->
            Quad(b, i, f, al)
        },
        combine(selectedKeys, clipboard, isGridMode, isRefreshing, pendingUpload) { s, cb, g, r, pu ->
            Quint(s, cb, g, r, pu)
        }
    ) { (accounts, activeAcc, prefs), (crumbs, items, folders, albums), (selected, clip, grid, refreshing, pending) ->
        FilesUiState(
            accounts = accounts,
            activeAccountId = activeAcc,
            prefs = prefs,
            breadcrumbs = crumbs,
            items = items,
            allFolders = folders,
            customAlbums = albums,
            selectedKeys = selected,
            clipboard = clip,
            isGridMode = grid,
            isRefreshing = refreshing,
            pendingUploadCandidates = pending
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FilesUiState())

    fun selectAccount(accountId: String?) {
        viewModelScope.launch {
            prefsRepo.setSelectedAccountId(accountId)
            breadcrumbs.value = listOf(FolderCrumb(null, "My Drive"))
            selectedKeys.value = emptySet()
        }
    }

    fun openFolder(folder: FileItem) {
        selectedKeys.value = emptySet()
        breadcrumbs.update { it + FolderCrumb(folder.driveFileId, folder.name) }
    }

    fun navigateToCrumb(index: Int) {
        selectedKeys.value = emptySet()
        breadcrumbs.update { list -> list.take(index + 1) }
    }

    fun navigateUp(): Boolean {
        val current = breadcrumbs.value
        return if (current.size > 1) {
            selectedKeys.value = emptySet()
            breadcrumbs.value = current.dropLast(1)
            true
        } else false
    }

    fun toggleViewMode() {
        isGridMode.update { !it }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { prefsRepo.setSortOrder(order) }
    }

    fun refresh() {
        val acc = uiState.value.activeAccountId ?: return
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                syncRepository.syncAccount(acc, forceFull = false)
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun toggleSelection(item: FileItem) {
        val key = item.identity
        selectedKeys.update { if (key in it) it - key else it + key }
    }

    fun selectAll() {
        selectedKeys.value = uiState.value.items.map { it.identity }.toSet()
    }

    fun clearSelection() {
        selectedKeys.value = emptySet()
    }

    fun getSelectedItems(): List<FileItem> {
        val keys = selectedKeys.value
        return uiState.value.items.filter { it.identity in keys }
    }

    fun createFolder(name: String) {
        val acc = uiState.value.activeAccountId ?: return
        val parent = uiState.value.currentFolderId
        viewModelScope.launch {
            val res = fileRepository.createFolder(acc, name, parent)
            _events.emit(
                FilesEvent.ShowMessage(
                    res.fold(
                        onSuccess = { "Created folder \"${it.name}\"" },
                        onFailure = { "Create folder failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            val res = fileRepository.renameFile(item, newName)
            _events.emit(
                FilesEvent.ShowMessage(
                    res.fold(
                        onSuccess = { "Renamed to $newName" },
                        onFailure = { "Rename failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun cutItems(items: List<FileItem>) {
        val acc = items.firstOrNull()?.accountId ?: return
        clipboard.value = ClipboardOperation(isCut = true, sourceAccountId = acc, items = items)
        clearSelection()
        viewModelScope.launch { _events.emit(FilesEvent.ShowMessage("${items.size} item(s) cut. Navigate to destination and tap Paste.")) }
    }

    fun copyToClipboard(items: List<FileItem>) {
        val acc = items.firstOrNull()?.accountId ?: return
        val nonFolders = items.filter { !it.isFolder }
        if (nonFolders.isEmpty()) {
            viewModelScope.launch { _events.emit(FilesEvent.ShowMessage("Select files to copy (use Cut/Move for folders).")) }
            return
        }
        clipboard.value = ClipboardOperation(isCut = false, sourceAccountId = acc, items = nonFolders)
        clearSelection()
        viewModelScope.launch { _events.emit(FilesEvent.ShowMessage("${nonFolders.size} file(s) copied. Navigate to destination and tap Paste.")) }
    }

    fun pasteClipboardHere() {
        val op = clipboard.value ?: return
        val targetAcc = uiState.value.activeAccountId ?: return
        if (op.sourceAccountId != targetAcc) {
            viewModelScope.launch {
                _events.emit(FilesEvent.ShowMessage("Switch back to the source account to move/copy within that Google Drive."))
            }
            return
        }
        val destFolderId = uiState.value.currentFolderId ?: "root"
        clipboard.value = null
        viewModelScope.launch {
            val res = if (op.isCut) {
                fileRepository.moveFiles(op.items, destFolderId)
            } else {
                fileRepository.copyFiles(op.items, destFolderId)
            }
            _events.emit(
                FilesEvent.ShowMessage(
                    res.fold(
                        onSuccess = { if (op.isCut) "Moved $it item(s)" else "Copied $it file(s)" },
                        onFailure = { "Paste failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun dismissClipboard() {
        clipboard.value = null
    }

    fun moveItems(items: List<FileItem>, targetFolderId: String?) {
        viewModelScope.launch {
            val res = fileRepository.moveFiles(items, targetFolderId)
            clearSelection()
            _events.emit(
                FilesEvent.ShowMessage(
                    res.fold(onSuccess = { "Moved $it item(s)" }, onFailure = { "Move failed: ${it.message}" })
                )
            )
        }
    }

    fun copyItems(items: List<FileItem>, targetFolderId: String?) {
        viewModelScope.launch {
            val res = fileRepository.copyFiles(items, targetFolderId)
            clearSelection()
            _events.emit(
                FilesEvent.ShowMessage(
                    res.fold(onSuccess = { "Copied $it file(s)" }, onFailure = { "Copy failed: ${it.message}" })
                )
            )
        }
    }

    fun trashItems(items: List<FileItem>) {
        viewModelScope.launch {
            val res = fileRepository.trashFiles(items)
            clearSelection()
            _events.emit(
                FilesEvent.ShowMessage(
                    res.fold(onSuccess = { "Moved $it item(s) to Trash" }, onFailure = { "Delete failed: ${it.message}" })
                )
            )
        }
    }

    fun downloadItems(items: List<FileItem>) {
        viewModelScope.launch {
            val files = items.filter { !it.isFolder }
            files.forEach { transferRepository.enqueueDownload(it, saveToPublicMediaStore = true) }
            clearSelection()
            _events.emit(FilesEvent.ShowMessage("Queued ${files.size} download(s)"))
        }
    }

    fun toggleOffline(item: FileItem) {
        viewModelScope.launch {
            if (item.cacheState == com.cloudgallery.app.domain.model.CacheState.OFFLINE_PINNED) {
                cacheRepository.unpinOffline(item)
                _events.emit(FilesEvent.ShowMessage("Removed offline copy"))
            } else {
                val res = cacheRepository.pinOffline(item)
                _events.emit(FilesEvent.ShowMessage(if (res.isSuccess) "Pinned offline" else "Offline save failed"))
            }
        }
    }

    fun toggleFavourite(item: FileItem) {
        viewModelScope.launch { fileRepository.toggleFavourite(item) }
    }

    fun shareItem(item: FileItem) {
        viewModelScope.launch {
            fileRepository.stageShareUri(item)
                .onSuccess { (uri, mime) -> _events.emit(FilesEvent.ShareFile(uri, mime)) }
                .onFailure { _events.emit(FilesEvent.ShowMessage("Share failed: ${it.message}")) }
        }
    }

    fun addToAlbum(albumId: String, items: List<FileItem>) {
        viewModelScope.launch {
            fileRepository.addFilesToCustomAlbum(albumId, items)
            clearSelection()
            _events.emit(FilesEvent.ShowMessage("Added to album"))
        }
    }

    fun prepareUploads(uris: List<Uri>) {
        val acc = uiState.value.activeAccountId ?: return
        val parent = uiState.value.currentFolderId
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val candidates = transferRepository.inspectUploadCandidates(uris, acc, parent)
            if (candidates.any { it.duplicateMatches.isNotEmpty() }) {
                pendingUpload.value = candidates
            } else {
                enqueueCandidates(acc, parent, candidates)
            }
        }
    }

    fun uploadFolderTree(treeUri: Uri) {
        val acc = uiState.value.activeAccountId ?: return
        val rootParent = uiState.value.currentFolderId
        viewModelScope.launch {
            val entries = SafFolderEnumerator.enumerateTree(getApplication(), treeUri)
            if (entries.isEmpty()) {
                _events.emit(FilesEvent.ShowMessage("Selected folder is empty."))
                return@launch
            }
            val folderCache = HashMap<String, String>()
            for (entry in entries) {
                var currentParent = rootParent
                var pathAcc = ""
                for (seg in entry.relativeFolderSegments) {
                    pathAcc = "$pathAcc/$seg"
                    val cached = folderCache[pathAcc]
                    currentParent = if (cached != null) cached else {
                        val created = fileRepository.createFolder(acc, seg, currentParent).getOrNull()
                        if (created != null) {
                            folderCache[pathAcc] = created.driveFileId
                            created.driveFileId
                        } else currentParent
                    }
                }
                transferRepository.enqueueUpload(
                    accountId = acc,
                    uri = entry.uri,
                    displayName = entry.displayName,
                    mimeType = entry.mimeType,
                    sizeBytes = entry.sizeBytes,
                    parentFolderId = currentParent,
                    verifyBackup = false
                )
            }
            _events.emit(FilesEvent.ShowMessage("Queued ${entries.size} files from folder"))
        }
    }

    fun resolvePendingUploads(skipDuplicates: Boolean) {
        val acc = uiState.value.activeAccountId ?: return
        val parent = uiState.value.currentFolderId
        val list = pendingUpload.value ?: return
        pendingUpload.value = null
        val filtered = if (skipDuplicates) list.filter { it.duplicateMatches.isEmpty() } else list
        if (filtered.isEmpty()) return
        viewModelScope.launch { enqueueCandidates(acc, parent, filtered) }
    }

    fun dismissPendingUploads() {
        pendingUpload.value = null
    }

    private suspend fun enqueueCandidates(accountId: String, parentId: String?, list: List<UploadCandidate>) {
        list.forEach { cand ->
            transferRepository.enqueueUpload(
                accountId = accountId,
                uri = cand.uri,
                displayName = cand.displayName,
                mimeType = cand.mimeType,
                sizeBytes = cand.sizeBytes,
                parentFolderId = parentId
            )
        }
        _events.emit(FilesEvent.ShowMessage("Queued ${list.size} upload(s)"))
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
    private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
