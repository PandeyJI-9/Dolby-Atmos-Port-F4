/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.updater

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.lunaris.dolby.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Reads the new repository update manifest:
 *
 * updates/app-update.json
 *
 * The manifest is validated before any download starts. GitHub Releases are
 * used only for hosting the APK and its release page, never as the index.
 */
object UpdateChecker {
    private const val SCHEMA_VERSION = 1
    private const val USER_AGENT = "Lunaris-Dolby-Updater"
    private val sha256Pattern = Regex("""^[a-fA-F0-9]{64}$""")

    fun check(currentVersionCode: Int): UpdateCheckResult {
        return parseManifest(fetchManifest(), currentVersionCode)
    }

    private fun fetchManifest(): JSONObject {
        val connection = URL(UpdateConfig.APP_MANIFEST_URL).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-cache")
        connection.setRequestProperty("User-Agent", USER_AGENT)

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Update manifest returned HTTP $code.")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return try {
                JSONObject(body)
            } catch (error: JSONException) {
                throw IOException("Update manifest is not valid JSON.", error)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseManifest(manifest: JSONObject, currentVersionCode: Int): UpdateCheckResult {
        val schemaVersion = manifest.optInt("schemaVersion", -1)
        if (schemaVersion != SCHEMA_VERSION) {
            throw IOException("Unsupported update manifest schema.")
        }

        val packageName = manifest.optString("packageName", "").trim()
        if (packageName != BuildConfig.APPLICATION_ID) {
            throw IOException("Update manifest belongs to another package.")
        }

        val channel = manifest.optString("channel", "stable").trim()
        if (!channel.equals("stable", ignoreCase = true)) {
            throw IOException("This build only supports the stable update channel.")
        }

        val versionCode = manifest.optInt("versionCode", -1)
        val versionName = manifest.optString("versionName", "").trim()
        if (versionCode < 1 || versionName.isBlank() || versionName == "null") {
            throw IOException("Update manifest has an invalid version.")
        }

        if (versionCode <= currentVersionCode) {
            return UpdateCheckResult.UpToDate
        }

        val apkUrl = manifest.optString("apkUrl", "").trim()
        validateApkUrl(apkUrl)

        val sha256 = manifest.optString("sha256", "").trim()
        if (!sha256.matches(sha256Pattern)) {
            throw IOException("Update manifest has an invalid SHA-256.")
        }

        val assetName = URL(apkUrl).path.substringAfterLast('/')
        if (!assetName.endsWith(".apk", ignoreCase = true)) {
            throw IOException("Update manifest does not point to an APK.")
        }

        val title = manifest.optString("title", "")
            .trim()
            .takeIf { it.isNotBlank() && it != "null" }
            ?: "Dolby Atmos $versionName"
        val releasePageUrl = manifest.optString("releasePageUrl", "").trim()
            .takeIf { it != "null" }
            .orEmpty()
            .takeIf { isTrustedGithubUrl(it) }
            ?: UpdateConfig.RELEASES_URL
        val publishedAt = manifest.optString("publishedAt", "").trim()
            .takeIf { it != "null" }
            .orEmpty()

        return UpdateCheckResult.Available(
            UpdateRelease(
                versionName = versionName,
                versionCode = versionCode,
                title = title,
                changelog = readReleaseNotes(manifest),
                releaseUrl = releasePageUrl,
                assetName = assetName,
                downloadUrl = apkUrl,
                sizeBytes = manifest.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                sha256 = sha256,
                publishedAt = publishedAt
            )
        )
    }

    private fun isTrustedGithubUrl(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        val allowedHost = host == "github.com" ||
            host == "raw.githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
        return uri.scheme.equals("https", ignoreCase = true) && allowedHost
    }

    private fun validateApkUrl(apkUrl: String) {
        if (apkUrl.isBlank()) {
            throw IOException("Update manifest is missing the APK URL.")
        }
        if (!isTrustedGithubUrl(apkUrl)) {
            throw IOException("Update manifest APK URL is not a trusted HTTPS GitHub URL.")
        }
    }

    private fun readReleaseNotes(manifest: JSONObject): String {
        val raw = manifest.opt("releaseNotes") ?: return ""
        val notes = when (raw) {
            is JSONArray -> buildString {
                for (index in 0 until raw.length()) {
                    val line = raw.optString(index, "").trim()
                    if (line.isNotBlank()) {
                        if (isNotEmpty()) append('\n')
                        append("• ").append(line)
                    }
                }
            }
            is String -> raw
            else -> ""
        }
        return cleanReleaseNotes(notes)
    }

    private fun cleanReleaseNotes(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace(Regex("""(?m)^#{1,6}\s*"""), "")
            .replace(Regex("""\*\*(.+?)\*\*"""), "\$1")
            .replace(Regex("""__(.+?)__"""), "\$1")
            .replace(Regex("""`([^`]*)`"""), "\$1")
            .replace(Regex("""(?m)^\s*[-*+]\s+"""), "• ")
            .trim()
    }
}
