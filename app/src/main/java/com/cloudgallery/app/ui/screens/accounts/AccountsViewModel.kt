package com.cloudgallery.app.ui.screens.accounts

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferences
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.remote.GoogleAuthManager
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.DriveSyncRepository
import com.cloudgallery.app.domain.model.AccountSummary
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountsUiState(
    val accounts: List<AccountSummary> = emptyList(),
    val prefs: UserPreferences = UserPreferences(),
    val recoveryIntents: Map<String, Intent> = emptyMap()
)

sealed class AccountsEvent {
    data class LaunchSignIn(val intent: Intent) : AccountsEvent()
    data class ShowMessage(val message: String) : AccountsEvent()
}

class AccountsViewModel(
    private val accountRepository: AccountRepository,
    private val syncRepository: DriveSyncRepository,
    private val authManager: GoogleAuthManager,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private val _events = MutableSharedFlow<AccountsEvent>()
    val events = _events.asSharedFlow()

    val uiState: StateFlow<AccountsUiState> = combine(
        accountRepository.observeAccounts(),
        prefsRepo.preferences,
        authManager.recoveryIntents
    ) { accounts, prefs, recovery ->
        AccountsUiState(accounts, prefs, recovery)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccountsUiState())

    fun startAddAccount() {
        viewModelScope.launch {
            val intent = authManager.createAddAccountSignInIntent()
            _events.emit(AccountsEvent.LaunchSignIn(intent))
        }
    }

    fun handleSignInActivityResult(data: Intent?) {
        viewModelScope.launch {
            val result = authManager.handleSignInResult(data)
            result.onSuccess { account ->
                _events.emit(AccountsEvent.ShowMessage("Connected ${account.email}. Syncing library…"))
                syncRepository.syncAccount(account.accountId, forceFull = false)
            }.onFailure { err ->
                _events.emit(AccountsEvent.ShowMessage(err.message ?: "Sign-in did not complete."))
            }
        }
    }

    fun onRecoveryConsentResult(accountId: String, granted: Boolean) {
        viewModelScope.launch {
            authManager.onRecoveryConsentResult(accountId, granted)
            if (granted) {
                syncRepository.syncAccount(accountId, forceFull = false)
            }
        }
    }

    fun syncAccount(accountId: String, forceFull: Boolean = false) {
        viewModelScope.launch {
            val res = syncRepository.syncAccount(accountId, forceFull)
            res.onSuccess { count ->
                _events.emit(AccountsEvent.ShowMessage("Synced $count item(s)"))
            }.onFailure { err ->
                _events.emit(AccountsEvent.ShowMessage(err.message ?: "Sync failed"))
            }
        }
    }

    fun setDefaultAccount(accountId: String) {
        viewModelScope.launch {
            accountRepository.setDefaultAccount(accountId)
            _events.emit(AccountsEvent.ShowMessage("Updated default Google account"))
        }
    }

    fun disconnectAccount(accountId: String, clearOffline: Boolean) {
        viewModelScope.launch {
            accountRepository.disconnectAccount(accountId, clearOffline)
            _events.emit(AccountsEvent.ShowMessage("Account disconnected"))
        }
    }
}
