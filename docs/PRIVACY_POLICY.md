# Cloud Gallery — Privacy Policy Draft

_Last updated: December 2026_

## 1. Overview
Cloud Gallery is a local-first Android gallery and Google Drive file manager. We respect your privacy and do not operate any intermediate cloud backend or sell your data.

## 2. Authentication & Credentials
- Cloud Gallery signs into your Google accounts using official Android Google OAuth (`Google Sign-In` and `GoogleAuthUtil`).
- Cloud Gallery never asks for, reads, or stores your Google password.
- Access tokens are obtained directly from Android's Google Play Services per account and are never shared across connected accounts or written to diagnostic logs.

## 3. Data Accessed via Google Drive API
- Cloud Gallery requests the `https://www.googleapis.com/auth/drive` scope to list, search, preview, upload, download, rename, copy, move, star, trash, and restore files stored in your connected Google Drive accounts.
- Metadata (filenames, MIME types, sizes, timestamps, folder parents, thumbnail links, and checksums) is indexed locally on your device inside an account-isolated Room SQLite database.

## 4. Account Isolation
- Every file record is keyed by `(accountId, driveFileId)`.
- Actions performed on a file strictly authenticate using that file's originating Google account.
- Disconnecting an account invalidates cached local OAuth tokens and removes that account's locally indexed metadata.

## 5. Device Storage Access & Free Up Device Storage
- Cloud Gallery requests scoped media permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, and Android 14+ `READ_MEDIA_VISUAL_USER_SELECTED`) only when you open **Free Up Device Storage**.
- Local device copies are **never** deleted automatically and are only presented for Android OS confirmation (`MediaStore.createDeleteRequest`) after upload verification (server metadata, size/checksum, and byte-range retrievability probe) succeeds.

## 6. Local Encryption & Diagnostics
- Optional **Private Vault** files are encrypted locally using AES-256-GCM keys stored in Android Keystore.
- Diagnostic logs automatically redact Bearer tokens, OAuth tokens, and sensitive fields before viewing or export.
