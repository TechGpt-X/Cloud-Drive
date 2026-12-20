package com.cloudgallery.app.ui.screens.accounts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cloudgallery.app.BuildConfig
import com.cloudgallery.app.data.remote.GoogleAuthManager
import com.cloudgallery.app.security.SigningInfoProvider
import kotlinx.coroutines.launch

private data class ConsoleSetupStep(
    val title: String,
    val description: String,
    val urlLabel: String?,
    val url: String?
)

private data class CommandGuideItem(
    val title: String,
    val explanation: String,
    val copyableCommand: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudConsoleGuideScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val signingInfo = remember { SigningInfoProvider.readAppSigningDetails(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val buildLabel = if (BuildConfig.DEBUG) "Debug Build" else "Release Build"

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        scope.launch { snackbarHostState.showSnackbar("Copied $label") }
    }

    fun openUrl(url: String) {
        runCatching { uriHandler.openUri(url) }
            .onFailure {
                scope.launch { snackbarHostState.showSnackbar("Could not open browser for $url") }
            }
    }

    val consoleSteps = remember(signingInfo.packageName) {
        listOf(
            ConsoleSetupStep(
                title = "1. Create a Google Cloud Project",
                description = "Create a new project (e.g., Cloud Gallery) and keep it selected at the top bar.",
                urlLabel = "Open Project Creation",
                url = "https://console.cloud.google.com/projectcreate"
            ),
            ConsoleSetupStep(
                title = "2. Enable Google Drive API v3",
                description = "Open the Google Drive API library page for your project and click Enable.",
                urlLabel = "Enable Drive API",
                url = "https://console.cloud.google.com/apis/library/drive.googleapis.com"
            ),
            ConsoleSetupStep(
                title = "3. Initialize Google Auth Platform & Branding",
                description = "Set App name to 'Cloud Gallery', choose External audience (or Internal for Workspace), and enter your support & developer contact email.",
                urlLabel = "Open Branding",
                url = "https://console.cloud.google.com/auth/branding"
            ),
            ConsoleSetupStep(
                title = "4. Add Test Users (Testing Mode)",
                description = "While Publishing Status is 'Testing', add every Google email address you plan to connect under Test users (up to 100 test accounts).",
                urlLabel = "Open Audience & Test Users",
                url = "https://console.cloud.google.com/auth/audience"
            ),
            ConsoleSetupStep(
                title = "5. Add Google Drive OAuth Scope",
                description = "Add '${GoogleAuthManager.DRIVE_SCOPE}' under Data Access / Scopes. Public production distribution outside Testing mode requires Google OAuth verification.",
                urlLabel = "Open Scopes",
                url = "https://console.cloud.google.com/auth/scopes"
            ),
            ConsoleSetupStep(
                title = "6. Create Android OAuth Client (Package Name + SHA-1)",
                description = "Choose Application type: Android. Enter Package name '${signingInfo.packageName}' and paste the active SHA-1 fingerprint above. Create separate clients for Debug SHA-1 and Release SHA-1.",
                urlLabel = "Open Clients",
                url = "https://console.cloud.google.com/auth/clients"
            ),
            ConsoleSetupStep(
                title = "7. Classic Credentials Fallback",
                description = "If your Cloud Console project shows the classic menu instead of Google Auth Platform, manage OAuth 2.0 Client IDs here.",
                urlLabel = "Open API Credentials",
                url = "https://console.cloud.google.com/apis/credentials"
            ),
            ConsoleSetupStep(
                title = "8. Google Play App Signing SHA-1 (Play Store Releases)",
                description = "If you distribute an AAB via Google Play, Google re-signs your app. Copy the App signing key certificate SHA-1 from Play Console -> Release -> Setup -> App integrity and add it to Clients.",
                urlLabel = "Open Play Console",
                url = "https://play.google.com/console"
            )
        )
    }

    val signingAndSha1Guide = remember {
        listOf(
            CommandGuideItem(
                title = "Open-Source Self-Hosting Notice",
                explanation = "Cloud Gallery ships without hardcoded API secrets or private signing keys. Anyone building or forking this open-source project must register their own Google Cloud project and their own Debug / Release SHA-1 fingerprint."
            ),
            CommandGuideItem(
                title = "How to Create & Sign a Release APK",
                explanation = "Option A (Android Studio): Build -> Generate Signed Bundle / APK -> APK -> Create new .jks keystore.\nOption B (CLI): Generate a private .jks keystore outside the Git repository, set CLOUD_GALLERY_RELEASE_STORE_FILE, CLOUD_GALLERY_RELEASE_STORE_PASSWORD, CLOUD_GALLERY_RELEASE_KEY_ALIAS, and CLOUD_GALLERY_RELEASE_KEY_PASSWORD in your shell or local user gradle.properties, then run ':app:assembleRelease'.",
                copyableCommand = "keytool -genkey -v -keystore cloud-gallery-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias cloudgallery"
            ),
            CommandGuideItem(
                title = "Where to Get SHA-1 #1 — Right Inside This App",
                explanation = "Build and install your signed Debug or Release APK, then open Settings -> Google OAuth, SHA-1 & Signing Guide. The card at the top automatically reads the active APK's live Package Name and SHA-1."
            ),
            CommandGuideItem(
                title = "Where to Get SHA-1 #2 — Terminal (Release Keystore)",
                explanation = "Run keytool against your .jks release keystore and copy the 'SHA1:' line into Google Cloud Console -> Clients.",
                copyableCommand = "keytool -list -v -keystore cloud-gallery-release.jks -alias cloudgallery"
            ),
            CommandGuideItem(
                title = "Where to Get SHA-1 #3 — Terminal (Debug Keystore)",
                explanation = "Run keytool on Android's default debug keystore (default password: android).",
                copyableCommand = "keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android"
            ),
            CommandGuideItem(
                title = "Where to Get SHA-1 #4 — Directly From Any Signed APK",
                explanation = "Use Android SDK's apksigner tool to inspect the exact SHA-1 embedded in an existing APK file.",
                copyableCommand = "apksigner verify --print-certs app-release.apk"
            ),
            CommandGuideItem(
                title = "Where to Get SHA-1 #5 — Android Studio signingReport & Play Console",
                explanation = "In Android Studio open Gradle -> Tasks -> android -> signingReport to print all variant SHA-1s, or check Play Console -> App integrity for Play App Signing SHA-1."
            )
        )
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
                title = { Text("OAuth, SHA-1 & Signing Guide", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Installed APK Signing Identity",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = buildLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Package Name", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(signingInfo.packageName, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                            }
                            IconButton(onClick = { copyText("package name", signingInfo.packageName) }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy package name", modifier = Modifier.size(18.dp))
                            }
                        }

                        signingInfo.sha1Fingerprints.forEachIndexed { idx, sha1 ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Active Signed SHA-1 #${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(sha1, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                                IconButton(onClick = { copyText("SHA-1", sha1) }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy SHA-1", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        signingInfo.sha256Fingerprints.forEachIndexed { idx, sha256 ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Active Signed SHA-256 #${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(sha256, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                                IconButton(onClick = { copyText("SHA-256", sha256) }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy SHA-256", modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        Text(
                            "This card automatically reflects whichever Debug or signed Release APK is installed on the device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Text(
                    "Google Cloud Console Pages (Tap to Open)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            items(consoleSteps) { step ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(step.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(step.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!step.url.isNullOrBlank() && !step.urlLabel.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { openUrl(step.url) },
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(step.urlLabel, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Text(
                                text = step.url,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outline)
                Text(
                    "Sign Release APK & Find SHA-1 (Open-Source Guide)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            items(signingAndSha1Guide) { item ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(item.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!item.copyableCommand.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.copyableCommand,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { copyText("command", item.copyableCommand) }) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy command", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
