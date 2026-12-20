package com.cloudgallery.app.ui.screens.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.cloudgallery.app.data.local.db.entity.VaultItemEntity
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.data.repository.AccountRepository
import com.cloudgallery.app.data.repository.BillingRepository
import com.cloudgallery.app.data.repository.CacheRepository
import com.cloudgallery.app.data.repository.FileRepository
import com.cloudgallery.app.data.repository.VaultRepository
import com.cloudgallery.app.domain.model.FileCategory
import com.cloudgallery.app.domain.model.FileItem
import com.cloudgallery.app.ui.components.EmptyStateView
import com.cloudgallery.app.ui.components.FileCategoryIcon
import com.cloudgallery.app.ui.components.StorageQuotaBar
import com.cloudgallery.app.util.FormatUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineFilesScreen(
    fileRepository: FileRepository,
    cacheRepository: CacheRepository,
    onBack: () -> Unit,
    onOpenItem: (FileItem) -> Unit
) {
    val offlineItems by fileRepository.observeOfflinePinned(null).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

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
                title = { Text("Offline Files", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (offlineItems.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.OfflinePin,
                title = "No offline files pinned",
                description = "Use 'Keep offline in app' from any file's menu to store full copies separately from preview cache.",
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
                items(offlineItems, key = { "${it.accountId}_${it.driveFileId}" }) { item ->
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
                                "${FormatUtils.formatBytes(item.offlineSizeBytes)} • ${item.accountEmail}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    cacheRepository.unpinOffline(item)
                                    snackbarHostState.showSnackbar("Removed offline copy of ${item.name}")
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove offline copy")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerScreen(
    initialAccountId: String?,
    accountRepository: AccountRepository,
    fileRepository: FileRepository,
    onBack: () -> Unit,
    onOpenItem: (FileItem) -> Unit
) {
    val accounts by accountRepository.observeAccounts().collectAsState(initial = emptyList())
    val selected = accounts.firstOrNull { it.accountId == initialAccountId } ?: accounts.firstOrNull()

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
                title = { Text("Storage Analyzer", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        if (selected == null) {
            EmptyStateView(
                icon = Icons.Outlined.SdStorage,
                title = "No Google account connected",
                description = "Connect a Google account to inspect quota usage and largest files.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            val breakdown by fileRepository.observeStorageBreakdown(
                accountId = selected.accountId,
                accountEmail = selected.email,
                totalQuotaBytes = selected.totalQuotaBytes,
                usedBytes = selected.usedBytes
            ).collectAsState(initial = null)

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
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(selected.email, style = MaterialTheme.typography.titleMedium)
                            StorageQuotaBar(selected.usedBytes, selected.totalQuotaBytes)
                        }
                    }
                }

                breakdown?.let { bd ->
                    item {
                        Text("Indexed Size by Category", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    val totalIndexed = bd.categorySizes.values.sum().coerceAtLeast(1L)
                    items(bd.categorySizes.entries.sortedByDescending { it.value }.toList()) { (cat, size) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cat.label, style = MaterialTheme.typography.bodyMedium)
                                Text(FormatUtils.formatBytes(size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(
                                progress = { (size.toFloat() / totalIndexed.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Largest Files in This Account", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    items(bd.largestFiles, key = { "${it.accountId}_${it.driveFileId}" }) { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenItem(file) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileCategoryIcon(category = file.category, isPdf = file.isPdf)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.parentFolderName ?: "My Drive", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(FormatUtils.formatBytes(file.sizeBytes), style = MaterialTheme.typography.labelMedium)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateVaultScreen(
    vaultRepository: VaultRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val items by vaultRepository.observeVaultItems().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val canUseBiometrics = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    var unlocked by remember { mutableStateOf(!canUseBiometrics) }

    fun triggerBiometricUnlock() {
        val activity = context as? FragmentActivity
        if (activity == null) {
            unlocked = true
            return
        }
        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    scope.launch { snackbarHostState.showSnackbar(errString.toString()) }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Vault")
            .setSubtitle("Verify your identity to access Keystore-encrypted local files")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) {
        if (canUseBiometrics && !unlocked) {
            triggerBiometricUnlock()
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = vaultRepository.importIntoVault(uri)
                snackbarHostState.showSnackbar(
                    res.fold(onSuccess = { "Encrypted & added ${it.originalName}" }, onFailure = { "Import failed: ${it.message}" })
                )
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
                title = { Text("Private Vault", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (unlocked) {
                        IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Outlined.Add, contentDescription = "Import file to vault")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (!unlocked) {
            EmptyStateView(
                icon = Icons.Outlined.Lock,
                title = "Private Vault Locked",
                description = "Authenticate with biometrics or your device PIN/pattern to decrypt and view private local files.",
                actionLabel = "Unlock Vault",
                onAction = { triggerBiometricUnlock() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else if (items.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.LockOpen,
                title = "Private Vault is empty",
                description = "Import local files to encrypt them with AES-256-GCM using Android Keystore.",
                actionLabel = "Import Local File",
                onAction = { picker.launch(arrayOf("*/*")) },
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
                items(items, key = { it.vaultId }) { item: VaultItemEntity ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    vaultRepository.decryptToTempFile(item).onSuccess { file ->
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(uri, item.mimeType)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching { context.startActivity(Intent.createChooser(viewIntent, "Open decrypted file")) }
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FileCategoryIcon(category = FileCategory.classify(item.mimeType, item.originalName))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.originalName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatBytes(item.sizeBytes)} • AES-256-GCM encrypted",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { scope.launch { vaultRepository.deleteVaultItem(item) } }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete from vault")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProUpgradeScreen(
    prefsRepo: UserPreferencesRepository,
    billingRepository: BillingRepository,
    onBack: () -> Unit
) {
    val prefs by prefsRepo.preferences.collectAsState(initial = com.cloudgallery.app.data.local.prefs.UserPreferences())
    val billingState by billingRepository.state.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        billingRepository.connectAndQuery()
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
                title = { Text("Cloud Gallery Pro", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.StarOutline, contentDescription = null)
                        Text(
                            text = if (prefs.proUnlocked) "Cloud Gallery Pro is Unlocked" else "Optional One-Time Pro Unlock",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "Core gallery browsing, multi-account Google Drive sync, uploads, downloads, search, and Free Up Device Storage remain 100% available in the free version.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Text("Included Pro enhancements:", style = MaterialTheme.typography.labelMedium)
                    Text("• Custom grid & visual density tuning", style = MaterialTheme.typography.bodySmall)
                    Text("• Smart Wi-Fi background backup automation", style = MaterialTheme.typography.bodySmall)
                    Text("• Enhanced duplicate & storage deep insights", style = MaterialTheme.typography.bodySmall)
                    Text("• Advanced album rules & organization tools", style = MaterialTheme.typography.bodySmall)
                }
            }

            Text(
                text = billingState.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!prefs.proUnlocked) {
                Button(
                    onClick = {
                        val activity = context as? Activity
                        val launched = activity != null && billingRepository.launchPurchaseFlow(activity)
                        if (!launched) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Play Billing product is only active when installed via Google Play.")
                            }
                        }
                    },
                    enabled = billingState.isPlayBillingAvailable,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = billingState.formattedPrice?.let { "Unlock Pro ($it)" }
                            ?: "Google Play Billing Not Active in Local Build"
                    )
                }
            }
        }
    }
}
