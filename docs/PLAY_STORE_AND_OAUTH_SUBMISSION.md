# Play Store & Google OAuth Production Submission Guide

Use these prepared values when submitting **Cloud Gallery** (`com.cloudgallery.app`) for **Google OAuth Production Verification** and **Google Play Console**.

---

## 1. Public URLs (Hosted via GitHub Pages `/docs`)
- **App Homepage**: `https://techgpt-x.github.io/Cloud-Drive/`
- **Privacy Policy**: `https://techgpt-x.github.io/Cloud-Drive/privacy.html`
- **Terms of Use**: `https://techgpt-x.github.io/Cloud-Drive/terms.html`

---

## 2. Google OAuth Verification — Scope Justification (`https://www.googleapis.com/auth/drive`)
> **Copy-paste for Google Cloud Verification Center:**  
> Cloud Gallery is a Google Drive-powered Android photo gallery and cloud file manager. Users already store thousands of photos, videos, PDFs, APKs, and documents across existing Google Drive folders. `https://www.googleapis.com/auth/drive` is required so users can (1) index and display chronological photo/video thumbnail grids across their existing Drive hierarchy without downloading full originals, (2) browse Drive folders, search across files, and play videos via authenticated HTTP byte-range streaming, (3) perform user-requested file management (create folder, rename, move, copy, star/favourite, trash, restore, permanent delete, upload, and download), and (4) verify cloud backup integrity (metadata, checksum, and byte-range retrievability) before allowing local device storage cleanup. All processing occurs strictly locally on the user's Android device with no intermediate backend server.

---

## 3. OAuth Verification Demo Video Checklist (Record ~60s on Phone)
1. Show app launch (`Cloud Gallery`) and tap **Accounts → +** (`Google Sign-In` consent screen visibly showing your OAuth client & `drive` scope).
2. Show **Photos** grid loading Drive image/video thumbnails and **PhotoViewer** / **VideoPlayer**.
3. Show **Files** tab browsing a folder, creating/renaming/moving a file, and uploading a file.
4. Show **Free Up Device Storage** verifying a backup.

---

## 4. Google Play Console — Data Safety Answers
- **Does your app collect or share any of the required user data types?**
  - **No user data is collected by or transmitted to any developer backend server.** All Google Drive metadata, OAuth tokens, and cached thumbnails stay strictly on the user's device and communicate directly with Google APIs over HTTPS.
- **Is all user data encrypted in transit?** **Yes** (`network_security_config.xml` enforces `cleartextTrafficPermitted="false"`).
- **Can users request data deletion?** **Yes** — disconnecting an account inside **Accounts → Disconnect** deletes local metadata/tokens, and files remain under user control in Google Drive.

---

## 5. Google Play Console — App Listing Copy
- **App Title (30 chars)**: `Cloud Gallery`
- **Short Description (80 chars)**: `Fast Android photo gallery, media player & multi-account Google Drive manager.`
- **Optional Pro SKU**: `cloud_gallery_pro_lifetime` (Managed one-time in-app product)
- **Play App Signing Reminder**: After uploading `app/build/outputs/bundle/release/app-release.aab` to Play Console (**Internal testing** first!), open **Play Console → Release → Setup → App integrity**, copy the **App signing key certificate SHA-1**, and add it to [Google Cloud Console — Clients](https://console.cloud.google.com/auth/clients).
