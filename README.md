# Cloud Gallery (Cloud Drive)

A local-first, privacy-focused **Android Gallery, Google Drive Client, and Multi-Account Cloud File Manager** built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **WorkManager**, **Coil**, and **Android Media3**.

Cloud Gallery turns Google Drive folders into a fast, native gallery experience while keeping every connected Google account strictly isolated.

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

## Prerequisites & Building From Source

- **JDK**: Java 17 (`Temurin 17` or Android Studio JBR)
- **Android SDK**: `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`
- **Android Studio**: Ladybug or newer (or command-line Gradle wrapper included)

### Clone & Build Debug APK

```bash
git clone https://github.com/TechGpt-X/Cloud-Drive.git
cd Cloud-Drive
```

**Windows (PowerShell):**
```powershell
.\gradlew.bat :app:assembleDebug
```
**macOS / Linux:**
```bash
./gradlew :app:assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### Run Tests & Lint

```powershell
# Unit, Room migration, MockWebServer API/sync, WorkManager, and Compose UI tests
.\gradlew.bat :app:testDebugUnitTest

# Android Lint
.\gradlew.bat :app:lintDebug
```

---

## Google Cloud Console Setup (Required for OAuth Sign-In)

Cloud Gallery ships with **zero hardcoded credentials, API keys, or OAuth client secrets**. Android OAuth authenticates using your app's **Package Name** (`com.cloudgallery.app`) paired with your APK's **SHA-1 signing certificate fingerprint**.

All of the links below are also clickable directly inside the app at **Settings → Sign APK, Get SHA-1 & Cloud Setup Links**.

1. **Create a Google Cloud Project**
   - Open: https://console.cloud.google.com/projectcreate
   - Create a project (for example, `Cloud Gallery`) and keep it selected at the top.

2. **Enable Google Drive API v3**
   - Open: https://console.cloud.google.com/apis/library/drive.googleapis.com
   - Click **Enable**.

3. **Configure OAuth Consent Screen / Branding**
   - Open: https://console.cloud.google.com/auth/branding *(or start at https://console.cloud.google.com/auth/overview)*
   - Set **App name** (`Cloud Gallery`), **User support email**, **Audience** (`External`, or `Internal` for Google Workspace), and **Developer contact email**.

4. **Add Test Users (While in Testing Mode)**
   - Open: https://console.cloud.google.com/auth/audience
   - Under **Test users**, add every Google account email address you want to connect inside Cloud Gallery (up to 100 accounts without full Google verification).

5. **Add Google Drive Scope**
   - Open: https://console.cloud.google.com/auth/scopes
   - Add scope: `https://www.googleapis.com/auth/drive`
   - *(Note: `drive` is a Google Restricted Scope. For personal/testing use, keep the app in **Testing** mode with Test Users added. Public distribution for all Google users requires Google OAuth App Verification.)*

6. **Create the Android OAuth Client**
   - Open: https://console.cloud.google.com/auth/clients *(classic view: https://console.cloud.google.com/apis/credentials)*
   - Click **Create Client** → **Application type: Android**.
   - **Package name**: `com.cloudgallery.app`
   - **SHA-1 certificate fingerprint**: paste your APK's SHA-1 (see below).

---

## Release APK Signing & SHA-1 Explained

### Prebuilt Signed Release APK Identity (`v1.0.0`)
If you install the prebuilt `app-release.apk` attached on GitHub Releases:
- **Package Name (`applicationId`)**: `com.cloudgallery.app`
- **Release SHA-1**: `18:35:10:4A:81:BE:8E:50:66:1E:EE:4F:5B:BC:EE:AB:82:0F:35:F6`
- **Release SHA-256**: `5B:16:9A:74:46:54:A6:A9:44:F8:30:4B:50:26:1F:DB:6B:99:E5:15:33:8B:C1:D2:E5:37:61:AA:E9:66:D7:25`

> **Important Note About SHA-1 & Prebuilt APKs vs. Building From Source:**
> - **Is SHA-1 public/shareable?** **Yes.** SHA-1 is a public certificate fingerprint hash—never a secret. **Never** share or commit your `.jks`/`.keystore` file or keystore passwords (`.gitignore` excludes them automatically).
> - **Why can't two different Google Cloud projects register the exact same `(Package Name + SHA-1)`?** Google enforces global uniqueness for `(package_name, SHA-1)` across all Google Cloud & Firebase projects.
> - Therefore:
>   - **If you build from source (or re-sign the APK with your own `.jks` keystore)**: your APK gets **your own unique SHA-1**, which the app displays automatically inside **Settings → Google OAuth, Signing & SHA-1** so you can register it in your own Google Cloud Console.
>   - **If you install the prebuilt Release APK without re-signing**: its OAuth client belongs to the release publisher's Google Cloud project (or re-sign it with your own keystore if you want to link it to your own Cloud Console).

---

### How to Sign Your Own Release APK

1. **Generate a private `.jks` keystore outside the repository** (keep this file & password backed up safely—never commit to Git):
   ```powershell
   keytool -genkeypair -v -keystore "C:\path\outside\repo\cloud-gallery-release.jks" -storetype JKS -keyalg RSA -keysize 2048 -validity 10000 -alias cloudgallery
   ```
   *(Or in Android Studio: **Build → Generate Signed Bundle / APK → APK → Create new...**)*

2. **Set signing environment variables (or local `~/.gradle/gradle.properties`) and build:**
   ```powershell
   $env:CLOUD_GALLERY_RELEASE_STORE_FILE = "C:\path\outside\repo\cloud-gallery-release.jks"
   $env:CLOUD_GALLERY_RELEASE_STORE_PASSWORD = "<your-store-password>"
   $env:CLOUD_GALLERY_RELEASE_KEY_ALIAS = "cloudgallery"
   $env:CLOUD_GALLERY_RELEASE_KEY_PASSWORD = "<your-key-password>"

   .\gradlew.bat :app:assembleRelease
   ```
   Signed output: `app/build/outputs/apk/release/app-release.apk` (R8-minified & resource-shrunk).

---

### 5 Ways to Get Your SHA-1 Fingerprint

1. **Right Inside Cloud Gallery (Easiest)**:
   Install your signed Debug or Release APK, then open **Settings → Google OAuth, Signing & SHA-1** (or **Accounts → ?**). The app reads the active APK's live certificate at runtime and displays **Package Name**, **Build Type (`Debug` / `Release`)**, **SHA-1**, and **SHA-256** with 1-tap Copy buttons.
2. **Release Keystore (`keytool`)**:
   ```powershell
   keytool -list -v -keystore "C:\path\to\cloud-gallery-release.jks" -alias cloudgallery
   ```
3. **Debug Keystore (`keytool`)**:
   ```powershell
   # Windows PowerShell
   keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android

   # macOS / Linux
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
4. **Directly From Any Signed `.apk` (`apksigner`)**:
   ```powershell
   apksigner verify --print-certs app-release.apk
   ```
5. **Android Studio & Google Play Console**:
   - **Android Studio**: Gradle pane → `Tasks → android → signingReport`
   - **Google Play Console** (if publishing `.aab` with Play App Signing): **Release → Setup → App integrity → App signing key certificate**

---

## Documentation

- [Google Cloud Console Setup Guide](docs/GOOGLE_CLOUD_CONSOLE_SETUP.md)
- [Privacy Policy](docs/PRIVACY_POLICY.md)
- [Release Checklist](docs/RELEASE_CHECKLIST.md)
