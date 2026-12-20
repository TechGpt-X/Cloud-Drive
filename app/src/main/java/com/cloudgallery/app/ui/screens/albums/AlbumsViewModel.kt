package com.cloudgallery.app.ui.screens.albums

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferences
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.CustomAlbumSummary
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.domain.model.SortOrder
import com.cloudgallery.app.domain.model.VirtualAlbumType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlbumsUiState(
    val accounts: List<AccountSummary> = emptyList(),
    val prefs: UserPreferences = UserPreferences(),
    val effectiveAccountId: String? = null,
    val virtualCounts: Map<VirtualAlbumType, Int> = emptyMap(),
    val customAlbums: List<CustomAlbumSummary> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class AlbumsViewModel(
    accountRepository: AccountRepository,
    private val fileRepository: FileRepository,
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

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

    private val countsFlow = effectiveAccountFlow.flatMapLatest { eff ->
        if (eff == "__NONE__") flowOf(emptyMap())
        else fileRepository.observeVirtualAlbumCounts(eff)
    }

    val uiState: StateFlow<AlbumsUiState> = combine(
        accountRepository.observeAccounts(),
        prefsRepo.preferences,
        effectiveAccountFlow,
        countsFlow,
        fileRepository.observeCustomAlbums()
    ) { accounts, prefs, eff, counts, custom ->
        AlbumsUiState(
            accounts = accounts,
            prefs = prefs,
            effectiveAccountId = if (eff == "__NONE__") null else eff,
            virtualCounts = counts,
            customAlbums = custom
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AlbumsUiState())

    fun createCustomAlbum(name: String, description: String) {
        viewModelScope.launch {
            fileRepository.createCustomAlbum(name, description, uiState.value.effectiveAccountId)
        }
    }

    fun deleteCustomAlbum(albumId: String) {
        viewModelScope.launch {
            fileRepository.deleteCustomAlbum(albumId)
        }
    }

    fun observeVirtualAlbumItems(type: VirtualAlbumType): Flow<List<FileItem>> {
        return combine(effectiveAccountFlow, prefsRepo.preferences) { eff, prefs ->
            eff to prefs.sortOrder
        }.flatMapLatest { (eff, sortOrder) ->
            if (eff == "__NONE__") flowOf(emptyList())
            else fileRepository.observeVirtualAlbumFiles(type, eff, sortOrder)
        }
    }

    fun observeCustomAlbumItems(albumId: String): Flow<List<FileItem>> {
        return prefsRepo.preferences.flatMapLatest { prefs ->
            fileRepository.observeCustomAlbumFiles(albumId, prefs.sortOrder)
        }
    }
}
