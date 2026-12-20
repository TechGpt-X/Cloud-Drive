package com.cloudgallery.app.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

data class AppSigningDetails(
    val packageName: String,
    val versionName: String,
    val sha1Fingerprints: List<String>,
    val sha256Fingerprints: List<String>
)

object SigningInfoProvider {
    @Suppress("DEPRECATION")
    fun readAppSigningDetails(context: Context): AppSigningDetails {
        val pm = context.packageManager
        val pkgName = context.packageName
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
        }
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            if (signingInfo == null) emptyArray()
            else if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
            else signingInfo.signingCertificateHistory
        } else {
            pkgInfo.signatures ?: emptyArray()
        }
        val sha1s = signatures.map { digestHex(it.toByteArray(), "SHA-1") }.distinct()
        val sha256s = signatures.map { digestHex(it.toByteArray(), "SHA-256") }.distinct()
        return AppSigningDetails(
            packageName = pkgName,
            versionName = pkgInfo.versionName ?: "1.0.0",
            sha1Fingerprints = sha1s,
            sha256Fingerprints = sha256s
        )
    }

    private fun digestHex(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }
}
