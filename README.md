# Cloud Gallery (Cloud Drive)

A local-first, privacy-focused **Android Gallery, Google Drive Client, and Multi-Account Cloud File Manager** built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **WorkManager**, **Coil**, and **Android Media3**.

Cloud Gallery turns Google Drive folders into a fast, native gallery experience while keeping every connected Google account strictly isolated.

> **Source-First Security Model (No Prebuilt APK Attached):**  
> Google Cloud enforces global uniqueness on `(Package Name + SHA-1)`. To protect user privacy and ensure **you** own your Google Cloud project, OAuth client, and signing certificate, Cloud Gallery is distributed as **open source**. Inspect or audit the code (yourself or with your AI coding agent), build & sign your own APK, get **your** unique SHA-1, and connect your own Google Cloud Console.

---

## Quick Start (Choose Either Path)

- **Path A — Use Your AI Agent (Recommended & Fastest):** Clone the repo, paste the prompt below to your AI agent to audit security, run tests, build your APK, and output your unique **SHA-1 + Package Name**.
- **Path B — Build Yourself Manually:** Use Android Studio (no terminal required) or Gradle commands below, copy your **SHA-1** from the app's **Settings** (or `keytool`), and open the direct Google Cloud links in Step 5.

---

### Step 1 — Clone the Repository

```bash
git clone https://github.com/TechGpt-X/Cloud-Drive.git
cd Cloud-Drive
```

### Step 2 — Path A: Give Source to Your AI Agent (Security Audit + Build + SHA-1)

Before installing any open-source app with Google Drive access, pass this folder to your AI coding agent (Antigravity, Claude Code, Codex, Cursor, Gemini CLI, etc.) with this prompt:

```text
Inspect this entire Android codebase (Cloud Gallery / Cloud Drive) for any security, privacy, or data-loss issues—especially OAuth token handling, LogSanitizer redaction, Android Keystore encryption, ZipSafety path traversal, FileProvider exposure, strict multi-account isolation, and Free Up Device Storage backup verification before local deletion.

After verifying the security checks:
1. Run `./gradlew :app:testDebugUnitTest :app:lintDebug` and report the results.
2. Build a signed Debug or Release APK for me (or guide me to sign with my private `.jks` keystore).
3. Extract and display the built APK's exact Package Name and SHA-1 fingerprint.
4. Give me the direct Google Cloud Console links and step-by-step instructions to register my SHA-1 and test Gmail account so I can sign in.
```

---

### Step 3 — Path B: Build & Sign Yourself (Android Studio or Terminal)

**Prerequisites:** Android Studio Ladybug+ (includes JDK & Android SDK), **or** JDK 17 + Android SDK 35 (`minSdk = 26`, `targetSdk = 35`).

#### Option 1: Build in Android Studio (No Terminal Needed)
1. Open the cloned `Cloud-Drive` folder in **Android Studio** and let Gradle sync finish.
2. **For Debug APK (quickest):** Click **Build → Build Bundle(s) / APK(s) → Build APK(s)** → output at `app/build/outputs/apk/debug/app-debug.apk`.
3. **For Signed Release APK:** Click **Build → Generate Signed Bundle / APK → APK → Next → Create new...** → save your `.jks` keystore **outside** the repo → select **release** → **Create** → install the generated `app-release.apk`.

#### Option 2: Build Debug APK via Terminal (Fastest CLI)

- **Windows (PowerShell):**
  ```powershell
  .\gradlew.bat :app:assembleDebug
  ```
- **macOS / Linux:**
  ```bash
  ./gradlew :app:assembleDebug
  ```
- Output APK: `app/build/outputs/apk/debug/app-debug.apk`

#### Option 3: Build Signed Release APK via Terminal (R8 Minified)

1. Generate your own private `.jks` keystore **outside** the repository (never commit `.jks` files or passwords to Git):
   ```bash
   keytool -genkeypair -v -keystore ../cloud-gallery-release.jks -storetype JKS -keyalg RSA -keysize 2048 -validity 10000 -alias cloudgallery
   ```
   *(Or in Android Studio: **Build → Generate Signed Bundle / APK → APK → Create new...**)*

2. Export signing variables for your current terminal session and build:
   - **Windows (PowerShell):**
     ```powershell
     $env:CLOUD_GALLERY_RELEASE_STORE_FILE = "C:\path\outside\repo\cloud-gallery-release.jks"
     $env:CLOUD_GALLERY_RELEASE_STORE_PASSWORD = "<your-store-password>"
     $env:CLOUD_GALLERY_RELEASE_KEY_ALIAS = "cloudgallery"
     $env:CLOUD_GALLERY_RELEASE_KEY_PASSWORD = "<your-key-password>"

     .\gradlew.bat :app:assembleRelease
     ```
   - **macOS / Linux:**
     ```bash
     export CLOUD_GALLERY_RELEASE_STORE_FILE="/path/outside/repo/cloud-gallery-release.jks"
     export CLOUD_GALLERY_RELEASE_STORE_PASSWORD="<your-store-password>"
     export CLOUD_GALLERY_RELEASE_KEY_ALIAS="cloudgallery"
     export CLOUD_GALLERY_RELEASE_KEY_PASSWORD="<your-key-password>"

     ./gradlew :app:assembleRelease
     ```
- Output APK: `app/build/outputs/apk/release/app-release.apk`

#### Run Unit Tests & Android Lint

```bash
# Windows: .\gradlew.bat :app:testDebugUnitTest :app:lintDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

---

### Step 4 — Get Your APK's SHA-1 Fingerprint

Use any of these 5 methods to copy **your** build's SHA-1 fingerprint (SHA-1 is a public certificate hash; keep your `.jks` keystore and passwords private):

1. **Right Inside Cloud Gallery (Easiest)**:
   Install your built APK on your phone and open **Settings → Google OAuth, Signing & SHA-1** (or **Accounts → ?**). The app automatically detects and displays the active APK's **Package Name**, **Build Type (`Debug`/`Release`)**, **SHA-1**, and **SHA-256** with 1-tap Copy buttons and clickable Google Cloud links.
2. **Directly From Any Signed APK (`apksigner`)**:
   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
3. **From Your Debug Keystore (`keytool`)**:
   ```bash
   # Windows PowerShell:
   keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android

   # macOS / Linux:
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
4. **From Your Release Keystore (`keytool`)**:
   ```bash
   keytool -list -v -keystore /path/to/cloud-gallery-release.jks -alias cloudgallery
   ```
5. **Android Studio**:
   Open **Gradle → Tasks → android → signingReport** (or **Google Play Console → Release → Setup → App integrity** if distributing via Play App Signing).

---

### Step 5 — Google Cloud Console Setup (Direct Clickable Links)

Open these pages in order using your own Google account to enable Drive access for **your** built APK:

1. **Create a Google Cloud Project**  
   Link: https://console.cloud.google.com/projectcreate  
   Create a project (e.g., `Cloud Gallery`) and keep it selected in the top dropdown.

2. **Enable Google Drive API v3**  
   Link: https://console.cloud.google.com/apis/library/drive.googleapis.com  
   Click **Enable**.

3. **Initialize Google Auth Platform & Branding (OAuth Consent Screen)**  
   Start / Overview: https://console.cloud.google.com/auth/overview  
   Branding: https://console.cloud.google.com/auth/branding  
   - Set **App name** (`Cloud Gallery`), **User support email**, **Audience** (`External`, or `Internal` for Google Workspace), and **Developer contact email**.

4. **Add Your Gmail(s) as Test Users**  
   Link: https://console.cloud.google.com/auth/audience  
   Keep Publishing Status in **Testing** mode and click **+ Add users** to add every Google account email you plan to connect inside the app (up to 100 accounts without full Google verification).

5. **Add the Google Drive Scope**  
   Link: https://console.cloud.google.com/auth/scopes  
   Click **Add or remove scopes** and add `https://www.googleapis.com/auth/drive` → **Update** → **Save**.  
   *(Note: `drive` is a Google Restricted Scope. Stay in Testing mode for personal/self-hosted use; public distribution beyond Test Users requires Google OAuth App Verification.)*

6. **Create the Android OAuth Client (Package Name + Your SHA-1)**  
   Link: https://console.cloud.google.com/auth/clients *(classic fallback: https://console.cloud.google.com/apis/credentials)*  
   - Click **+ Create Client** → **Application type: Android**.
   - **Package name**: `com.cloudgallery.app` *(or your custom `applicationId` if you modified `app/build.gradle.kts`)*.
   - **SHA-1 certificate fingerprint**: paste **your** SHA-1 from Step 4.
   - Click **Create**.

### Step 6 — Install & Sign In
1. Install your built APK on your Android phone (`app-debug.apk` or `app-release.apk`).
2. Wait **1–2 minutes** after creating the OAuth client for Google's servers to propagate.
3. Open **Cloud Gallery → Accounts → +**, select your Test User Gmail, tap **Continue → Allow**, and your Google Drive syncs immediately!  
   *(Tip: All of these Cloud Console links and your APK's live SHA-1 are also clickable directly inside the app under **Settings → Sign APK, Get SHA-1 & Cloud Setup Links**.)*

---

## Key Features

### Gallery, Media Viewers & Organization
- **Five Primary Navigation Sections**: `Photos`, `Albums`, `Files`, `Accounts`, and `Settings`.
- **Photos Timeline**: Chronological month/year groupings, adaptive `2–5` column square thumbnail grid, pull-to-refresh, `All Photos | Videos | Favourites` filters, and sorting (`Newest`, `Oldest`, `Name A–Z`, `Name Z–A`, `Largest`, `Smallest`).
- **On-Demand Authenticated Thumbnail Pipeline**: Custom Coil `DriveThumbnailFetcher` serves cached thumbnails, Drive `thumbnailLink` previews, or bounded/video-frame fallbacks without downloading full multi-megabyte originals to render the grid.
- **Full-Screen Photo Viewer**: Horizontal swipe pager, pinch-to-zoom, double-tap zoom (`1x ↔ 2.5x`), on-demand full-resolution loading, file info sheet, download, share, move, copy, favourite, and open original.
- **Android Media3 Video Player**: Authenticated HTTP byte-range streaming (`OkHttpDataSource`) with seek bar, duration, resolution metadata, landscape fullscreen toggle, and offline fallback.
- **PDF, Document, APK & Archive Previews**:
  - Multi-page zoomable PDF viewer using native `PdfRenderer`.
  - Automatic Google Docs / Sheets / Slides export to PDF for preview and sharing.
  - Monospace text/code/CSV previewer.
  - APK metadata inspector (`PackageManager.getPackageArchiveInfo` displaying package name, version, size, app icon, download & share — **never** auto-installs).
  - Path-traversal-safe ZIP archive inspector (`ZipSafety`).
- **Smart & Custom Albums**: 10 automatic virtual albums (`All Photos`, `Videos`, `Screenshots`, `Camera`, `Downloads`, `Documents`, `APKs`, `Favourites`, `Recently Added`, `Large Files`) plus custom virtual albums.

### Multi-Account Isolation & Unified Gallery
- **Unified Gallery OFF by Default**: Controlled by `"Show all accounts together"` in Settings (`UserPreferencesRepository`). When OFF, only the selected account's media is displayed; when ON, images and videos from all connected accounts merge into one chronological timeline with account filtering (`All Accounts` or individual account).
- **Strict Account Identity**: Every indexed file is keyed by composite Room primary key `(accountId, driveFileId)`. Every upload, download, rename, move, copy, trash, restore, and stream strictly authenticates using that file's originating Google account.
- **Independent Account Sync**: Uses Drive API v3 `files.list` pagination and `changes.list` incremental tracking per account (`AccountSyncStateEntity`). An expired token (`401`) or network failure on one account never breaks other connected accounts.

### File Manager, Background Transfers & Storage Cleanup
- **Complete Google Drive File Operations**: Create folder, rename, cut/copy/paste clipboard, move, trash, restore from trash, permanent delete, multi-select, select all, share via `FileProvider`, Photo Picker uploads, and Storage Access Framework (SAF) file & recursive folder uploads.
- **WorkManager Background Uploads & Downloads**:
  - Resumable chunked Drive uploads (`uploadType=resumable`) with pre-upload duplicate detection (`md5Checksum` or `name + size`).
  - Byte-range resumable downloads (`Range: bytes=...`) with foreground progress notifications, pause/resume/cancel/retry, and saving to `MediaStore.Downloads` or app offline storage.
- **Free Up Device Storage (Verification-First Cleanup)**:
  - Scans eligible local media using scoped Android permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`).
  - Computes local MD5 + SHA-256, uploads to Drive, verifies remote metadata (`trashed == false`, matching size & MD5), and performs a mandatory HTTP `Range: bytes=0-1023` **retrievability probe**.
  - Local originals are **never** eligible for OS-confirmed deletion (`MediaStore.createDeleteRequest`) unless server verification succeeds.
- **Duplicate Finder & Storage Analyzer**: Separates verified content matches (`md5Checksum + sizeBytes`) from name/size lookalikes; never auto-deletes. Displays real per-account Google Drive storage quotas without combining quotas or claiming unlimited storage.
- **Security & Privacy**: Android Keystore AES-256-GCM **Private Local Vault** (biometric/device-credential gated), strict HTTPS (`network_security_config.xml`), automatic OAuth token/header redaction in `DiagnosticLogger`, and redacted log export.

---

## Tech Stack & Project Structure

| Layer | Technologies |
| --- | --- |
| UI | Jetpack Compose, Material 3, Navigation Compose |
| Architecture | MVVM + Clean Repository Pattern + Manual DI (`AppContainer`) |
| Persistence | Room (`version = 2` with tested `MIGRATION_1_2`), DataStore Preferences |
| Networking & Auth | OkHttp 4, Google Drive REST API v3, Play Services Auth (`GoogleSignIn` / `GoogleAuthUtil`) |
| Media & Background | Coil 2, Android Media3 (`ExoPlayer`), WorkManager (`CoroutineWorker` + `ForegroundInfo`) |
| Security | `AndroidKeyStore` AES-256-GCM, `FileProvider`, `ZipSafety`, `LogSanitizer`, `BiometricPrompt` |

```text
app/src/main/java/com/cloudgallery/app/
├── data/
│   ├── local/db/          # Room database, entities, DAOs, MIGRATION_1_2
│   ├── local/prefs/         # DataStore UserPreferences (unifiedGalleryEnabled = false default)
│   ├── remote/              # GoogleAuthManager & OkHttp Drive v3 REST client
│   └── repository/          # Sync, Files, Transfers, Cleanup, Cache, Vault, Billing, Coil fetcher
├── di/                      # AppContainer manual dependency injection
├── domain/model/            # FileCategory classifier, SortOrder, VirtualAlbumType, domain models
├── security/                # KeystoreCryptoManager, LogSanitizer, DiagnosticLogger, ZipSafety, SigningInfoProvider
├── worker/                  # UploadWorker, DownloadWorker, SyncWorker, NotificationHelper
└── ui/                      # Theme, reusable components, NavHost, and all feature screens
```

---

## Documentation

- [Google Cloud Console Setup Guide](docs/GOOGLE_CLOUD_CONSOLE_SETUP.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Release Checklist](docs/RELEASE_CHECKLIST.md)
