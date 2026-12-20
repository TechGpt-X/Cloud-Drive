# Google Cloud Console & OAuth Setup Guide — Cloud Gallery

Cloud Gallery uses official Android Google OAuth (`play-services-auth` + Android OAuth Clients). **No client secret or hardcoded credential is placed inside the APK.**

## Important Rules
- **SHA-1 alone is not sufficient**: Google verifies BOTH the Android **package name** (`com.cloudgallery.app`) AND the **signing certificate SHA-1** of the APK making the request.
- **Global uniqueness rule**: Google enforces that `(package_name + SHA-1)` must be unique across all Google Cloud and Firebase projects. Anyone building from source or re-signing with their own `.jks` keystore gets a unique SHA-1 and creates their own Cloud Console OAuth client.
- **Never commit `.jks` keystores or passwords** to GitHub.

---

## Direct Cloud Console Setup Links

1. **Create Project**: https://console.cloud.google.com/projectcreate
2. **Enable Google Drive API v3**: https://console.cloud.google.com/apis/library/drive.googleapis.com
3. **Google Auth Platform Overview**: https://console.cloud.google.com/auth/overview
4. **Branding / Consent Screen**: https://console.cloud.google.com/auth/branding
5. **Audience & Test Users**: https://console.cloud.google.com/auth/audience
6. **Scopes (`https://www.googleapis.com/auth/drive`)**: https://console.cloud.google.com/auth/scopes
7. **Android OAuth Clients**: https://console.cloud.google.com/auth/clients *(classic fallback: https://console.cloud.google.com/apis/credentials)*
8. **Google Play Console (Play App Signing SHA-1)**: https://play.google.com/console

---

## Step-by-Step Setup

1. **Create a Project** at https://console.cloud.google.com/projectcreate (for example, `Cloud Gallery`).
2. **Enable Google Drive API v3** at https://console.cloud.google.com/apis/library/drive.googleapis.com.
3. **Configure OAuth Consent Screen** at https://console.cloud.google.com/auth/branding:
   - App name: `Cloud Gallery`, User support email, External audience (or Internal for Workspace), Developer contact email.
4. **Add Test Users** at https://console.cloud.google.com/auth/audience while Publishing Status is **Testing** (add every Google account email you will connect).
5. **Add Drive Scope** at https://console.cloud.google.com/auth/scopes:
   - Add `https://www.googleapis.com/auth/drive`.
   - Note: `drive` is a Google Restricted Scope. Public distribution beyond Testing Mode requires Google OAuth App Verification.
6. **Create Android OAuth Client(s)** at https://console.cloud.google.com/auth/clients:
   - Application type: **Android**
   - Package name: `com.cloudgallery.app`
   - SHA-1 certificate fingerprint: paste your Debug SHA-1 and/or Release SHA-1.

---

## Where to Get Your SHA-1 Fingerprint

- **Inside Cloud Gallery**: Install your signed APK and open **Settings → Google OAuth, Signing & SHA-1** (or **Accounts → ?**) to view and copy the active APK's live Package Name, SHA-1, and SHA-256.
- **Debug Keystore (`keytool`)**:
  ```powershell
  keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
  ```
- **Release Keystore (`keytool`)**:
  ```powershell
  keytool -list -v -keystore "<path-to-release.jks>" -alias "<your-alias>"
  ```
- **Any Signed APK (`apksigner`)**:
  ```powershell
  apksigner verify --print-certs app-release.apk
  ```
- **Android Studio**: **Gradle → Tasks → android → signingReport**
- **Google Play Console (Play App Signing)**: **Release → Setup → App integrity**
