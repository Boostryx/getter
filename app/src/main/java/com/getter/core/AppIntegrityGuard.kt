package com.getter.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.getter.BuildConfig
import java.security.MessageDigest
import java.util.Locale

data class IntegrityVerdict(
    val isTrusted: Boolean,
    val reason: String? = null,
    val activeCertSha256: String? = null
)

/**
 * Runtime integrity & anti-tamper guard for official Getter release builds.
 *
 * Skips strict enforcement in debug builds so local development and Android Studio runs
 * work uninterrupted, while protecting release APKs against re-signing, package cloning,
 * and debuggable flag patching.
 */
object AppIntegrityGuard {

    private const val EXPECTED_RELEASE_PACKAGE = "com.getter"

    fun verify(context: Context): IntegrityVerdict {
        val activeCerts = readSigningCertSha256List(context)
        val primaryCert = activeCerts.firstOrNull()

        if (BuildConfig.DEBUG) {
            return IntegrityVerdict(isTrusted = true, activeCertSha256 = primaryCert)
        }

        if (context.packageName != EXPECTED_RELEASE_PACKAGE) {
            return IntegrityVerdict(
                isTrusted = false,
                reason = "Unofficial package ID detected (${context.packageName}).",
                activeCertSha256 = primaryCert
            )
        }

        val isDebuggableFlagSet = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggableFlagSet) {
            return IntegrityVerdict(
                isTrusted = false,
                reason = "Release build appears modified (debuggable flag enabled).",
                activeCertSha256 = primaryCert
            )
        }

        val expectedSha = BuildConfig.EXPECTED_SIGNING_SHA256
            .replace(":", "")
            .replace(" ", "")
            .uppercase(Locale.ROOT)

        if (expectedSha.isEmpty()) {
            // Fail closed. A release build that carries no expected signing fingerprint (it was built
            // without a release keystore) cannot prove it is genuine, and silently skipping the check
            // would let any re-signed copy pass.
            return IntegrityVerdict(
                isTrusted = false,
                reason = "This release build has no embedded signing fingerprint, so its authenticity can't be verified.",
                activeCertSha256 = primaryCert
            )
        }
        val matched = activeCerts.any { it.equals(expectedSha, ignoreCase = true) }
        if (!matched) {
            return IntegrityVerdict(
                isTrusted = false,
                reason = "App signature verification failed. This APK was re-signed or modified.",
                activeCertSha256 = primaryCert
            )
        }

        return IntegrityVerdict(isTrusted = true, activeCertSha256 = primaryCert)
    }

    fun getCurrentSigningSha256(context: Context): String? {
        return readSigningCertSha256List(context).firstOrNull()
    }

    fun formatFingerprintWithColons(rawHex: String?): String {
        val clean = rawHex?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (clean.isEmpty()) return ""
        return clean.chunked(2).joinToString(":")
    }

    fun readArchiveCertSha256List(context: Context, apkFilePath: String): List<String> {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(apkFilePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkFilePath, flags)
                }
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFilePath, PackageManager.GET_SIGNATURES)
            } ?: return emptyList()
            extractSignatureSha256List(pkgInfo)
        }.getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION")
    private fun readSigningCertSha256List(context: Context): List<String> {
        return runCatching {
            val pm = context.packageManager
            val pkgName = context.packageName
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            }
            extractSignatureSha256List(pkgInfo)
        }.getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION")
    private fun extractSignatureSha256List(pkgInfo: android.content.pm.PackageInfo): List<String> {
        val signatures: List<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            val fromSigningInfo = if (signingInfo != null) {
                val array = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                array?.toList().orEmpty()
            } else {
                emptyList()
            }
            fromSigningInfo.ifEmpty { pkgInfo.signatures?.toList().orEmpty() }
        } else {
            pkgInfo.signatures?.toList().orEmpty()
        }
        if (signatures.isEmpty()) return emptyList()
        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            val bytes = digest.digest(sig.toByteArray())
            bytes.joinToString("") { b -> "%02X".format(Locale.ROOT, b) }
        }
    }
}
