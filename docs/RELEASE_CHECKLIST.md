# Cloud Gallery — Release Checklist

## Build & Signing
- [ ] Configure private release keystore via environment/Gradle properties (do NOT commit keystores or passwords):
  - `CLOUD_GALLERY_RELEASE_STORE_FILE`
  - `CLOUD_GALLERY_RELEASE_STORE_PASSWORD`
  - `CLOUD_GALLERY_RELEASE_KEY_ALIAS`
  - `CLOUD_GALLERY_RELEASE_KEY_PASSWORD`
- [ ] Register **Release SHA-1** (and Google Play App Signing SHA-1 if enrolled) as an Android OAuth client for `com.cloudgallery.app` in Google Cloud Console.
- [ ] Verify `isMinifyEnabled = true` and `isShrinkResources = true` in release build (`./gradlew :app:assembleRelease` / `:app:bundleRelease`).

## Google OAuth & Compliance
- [ ] Verify OAuth Consent Screen has Privacy Policy URL configured.
- [ ] Confirm test users are added while in Testing mode, or complete Google OAuth Restricted Scope Verification (`https://www.googleapis.com/auth/drive`) before public launch.
- [ ] Verify Play Console In-App Product `cloud_gallery_pro_lifetime` matches `BillingRepository.PRO_SKU_ID` if enabling Pro purchases.

## Functional & Security Verification
- [ ] Unit tests (`./gradlew :app:testDebugUnitTest`) pass with zero failures.
- [ ] Android Lint (`./gradlew :app:lintDebug`) passes with zero errors.
- [ ] Real-device verification checklist:
  - [ ] Multi-account OAuth sign-in (2+ Google accounts).
  - [ ] Unified Gallery defaults to OFF; switching to ON merges chronological timeline with account filter `[All Accounts]`.
  - [ ] Image thumbnails load smoothly; full-screen zoom/swipe works.
  - [ ] Media3 video streaming + landscape fullscreen works.
  - [ ] PDF rendering + Google Workspace export + APK metadata inspection work.
  - [ ] Background upload & download survive app swipe-away via WorkManager + notifications.
  - [ ] Free Up Device Storage blocks unverified deletion and removes only verified local files after OS confirmation.
  - [ ] Disconnecting an expired/broken account leaves other connected accounts functional.
