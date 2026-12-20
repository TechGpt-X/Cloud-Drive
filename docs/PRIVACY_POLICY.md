# Cloud Gallery — Privacy Policy

_Last updated: December 2026_

## 1. Overview
Cloud Gallery is a local-first Android gallery and Google Drive file manager. We do not operate an intermediate backend server and do not sell, rent, or monetize your personal data.

## 2. Authentication & Credentials
- Cloud Gallery signs into your Google accounts exclusively via official Android Google OAuth (`Google Sign-In` and `GoogleAuthUtil`).
- Cloud Gallery never asks for, reads, transmits, or stores your Google password.
- Access tokens are obtained directly on your device from Google Play Services per account and are never shared across accounts or written to diagnostic logs.

## 3. Google Drive API Data Accessed
- Cloud Gallery requests the `https://www.googleapis.com/auth/drive` scope solely to list, search, preview, upload, download, rename, copy, move, favourite, trash, and restore files inside your connected Google Drive accounts.
- Metadata (filenames, MIME types, sizes, timestamps, folder relationships, thumbnail links, and checksums) is indexed locally on your device inside an account-isolated Room SQLite database.

## 4. Google API Services User Data Policy (Limited Use)
Cloud Gallery's use and transfer to any other app of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the **Limited Use** requirements:
- User Google Drive data is accessed and processed strictly locally on your device to provide user-facing gallery, media playback, preview, transfer, and file management features.
- We do **not** transfer, sell, or share Google Drive user data with third parties, advertisers, or data brokers.
- We do **not** use Google Drive user data to serve targeted advertising or to train generalized/non-personalized AI or ML models.
- No human reads your Google Drive files.

## 5. Account Isolation & Removal
- Every indexed record is keyed by `(accountId, driveFileId)`.
- Disconnecting an account invalidates cached local OAuth tokens and removes that account's locally indexed metadata (and optionally local offline copies).

## 6. Device Storage Access & Free Up Device Storage
- Scoped device media permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED`) are requested only when using **Free Up Device Storage**.
- Local files are never deleted automatically and are only eligible for Android OS-confirmed deletion (`MediaStore.createDeleteRequest`) after upload verification (server metadata, size/checksum, and byte-range retrievability probe) succeeds.

## 7. Local Encryption & Diagnostics
- Optional **Private Vault** files are encrypted locally using AES-256-GCM keys stored in Android Keystore.
- Diagnostic logs automatically redact Bearer tokens, OAuth tokens, and sensitive fields before viewing or export.

## 8. Contact
For privacy questions or support, open an issue at https://github.com/TechGpt-X/Cloud-Drive/issues.
