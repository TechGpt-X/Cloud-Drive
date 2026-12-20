package com.cloudgallery.app.ui.screens.cleanup

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.StorageCleanupRepository
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.BackupState
import com.cloudgallery.app.domain.model.LocalMediaItem
import com.cloudgallery.app.ui.components.AccountFilterSelector
import com.cloudgallery.app.ui.components.ConfirmDialog
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.theme.CloudGalleryColors
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FreeUpUiState(
    val accounts: List<AccountSummary> = emptyList(),
    val targetAccountId: String? = null,
    val localItems: List<LocalMediaItem> = emptyList(),
    val selectedUris: Set<String> = emptySet(),
    val isScanning: Boolean = false,
    val isBackingUp: Boolean = false,
    val backupProgressText: String? = null
) {
    val selectedItems: List<LocalMediaItem>
        get() = localItems.filter { it.contentUri in selectedUris }
    val verifiedSelectedItems: List<LocalMediaItem>
        get() = selectedItems.filter { it.backupState == BackupState.BACKUP_VERIFIED }
}

sealed class FreeUpEvent {
    data class ShowMessage(val message: String) : FreeUpEvent()
    data class RequestOsMediaDelete(val uris: List<Uri>) : FreeUpEvent()
}

class FreeUpStorageViewModel(
    accountRepository: AccountRepository,
    private val cleanupRepository: StorageCleanupRepository,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private val targetAccountId = MutableStateFlow<String?>(null)
    private val localItems = MutableStateFlow<List<LocalMediaItem>>(emptyList())
    private val selectedUris = MutableStateFlow<Set<String>>(emptySet())
    private val isScanning = MutableStateFlow(false)
    private val isBackingUp = MutableStateFlow(false)
    private val backupProgressText = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<FreeUpEvent>()
    val events = _events.asSharedFlow()

    val uiState: StateFlow<FreeUpUiState> = combine(
        combine(accountRepository.observeAccounts(), prefsRepo.preferences, targetAccountId) { accs, prefs, chosen ->
            val resolved = chosen?.takeIf { id -> accs.any { it.accountId == id } }
                ?: accs.firstOrNull { it.accountId == prefs.defaultAccountId }?.accountId
                ?: accs.firstOrNull { it.isDefault }?.accountId
                ?: accs.firstOrNull()?.accountId
            accs to resolved
        },
        combine(localItems, selectedUris, isScanning, isBackingUp, backupProgressText) { items, sel, scan, bus, prog ->
            Quint(items, sel, scan, bus, prog)
        }
    ) { (accs, resolvedAcc), (items, sel, scan, bus, prog) ->
        FreeUpUiState(
            accounts = accs,
            targetAccountId = resolvedAcc,
            localItems = items,
            selectedUris = sel,
            isScanning = scan,
            isBackingUp = bus,
            backupProgressText = prog
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FreeUpUiState())

    fun selectTargetAccount(accountId: String?) {
        targetAccountId.value = accountId
    }

    fun scanDeviceMedia() {
        viewModelScope.launch {
            isScanning.value = true
            try {
                localItems.value = cleanupRepository.scanEligibleLocalMedia()
            } finally {
                isScanning.value = false
            }
        }
    }

    fun toggleSelection(uri: String) {
        selectedUris.update { if (uri in it) it - uri else it + uri }
    }

    fun selectAllUnverified() {
        selectedUris.value = uiState.value.localItems
            .filter { it.backupState != BackupState.BACKUP_VERIFIED }
            .map { it.contentUri }
            .toSet()
    }

    fun selectAllVerified() {
        selectedUris.value = uiState.value.localItems
            .filter { it.backupState == BackupState.BACKUP_VERIFIED }
            .map { it.contentUri }
            .toSet()
    }

    fun clearSelection() {
        selectedUris.value = emptySet()
    }

    fun backupAndVerifySelected() {
        val accId = uiState.value.targetAccountId
        if (accId == null) {
            viewModelScope.launch { _events.emit(FreeUpEvent.ShowMessage("Connect a Google account first.")) }
            return
        }
        val targets = uiState.value.selectedItems.filter { it.backupState != BackupState.BACKUP_VERIFIED }
        if (targets.isEmpty()) {
            viewModelScope.launch { _events.emit(FreeUpEvent.ShowMessage("Select unverified local files to back up.")) }
            return
        }

        viewModelScope.launch {
            isBackingUp.value = true
            var verifiedCount = 0
            var failedCount = 0
            try {
                targets.forEachIndexed { index, item ->
                    backupProgressText.value = "Uploading & verifying ${index + 1}/${targets.size}: ${item.displayName}"
                    localItems.update { list ->
                        list.map {
                            if (it.contentUri == item.contentUri) it.copy(backupState = BackupState.UPLOAD_PENDING) else it
                        }
                    }
                    val res = cleanupRepository.backupAndVerifyItem(item, accId, null)
                    if (res.isSuccess) verifiedCount++ else failedCount++
                }
                localItems.value = cleanupRepository.scanEligibleLocalMedia()
                _events.emit(
                    FreeUpEvent.ShowMessage(
                        "Backup verification finished: $verifiedCount verified, $failedCount failed."
                    )
                )
            } finally {
                isBackingUp.value = false
                backupProgressText.value = null
            }
        }
    }

    fun requestDeleteVerifiedCopies() {
        viewModelScope.launch {
            val candidates = uiState.value.verifiedSelectedItems.map { Uri.parse(it.contentUri) }
            val strictlyVerified = cleanupRepository.filterOnlyVerifiedDeletableUris(candidates)
            if (strictlyVerified.isEmpty()) {
                _events.emit(
                    FreeUpEvent.ShowMessage("Only cloud-verified files can be removed locally. Unverified files are protected.")
                )
                return@launch
            }
            _events.emit(FreeUpEvent.RequestOsMediaDelete(strictlyVerified))
        }
    }

    fun onOsDeleteConfirmed(deletedUris: List<Uri>) {
        viewModelScope.launch {
            cleanupRepository.markLocalFilesDeleted(deletedUris)
            selectedUris.update { it - deletedUris.map { u -> u.toString() }.toSet() }
            localItems.value = cleanupRepository.scanEligibleLocalMedia()
            _events.emit(
                FreeUpEvent.ShowMessage("Removed ${deletedUris.size} verified local file(s). Cloud originals preserved.")
            )
        }
    }

    private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeUpStorageScreen(
    viewModel: FreeUpStorageViewModel,
    onBack: () -> Unit,
    onOpenAccounts: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showConfirmDeleteDialog by remember { mutableStateOf<List<Uri>?>(null) }
    var pendingDeleteUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.scanDeviceMedia()
    }

    val osDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && pendingDeleteUris.isNotEmpty()) {
            viewModel.onOsDeleteConfirmed(pendingDeleteUris)
        }
        pendingDeleteUris = emptyList()
    }

    LaunchedEffect(Unit) {
        permLauncher.launch(requiredPermissions)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is FreeUpEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
                is FreeUpEvent.RequestOsMediaDelete -> {
                    showConfirmDeleteDialog = ev.uris
                }
            }
        }
    }

    fun launchSystemDelete(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingDeleteUris = uris
            val pi = MediaStore.createDeleteRequest(context.contentResolver, uris)
            osDeleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } else {
            // API 26–29 direct or RecoverableSecurityException
            val deleted = mutableListOf<Uri>()
            for (uri in uris) {
                try {
                    val count = context.contentResolver.delete(uri, null, null)
                    if (count > 0) deleted.add(uri)
                } catch (sec: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                        pendingDeleteUris = listOf(uri)
                        osDeleteLauncher.launch(
                            IntentSenderRequest.Builder(sec.userAction.actionIntent.intentSender).build()
                        )
                        break
                    }
                }
            }
            if (deleted.isNotEmpty()) {
                viewModel.onOsDeleteConfirmed(deleted)
            }
        }
    }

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
                title = { Text("Free Up Device Storage", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { viewModel.scanDeviceMedia() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Rescan local files")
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
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Safety Guarantee",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Local files are NEVER deleted until uploaded to Google Drive, verified by server size & checksum, and confirmed retrievable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.accounts.isNotEmpty()) {
                        AccountFilterSelector(
                            accounts = state.accounts,
                            unifiedGalleryEnabled = false,
                            selectedAccountId = state.targetAccountId,
                            onSelectAccount = { viewModel.selectTargetAccount(it) },
                            onAddAccountClick = onOpenAccounts
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.selectAllUnverified() }) {
                            Text("Select unverified", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(onClick = { viewModel.selectAllVerified() }) {
                            Text("Select verified", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (state.isScanning || state.isBackingUp) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                state.backupProgressText?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            if (state.localItems.isEmpty() && !state.isScanning) {
                EmptyStateView(
                    icon = Icons.Outlined.CleaningServices,
                    title = "No eligible local media found",
                    description = "Grant scoped media access or tap refresh to scan photos and videos on your device.",
                    actionLabel = "Scan Media",
                    onAction = { permLauncher.launch(requiredPermissions) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(state.localItems, key = { it.contentUri }) { item ->
                        val selected = item.contentUri in state.selectedUris
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleSelection(item.contentUri) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (selected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${FormatUtils.formatBytes(item.sizeBytes)} • ${item.relativePath.ifBlank { "Device" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                item.errorMessage?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            BackupBadge(item.backupState)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.backupAndVerifySelected() },
                    enabled = state.selectedItems.isNotEmpty() && !state.isBackingUp,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Back Up & Verify", maxLines = 1)
                }

                val verifiedBytes = state.verifiedSelectedItems.sumOf { it.sizeBytes }
                OutlinedButton(
                    onClick = { viewModel.requestDeleteVerifiedCopies() },
                    enabled = state.verifiedSelectedItems.isNotEmpty() && !state.isBackingUp,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (verifiedBytes > 0) "Free ${FormatUtils.formatBytes(verifiedBytes)}" else "Delete Verified",
                        color = if (state.verifiedSelectedItems.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }

    showConfirmDeleteDialog?.let { uris ->
        ConfirmDialog(
            title = "Delete ${uris.size} verified local file(s)?",
            message = "Cloud Gallery verified that these files exist and are retrievable on Google Drive. Android will now ask your confirmation to remove only the local device copies.",
            confirmLabel = "Continue",
            isDestructive = true,
            onDismiss = { showConfirmDeleteDialog = null },
            onConfirm = {
                showConfirmDeleteDialog = null
                launchSystemDelete(uris)
            }
        )
    }
}

@Composable
private fun BackupBadge(state: BackupState) {
    val (bg, fg) = when (state) {
        BackupState.BACKUP_VERIFIED -> CloudGalleryColors.SuccessTint to CloudGalleryColors.SuccessGreen
        BackupState.BACKED_UP -> CloudGalleryColors.AccentBlueTint to CloudGalleryColors.AccentBlue
        BackupState.UPLOAD_FAILED -> CloudGalleryColors.DangerTint to CloudGalleryColors.DangerRed
        BackupState.UPLOAD_PENDING -> CloudGalleryColors.WarningTint to CloudGalleryColors.WarningAmber
        else -> MaterialTheme.colorScheme.surfaceContainer to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(6.dp), color = bg) {
        Text(
            text = state.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
