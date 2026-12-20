package com.cloudgallery.app.ui.screens.photos

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferences
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.remote.GoogleAuthManager
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.DriveSyncRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.data.repository.UploadCandidate
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.CustomAlbumSummary
import com.cloudgallery.app.domain.model.FileIdentity
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.PhotosFilterTab
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MonthSection(
    val title: String,
    val items: List<FileItem>
)

data class PhotosUiState(
    val accounts: List<AccountSummary> = emptyList(),
    val prefs: UserPreferences = UserPreferences(),
    val effectiveAccountId: String? = null,
    val filterTab: PhotosFilterTab = PhotosFilterTab.ALL_PHOTOS,
    val sortOrder: SortOrder = SortOrder.NEWEST,
    val sections: List<MonthSection> = emptyList(),
    val flatItems: List<FileItem> = emptyList(),
    val selectedKeys: Set<FileIdentity> = emptySet(),
    val isRefreshing: Boolean = false,
    val customAlbums: List<CustomAlbumSummary> = emptyList(),
    val accountFolders: List<FileItem> = emptyList(),
    val recoveryIntents: Map<String, Intent> = emptyMap(),
    val pendingUploadCandidates: List<UploadCandidate>? = null,
    val pendingUploadAccountId: String? = null
) {
    val selectionMode: Boolean get() = selectedKeys.isNotEmpty()
}

sealed class PhotosEvent {
    data class ShowMessage(val message: String) : PhotosEvent()
    data class ShareFile(val uri: Uri, val mimeType: String) : PhotosEvent()
}

@OptIn(ExperimentalCoroutinesApi::class)
class PhotosViewModel(
    private val accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    private val syncRepository: DriveSyncRepository,
    private val transferRepository: TransferRepository,
    private val cacheRepository: CacheRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val authManager: GoogleAuthManager
) : ViewModel() {

    private val filterTab = MutableStateFlow(PhotosFilterTab.ALL_PHOTOS)
    private val selectedKeys = MutableStateFlow<Set<FileIdentity>>(emptySet())
    private val isRefreshing = MutableStateFlow(false)
    private val pendingUpload = MutableStateFlow<Pair<String, List<UploadCandidate>>?>(null)

    private val _events = MutableSharedFlow<PhotosEvent>()
    val events = _events.asSharedFlow()

    private val effectiveAccountFlow = combine(
        accountRepository.observeAccounts(),
        prefsRepo.preferences
    ) { accounts, prefs ->
        resolveEffectiveAccountId(accounts, prefs)
    }

    private val mediaFlow = combine(
        effectiveAccountFlow,
        filterTab,
        prefsRepo.preferences
    ) { effectiveAccount, tab, prefs ->
        Triple(effectiveAccount, tab, prefs.sortOrder)
    }.flatMapLatest { (effectiveAcc, tab, sortOrder) ->
        if (effectiveAcc == "__NO_ACCOUNTS__") {
            flowOf(emptyList())
        } else {
            fileRepository.observeGalleryMedia(effectiveAcc, tab, sortOrder)
        }
    }

    private val foldersFlow = effectiveAccountFlow.flatMapLatest { eff ->
        if (eff == null || eff == "__NO_ACCOUNTS__") flowOf(emptyList())
        else fileRepository.observeAccountFolders(eff)
    }

    val uiState: StateFlow<PhotosUiState> = combine(
        combine(accountRepository.observeAccounts(), prefsRepo.preferences, effectiveAccountFlow) { a, p, e ->
            Triple(a, p, e)
        },
        combine(mediaFlow, filterTab, selectedKeys, isRefreshing) { m, t, s, r ->
            Quad(m, t, s, r)
        },
        combine(fileRepository.observeCustomAlbums(), foldersFlow, authManager.recoveryIntents, pendingUpload) { al, fo, rec, pu ->
            Quad(al, fo, rec, pu)
        }
    ) { (accounts, prefs, eff), (items, tab, selected, refreshing), (albums, folders, recIntents, uploadPair) ->
        val grouped = groupItemsBySection(items, prefs.sortOrder)
        PhotosUiState(
            accounts = accounts,
            prefs = prefs,
            effectiveAccountId = if (eff == "__NO_ACCOUNTS__") null else eff,
            filterTab = tab,
            sortOrder = prefs.sortOrder,
            sections = grouped,
            flatItems = items,
            selectedKeys = selected,
            isRefreshing = refreshing,
            customAlbums = albums,
            accountFolders = folders,
            recoveryIntents = recIntents,
            pendingUploadCandidates = uploadPair?.second,
            pendingUploadAccountId = uploadPair?.first
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PhotosUiState())

    private fun resolveEffectiveAccountId(accounts: List<AccountSummary>, prefs: UserPreferences): String? {
        if (accounts.isEmpty()) return "__NO_ACCOUNTS__"
        return if (prefs.unifiedGalleryEnabled) {
            // In Unified Mode: null means All Accounts, or user can filter to a specific account.
            prefs.selectedAccountId?.takeIf { id -> accounts.any { it.accountId == id } }
        } else {
            // Unified Gallery OFF (Default): ALWAYS scope to a single active account.
            accounts.firstOrNull { it.accountId == prefs.selectedAccountId }?.accountId
                ?: accounts.firstOrNull { it.accountId == prefs.defaultAccountId }?.accountId
                ?: accounts.firstOrNull { it.isDefault }?.accountId
                ?: accounts.first().accountId
        }
    }

    private fun groupItemsBySection(items: List<FileItem>, sortOrder: SortOrder): List<MonthSection> {
        if (items.isEmpty()) return emptyList()
        if (sortOrder == SortOrder.NAME_ASC || sortOrder == SortOrder.NAME_DESC ||
            sortOrder == SortOrder.LARGEST || sortOrder == SortOrder.SMALLEST
        ) {
            return listOf(MonthSection(sortOrder.label, items))
        }
        return items.groupBy { FormatUtils.formatMonthYear(it.modifiedTimeMs) }
            .map { (month, list) -> MonthSection(month, list) }
    }

    fun setFilterTab(tab: PhotosFilterTab) {
        filterTab.value = tab
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { prefsRepo.setSortOrder(order) }
    }

    fun selectAccountFilter(accountId: String?) {
        viewModelScope.launch { prefsRepo.setSelectedAccountId(accountId) }
    }

    fun refresh() {
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                val eff = uiState.value.effectiveAccountId
                val prefs = uiState.value.prefs
                if (prefs.unifiedGalleryEnabled && eff == null) {
                    syncRepository.syncAllConnectedAccounts(forceFull = false)
                } else if (eff != null) {
                    syncRepository.syncAccount(eff, forceFull = false)
                } else {
                    syncRepository.syncAllConnectedAccounts(forceFull = false)
                }
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun toggleSelection(item: FileItem) {
        val key = item.identity
        selectedKeys.update { current ->
            if (key in current) current - key else current + key
        }
    }

    fun selectAll() {
        selectedKeys.value = uiState.value.flatItems.map { it.identity }.toSet()
    }

    fun clearSelection() {
        selectedKeys.value = emptySet()
    }

    fun getSelectedItems(): List<FileItem> {
        val keys = selectedKeys.value
        return uiState.value.flatItems.filter { it.identity in keys }
    }

    fun downloadItems(items: List<FileItem>) {
        viewModelScope.launch {
            items.forEach { transferRepository.enqueueDownload(it, saveToPublicMediaStore = true) }
            clearSelection()
            _events.emit(PhotosEvent.ShowMessage("Queued ${items.size} download(s)"))
        }
    }

    fun toggleOffline(item: FileItem) {
        viewModelScope.launch {
            if (item.cacheState == com.cloudgallery.app.domain.model.CacheState.OFFLINE_PINNED) {
                cacheRepository.unpinOffline(item)
                _events.emit(PhotosEvent.ShowMessage("Removed offline copy"))
            } else {
                val res = cacheRepository.pinOffline(item)
                _events.emit(
                    PhotosEvent.ShowMessage(
                        if (res.isSuccess) "Saved for offline viewing"
                        else "Offline save failed: ${res.exceptionOrNull()?.message}"
                    )
                )
            }
        }
    }

    fun toggleFavourite(items: List<FileItem>) {
        viewModelScope.launch {
            var updated = 0
            items.forEach { item ->
                if (fileRepository.toggleFavourite(item).isSuccess) updated++
            }
            clearSelection()
            _events.emit(PhotosEvent.ShowMessage("Updated $updated item(s)"))
        }
    }

    fun trashItems(items: List<FileItem>) {
        viewModelScope.launch {
            val res = fileRepository.trashFiles(items)
            clearSelection()
            _events.emit(
                PhotosEvent.ShowMessage(
                    res.fold(
                        onSuccess = { "Moved $it item(s) to Trash" },
                        onFailure = { "Trash failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            val res = fileRepository.renameFile(item, newName)
            _events.emit(
                PhotosEvent.ShowMessage(
                    res.fold(
                        onSuccess = { "Renamed to $newName" },
                        onFailure = { "Rename failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun moveItems(items: List<FileItem>, targetFolderId: String?) {
        viewModelScope.launch {
            val res = fileRepository.moveFiles(items, targetFolderId)
            clearSelection()
            _events.emit(
                PhotosEvent.ShowMessage(
                    res.fold(
                        onSuccess = { "Moved $it item(s)" },
                        onFailure = { "Move failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun copyItems(items: List<FileItem>, targetFolderId: String?) {
        viewModelScope.launch {
            val res = fileRepository.copyFiles(items, targetFolderId)
            clearSelection()
            _events.emit(
                PhotosEvent.ShowMessage(
                    res.fold(
                        onSuccess = { "Copied $it item(s)" },
                        onFailure = { "Copy failed: ${it.message}" }
                    )
                )
            )
        }
    }

    fun shareItem(item: FileItem) {
        viewModelScope.launch {
            val res = fileRepository.stageShareUri(item)
            res.onSuccess { (uri, mime) ->
                _events.emit(PhotosEvent.ShareFile(uri, mime))
            }.onFailure {
                _events.emit(PhotosEvent.ShowMessage("Share failed: ${it.message}"))
            }
        }
    }

    fun addToAlbum(albumId: String, items: List<FileItem>) {
        viewModelScope.launch {
            fileRepository.addFilesToCustomAlbum(albumId, items)
            clearSelection()
            _events.emit(PhotosEvent.ShowMessage("Added ${items.size} item(s) to album"))
        }
    }

    fun createAlbumAndAdd(name: String, items: List<FileItem>) {
        viewModelScope.launch {
            val albumId = fileRepository.createCustomAlbum(name, "", uiState.value.effectiveAccountId)
            fileRepository.addFilesToCustomAlbum(albumId, items)
            clearSelection()
            _events.emit(PhotosEvent.ShowMessage("Created album \"$name\""))
        }
    }

    fun prepareMediaUploads(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val targetAccount = uiState.value.effectiveAccountId
                ?: uiState.value.accounts.firstOrNull()?.accountId
            if (targetAccount == null) {
                _events.emit(PhotosEvent.ShowMessage("Connect a Google account before uploading."))
                return@launch
            }
            val candidates = transferRepository.inspectUploadCandidates(uris, targetAccount, null)
            val hasDupes = candidates.any { it.duplicateMatches.isNotEmpty() }
            if (hasDupes) {
                pendingUpload.value = targetAccount to candidates
            } else {
                enqueueAllCandidates(targetAccount, candidates)
            }
        }
    }

    fun resolvePendingUploads(skipDuplicates: Boolean) {
        val pair = pendingUpload.value ?: return
        pendingUpload.value = null
        val filtered = if (skipDuplicates) pair.second.filter { it.duplicateMatches.isEmpty() } else pair.second
        if (filtered.isEmpty()) return
        viewModelScope.launch { enqueueAllCandidates(pair.first, filtered) }
    }

    fun dismissPendingUploads() {
        pendingUpload.value = null
    }

    private suspend fun enqueueAllCandidates(accountId: String, candidates: List<UploadCandidate>) {
        candidates.forEach { cand ->
            transferRepository.enqueueUpload(
                accountId = accountId,
                uri = cand.uri,
                displayName = cand.displayName,
                mimeType = cand.mimeType,
                sizeBytes = cand.sizeBytes,
                parentFolderId = null,
                verifyBackup = false
            )
        }
        _events.emit(PhotosEvent.ShowMessage("Queued ${candidates.size} upload(s)"))
    }

    fun onRecoveryConsent(accountId: String, granted: Boolean) {
        viewModelScope.launch {
            authManager.onRecoveryConsentResult(accountId, granted)
            if (granted) syncRepository.syncAccount(accountId)
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
