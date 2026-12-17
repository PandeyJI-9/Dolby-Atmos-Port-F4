/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import java.io.File
import java.security.MessageDigest

/**
 * Rejects a downloaded APK that does not match this app's package, version,
 * or signing certificate. The system installer still performs its own checks;
 * this is an early, user-friendly guard.
 */
object ApkVerifier {
    private val signingFlags = PackageManager.PackageInfoFlags.of(
        PackageManager.GET_SIGNING_CERTIFICATES.toLong()
    )

    fun verify(context: Context, apkFile: File, expectedVersionCode: Int): String? {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return "The downloaded APK is empty."
        }

        val archiveInfo = context.packageManager.getPackageArchiveInfo(
            apkFile.absolutePath,
            signingFlags
        ) ?: return "The downloaded file is not a readable APK."

        if (archiveInfo.packageName != context.packageName) {
            return "The downloaded APK belongs to a different app package."
        }
        if (archiveInfo.longVersionCode != expectedVersionCode.toLong()) {
            return "The downloaded APK version does not match the release information."
        }

        val installedInfo = context.packageManager.getPackageInfo(
            context.packageName,
            signingFlags
        )
        val installedSigners = signerDigests(installedInfo)
        val archiveSigners = signerDigests(archiveInfo)

        if (installedSigners.isEmpty() || archiveSigners.isEmpty()) {
            return "Could not verify the APK signing certificate."
        }
        if (installedSigners.intersect(archiveSigners).isEmpty()) {
            return "The downloaded APK is not signed by the installed app's key."
        }

        return null
    }

    private fun signerDigests(info: PackageInfo): Set<String> {
        val signers: Array<Signature> = info.signingInfo?.apkContentsSigners ?: return emptySet()
        return signers.mapTo(mutableSetOf()) { signature ->
            sha256(signature.toByteArray())
        }
    }

    private fun sha256(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { byte ->
                (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
            }
    }
}
