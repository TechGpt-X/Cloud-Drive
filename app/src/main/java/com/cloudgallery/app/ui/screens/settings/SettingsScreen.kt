package com.cloudgallery.app.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudgallery.app.BuildConfig
import com.cloudgallery.app.data.local.prefs.UserPreferences
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.TransferRepository
import com.cloudgallery.app.domain.model.AccountSummary
import com.cloudgallery.app.domain.model.CacheStats
import com.cloudgallery.app.domain.model.ThemeMode
import com.cloudgallery.app.domain.model.ThumbnailQuality
import com.cloudgallery.app.security.SigningInfoProvider
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class SettingsUiState(
    val prefs: UserPreferences = UserPreferences(),
    val accounts: List<AccountSummary> = emptyList(),
    val cacheStats: CacheStats = CacheStats(0, 0, 0, 0)
)

class SettingsViewModel(
    private val prefsRepo: UserPreferencesRepository,
    private val accountRepository: AccountRepository,
    private val cacheRepository: CacheRepository,
    private val transferRepository: TransferRepository
) : ViewModel() {

    private val cacheStats = MutableStateFlow(CacheStats(0, 0, 0, 0))

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsRepo.preferences,
        accountRepository.observeAccounts(),
        cacheStats
    ) { prefs, accs, stats ->
        SettingsUiState(prefs, accs, stats)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun refreshCacheStats() {
        viewModelScope.launch {
            cacheStats.value = cacheRepository.getCacheStats()
        }
    }

    fun setUnifiedGallery(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setUnifiedGalleryEnabled(enabled)
            if (enabled) {
                prefsRepo.setSelectedAccountId(null)
            }
        }
    }

    fun setDefaultAccount(accountId: String) = viewModelScope.launch {
        accountRepository.setDefaultAccount(accountId)
    }

    fun setGridColumns(cols: Int) = viewModelScope.launch { prefsRepo.setGridColumns(cols) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setThumbnailQuality(quality: ThumbnailQuality) = viewModelScope.launch { prefsRepo.setThumbnailQuality(quality) }
    fun setAutoRefresh(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAutoRefreshOnWifi(enabled)
        if (enabled) transferRepository.schedulePeriodicSync(wifiOnly = true)
    }
    fun setUploadWifiOnly(enabled: Boolean) = viewModelScope.launch { prefsRepo.setUploadWifiOnly(enabled) }
    fun setDownloadWifiOnly(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDownloadWifiOnly(enabled) }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setNotificationsEnabled(enabled) }

    fun clearPreviewCache() = viewModelScope.launch {
        cacheRepository.clearPreviewAndThumbCache()
        cacheStats.value = cacheRepository.getCacheStats()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenAccounts: () -> Unit,
    onOpenOfflineFiles: () -> Unit,
    onOpenStorageAnalyzer: (String?) -> Unit,
    onOpenFreeUpStorage: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPro: () -> Unit,
    onOpenSetupGuide: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val signingInfo = remember { SigningInfoProvider.readAppSigningDetails(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun copyToClipboard(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        scope.launch { snackbarHostState.showSnackbar("Copied $label") }
    }

    fun openExternalUrl(url: String) {
        runCatching { uriHandler.openUri(url) }
            .onFailure { scope.launch { snackbarHostState.showSnackbar("Unable to open link") } }
    }

    var showDefaultAccountDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showThumbQualityDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshCacheStats()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Text(
                        "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item { SectionLabel("Accounts & Gallery") }

            item {
                SettingToggleRow(
                    title = "Show all accounts together",
                    subtitle = "Combine photos and videos from all connected Google accounts into one gallery.",
                    checked = state.prefs.unifiedGalleryEnabled,
                    onCheckedChange = { viewModel.setUnifiedGallery(it) }
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.AccountCircle,
                    title = "Connected Accounts",
                    subtitle = "${state.accounts.size} Google account(s) connected",
                    onClick = onOpenAccounts
                )
            }
            item {
                val defaultAcc = state.accounts.firstOrNull { it.isDefault }?.email ?: "None"
                SettingRow(
                    title = "Default Account",
                    subtitle = defaultAcc,
                    onClick = { if (state.accounts.isNotEmpty()) showDefaultAccountDialog = true }
                )
            }

            item { SectionLabel("Display") }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Grid Columns", style = MaterialTheme.typography.bodyLarge)
                        Text("${state.prefs.gridColumns} columns", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(
                        value = state.prefs.gridColumns.toFloat(),
                        onValueChange = { viewModel.setGridColumns(it.roundToInt()) },
                        valueRange = 2f..5f,
                        steps = 2
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
            item {
                SettingRow(
                    title = "Theme",
                    subtitle = state.prefs.themeMode.label,
                    onClick = { showThemeDialog = true }
                )
            }
            item {
                SettingRow(
                    title = "Thumbnail Quality",
                    subtitle = state.prefs.thumbnailQuality.label,
                    onClick = { showThumbQualityDialog = true }
                )
            }

            item { SectionLabel("Sync & Transfers") }

            item {
                SettingToggleRow(
                    title = "Auto Refresh on Wi-Fi",
                    subtitle = "Periodically sync Drive metadata in the background.",
                    checked = state.prefs.autoRefreshOnWifi,
                    onCheckedChange = { viewModel.setAutoRefresh(it) }
                )
            }
            item {
                SettingToggleRow(
                    title = "Upload on Wi-Fi only",
                    subtitle = "Wait for unmetered Wi-Fi before starting queued uploads.",
                    checked = state.prefs.uploadWifiOnly,
                    onCheckedChange = { viewModel.setUploadWifiOnly(it) }
                )
            }
            item {
                SettingToggleRow(
                    title = "Download on Wi-Fi only",
                    subtitle = "Wait for unmetered Wi-Fi before downloading files.",
                    checked = state.prefs.downloadWifiOnly,
                    onCheckedChange = { viewModel.setDownloadWifiOnly(it) }
                )
            }
            item {
                SettingToggleRow(
                    title = "Transfer & Sync Notifications",
                    subtitle = "Show progress and completion alerts for background jobs.",
                    checked = state.prefs.notificationsEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.setNotificationsEnabled(enabled)
                        if (enabled) {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    }
                )
            }

            item { SectionLabel("Storage & Cache") }

            item {
                SettingRow(
                    icon = Icons.Outlined.CleaningServices,
                    title = "Free Up Device Storage",
                    subtitle = "Back up local media, verify cloud copy, and remove verified local files",
                    onClick = onOpenFreeUpStorage
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.Analytics,
                    title = "Storage Usage & Analyzer",
                    subtitle = "Per-account quota and largest files breakdown",
                    onClick = { onOpenStorageAnalyzer(state.accounts.firstOrNull { it.isDefault }?.accountId) }
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.OfflinePin,
                    title = "Offline Files",
                    subtitle = "${state.cacheStats.offlineFileCount} pinned file(s) (${FormatUtils.formatBytes(state.cacheStats.offlineBytes)})",
                    onClick = onOpenOfflineFiles
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.DeleteSweep,
                    title = "Clear Thumbnail & Preview Cache",
                    subtitle = "Cached previews: ${FormatUtils.formatBytes(state.cacheStats.totalCacheOnlyBytes)} (keeps offline pinned files)",
                    onClick = {
                        viewModel.clearPreviewCache()
                        scope.launch { snackbarHostState.showSnackbar("Cleared thumbnail & preview cache") }
                    }
                )
            }

            item { SectionLabel("Google OAuth, Signing & SHA-1") }

            item {
                val activeSha1 = signingInfo.sha1Fingerprints.firstOrNull() ?: "Unavailable"
                val buildTypeLabel = if (BuildConfig.DEBUG) "Debug" else "Release"
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Active Signed APK Identity ($buildTypeLabel)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Package Name", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(signingInfo.packageName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                            IconButton(onClick = { copyToClipboard("package name", signingInfo.packageName) }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy package name", modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Active Signed SHA-1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(activeSha1, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                            IconButton(onClick = { copyToClipboard("SHA-1", activeSha1) }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy SHA-1", modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            text = "Open-source setup: Sign your APK with your own keystore (or run debug), copy the SHA-1 above, and register it in your Google Cloud project. Tap below for clickable Cloud Console links & SHA-1 commands.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { openExternalUrl("https://console.cloud.google.com/auth/clients") },
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("OAuth Clients", maxLines = 1)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                            OutlinedButton(
                                onClick = { openExternalUrl("https://console.cloud.google.com/apis/library/drive.googleapis.com") },
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Drive API", maxLines = 1)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            item {
                SettingRow(
                    icon = Icons.Outlined.Key,
                    title = "Sign APK, Get SHA-1 & Cloud Setup Links",
                    subtitle = "All clickable Google Cloud pages + instructions on signing APKs and finding SHA-1",
                    onClick = onOpenSetupGuide
                )
            }

            item { SectionLabel("Security, Privacy & Diagnostics") }

            item {
                SettingRow(
                    icon = Icons.Outlined.Lock,
                    title = "Private Local Vault",
                    subtitle = "AES-256 Keystore-encrypted local storage",
                    onClick = onOpenVault
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.Policy,
                    title = "Privacy Policy",
                    subtitle = "Data isolation, permissions, and OAuth scope transparency",
                    onClick = onOpenPrivacyPolicy
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.BugReport,
                    title = "Diagnostics & Export Logs",
                    subtitle = "Tokens and sensitive credentials are automatically redacted",
                    onClick = onOpenDiagnostics
                )
            }

            item { SectionLabel("Cloud Gallery") }

            item {
                SettingRow(
                    icon = Icons.Outlined.StarOutline,
                    title = if (state.prefs.proUnlocked) "Cloud Gallery Pro (Active)" else "Cloud Gallery Pro",
                    subtitle = if (state.prefs.proUnlocked) "One-time upgrade unlocked" else "Optional one-time upgrade",
                    onClick = onOpenPro
                )
            }
            item {
                SettingRow(
                    icon = Icons.Outlined.Info,
                    title = "About Cloud Gallery",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • ${BuildConfig.APPLICATION_ID}",
                    onClick = {}
                )
            }
        }
    }

    if (showDefaultAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDefaultAccountDialog = false },
            title = { Text("Default Google Account") },
            text = {
                Column {
                    state.accounts.forEach { acc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setDefaultAccount(acc.accountId)
                                    showDefaultAccountDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = acc.isDefault, onClick = {
                                viewModel.setDefaultAccount(acc.accountId)
                                showDefaultAccountDialog = false
                            })
                            Spacer(Modifier.width(8.dp))
                            Text(acc.email, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDefaultAccountDialog = false }) { Text("Close") } }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = state.prefs.themeMode == mode, onClick = {
                                viewModel.setThemeMode(mode)
                                showThemeDialog = false
                            })
                            Spacer(Modifier.width(8.dp))
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThemeDialog = false }) { Text("Close") } }
        )
    }

    if (showThumbQualityDialog) {
        AlertDialog(
            onDismissRequest = { showThumbQualityDialog = false },
            title = { Text("Thumbnail Quality") },
            text = {
                Column {
                    ThumbnailQuality.entries.forEach { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setThumbnailQuality(q)
                                    showThumbQualityDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = state.prefs.thumbnailQuality == q, onClick = {
                                viewModel.setThumbnailQuality(q)
                                showThumbQualityDialog = false
                            })
                            Spacer(Modifier.width(8.dp))
                            Text("${q.label} (${q.maxWidthPx}px)", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThumbQualityDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.secondary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}
