/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.updater

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object UpdateDownloader {
    private const val CONNECT_TIMEOUT_MS = 20_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_SIZE = 64 * 1024

    suspend fun download(
        context: Context,
        release: UpdateRelease,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVersion = release.versionName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        val target = File(directory, "Lunaris-Dolby-$safeVersion.apk")
        val partial = File(directory, "Lunaris-Dolby-$safeVersion.apk.part")

        target.delete()
        partial.delete()

        val connection = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "Lunaris-Dolby-Updater")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Download failed (HTTP $code).")
            }

            val total = connection.contentLengthLong
                .takeIf { it > 0L }
                ?: release.sizeBytes.coerceAtLeast(0L)
            var downloaded = 0L
            var lastPercent = -1
            onProgress(0f, 0L, total)

            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val progress = if (total > 0L) {
                            (downloaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val percent = (progress * 100).toInt()
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(progress, downloaded, total)
                        }
                    }
                    output.flush()
                }
            }

            val digest = sha256(partial)
            val expectedDigest = release.sha256
            if (!expectedDigest.isNullOrBlank() &&
                !digest.equals(expectedDigest, ignoreCase = true)
            ) {
                throw IOException("SHA-256 verification failed. The download was discarded.")
            }

            ApkVerifier.verify(context, partial, release.versionCode)?.let { error ->
                throw IOException(error)
            }

            if (target.exists() && !target.delete()) {
                throw IOException("Could not replace the previous update file.")
            }
            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }

            onProgress(1f, downloaded, total)
            target
        } catch (error: Exception) {
            partial.delete()
            target.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }
}
