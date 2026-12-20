package com.cloudgallery.app.ui.screens.accounts

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.AuthState
import com.cloudgallery.app.ui.components.AccountAvatar
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.StorageQuotaBar
import com.cloudgallery.app.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onOpenSetupGuide: () -> Unit,
    onOpenStorageAnalyzer: (String) -> Unit,
    onOpenTransfers: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var disconnectTarget by remember { mutableStateOf<AccountSummary?>(null) }
    var clearOfflineOnRemove by remember { mutableStateOf(true) }
    var pendingRecoveryAccountId by remember { mutableStateOf<String?>(null) }

    val signInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.handleSignInActivityResult(result.data)
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val accId = pendingRecoveryAccountId
        pendingRecoveryAccountId = null
        if (accId != null) {
            viewModel.onRecoveryConsentResult(accId, result.resultCode == Activity.RESULT_OK)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                is AccountsEvent.LaunchSignIn -> signInLauncher.launch(ev.intent)
                is AccountsEvent.ShowMessage -> snackbarHostState.showSnackbar(ev.message)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        "Accounts",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSetupGuide) {
                        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "OAuth & Cloud Console Setup Guide")
                    }
                    IconButton(onClick = { viewModel.startAddAccount() }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add Google account")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Account Storage & Isolation",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Each Google account keeps its own separate Drive quota (typically 15 GB shared across Drive, Gmail & Google Photos on personal accounts), independent sync state, and isolated OAuth tokens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = onOpenSetupGuide, contentPadding = PaddingValues(0.dp)) {
                                Text("Cloud Console & SHA-1 guide")
                            }
                            TextButton(onClick = onOpenTransfers, contentPadding = PaddingValues(0.dp)) {
                                Text("Transfer queues")
                            }
                        }
                    }
                }
            }

            if (state.accounts.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Outlined.AccountCircle,
                        title = "No Google accounts connected",
                        description = "Connect a Google account via official Google OAuth. Your password is never requested or stored.",
                        actionLabel = "Connect Google Account",
                        onAction = { viewModel.startAddAccount() }
                    )
                }
            } else {
                items(state.accounts, key = { it.accountId }) { account ->
                    AccountDashboardCard(
                        account = account,
                        onSync = { viewModel.syncAccount(account.accountId) },
                        onSetDefault = { viewModel.setDefaultAccount(account.accountId) },
                        onAnalyze = { onOpenStorageAnalyzer(account.accountId) },
                        onReconnect = {
                            val recIntent = state.recoveryIntents[account.accountId]
                            if (recIntent != null) {
                                pendingRecoveryAccountId = account.accountId
                                consentLauncher.launch(recIntent)
                            } else {
                                viewModel.startAddAccount()
                            }
                        },
                        onDisconnect = { disconnectTarget = account }
                    )
                }
                item {
                    Button(
                        onClick = { viewModel.startAddAccount() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add another Google account")
                    }
                }
            }
        }
    }

    disconnectTarget?.let { acc ->
        AlertDialog(
            onDismissRequest = { disconnectTarget = null },
            title = { Text("Disconnect ${acc.email}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This invalidates local OAuth tokens and removes indexed metadata for this account from Cloud Gallery. Your files on Google Drive remain untouched.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = clearOfflineOnRemove,
                            onCheckedChange = { clearOfflineOnRemove = it }
                        )
                        Text("Also delete local offline copies & cached thumbnails", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        disconnectTarget = null
                        viewModel.disconnectAccount(acc.accountId, clearOfflineOnRemove)
                    }
                ) {
                    Text("Disconnect", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { disconnectTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AccountDashboardCard(
    account: AccountSummary,
    onSync: () -> Unit,
    onSetDefault: () -> Unit,
    onAnalyze: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(email = account.email, photoUrl = account.photoUrl, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = account.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (account.isDefault) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "Default",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = account.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onSync) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Sync account")
                }
            }

            if (account.syncInProgress) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            StorageQuotaBar(usedBytes = account.usedBytes, totalQuotaBytes = account.totalQuotaBytes)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Indexed: ${account.indexedFileCount} items",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Uploads: ${account.activeUploadCount} • Downloads: ${account.activeDownloadCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (account.lastSyncEpochMs > 0L) {
                Text(
                    text = "Last synced: ${FormatUtils.formatDateTime(account.lastSyncEpochMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (account.authState != AuthState.CONNECTED) {
                Text(
                    text = "${account.authState.label}: ${account.lastError ?: "Reconnect to continue syncing."}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (account.authState != AuthState.CONNECTED) {
                    OutlinedButton(onClick = onReconnect, shape = RoundedCornerShape(6.dp)) {
                        Text("Reconnect")
                    }
                } else if (!account.isDefault) {
                    OutlinedButton(onClick = onSetDefault, shape = RoundedCornerShape(6.dp)) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Set Default")
                    }
                }
                OutlinedButton(onClick = onAnalyze, shape = RoundedCornerShape(6.dp)) {
                    Icon(Icons.Outlined.Analytics, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Breakdown")
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDisconnect) {
                    Text("Disconnect", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
