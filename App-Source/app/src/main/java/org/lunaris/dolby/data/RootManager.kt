/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.data

import android.content.Context
import android.content.pm.ApplicationInfo
import org.lunaris.dolby.domain.models.DaxChoice
import org.lunaris.dolby.domain.models.DaxHashes
import org.lunaris.dolby.domain.models.DaxStatus
import org.lunaris.dolby.domain.models.ModuleStatus
import java.io.File
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val output: String,
    val error: String,
    val timedOut: Boolean = false
) {
    val ok: Boolean get() = exitCode == 0 && !timedOut
    val detail: String get() = error.ifBlank { output }.ifBlank { "exit $exitCode" }
}

/**
 * Minimal, read-mostly root helper. Nothing here touches /vendor directly;
 * the dax selector module owns the only bind mount and validates payloads.
 */
class RootManager(private val context: Context) {

    fun findSuBinary(): String? = SU_CANDIDATES.firstOrNull { candidate ->
        runCatching { File(candidate).exists() }.getOrDefault(false)
    }

    fun suDescription(): String = findSuBinary() ?: "su (PATH)"

    fun runRoot(command: String, timeoutSeconds: Long = 25): ShellResult {
        val su = findSuBinary() ?: "su"
        return try {
            val process = ProcessBuilder(su, "-c", command)
                .redirectErrorStream(false)
                .start()
            runCatching { process.outputStream.close() }
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                val output = runCatching {
                    process.inputStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
                val error = runCatching {
                    process.errorStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
                ShellResult(-1, output.trim(), error.trim().ifBlank { "Timed out" }, true)
            } else {
                val output = runCatching {
                    process.inputStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
                val error = runCatching {
                    process.errorStream.bufferedReader().use { it.readText() }
                }.getOrDefault("")
                ShellResult(process.exitValue(), output.trim(), error.trim())
            }
        } catch (e: Exception) {
            ShellResult(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }

    fun checkRoot(): ShellResult {
        val result = runRoot("id")
        return if (result.ok && ROOT_ID.containsMatchIn(result.output)) {
            result
        } else {
            result.copy(
                exitCode = if (result.ok) -2 else result.exitCode,
                error = result.error.ifBlank {
                    if (result.ok) "su returned a non-root identity: ${result.output}" else "Root shell failed"
                }
            )
        }
    }

    fun isSystemApp(): Boolean {
        val flags = runCatching { context.applicationInfo.flags }.getOrDefault(0)
        return flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    fun choiceFile(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "dax-choice.conf")
    }

    fun readChoice(): String {
        val text = runCatching { choiceFile().readText() }.getOrNull() ?: return DaxChoice.DEVICE
        val value = text.lineSequence()
            .firstOrNull { it.trimStart().startsWith("choice=") }
            ?.substringAfter('=')
            ?.trim()
        return value?.takeIf { it in DaxChoice.all } ?: DaxChoice.DEVICE
    }

    fun writeChoice(choice: String) {
        require(choice in DaxChoice.all) { "Unknown dax choice: $choice" }
        val file = choiceFile()
        file.parentFile?.mkdirs()
        val expected = when (choice) {
            DaxChoice.GOLDEN -> DaxHashes.GOLDEN
            DaxChoice.STOCK_A14 -> DaxHashes.STOCK_A14
            else -> ""
        }
        val body = buildString {
            appendLine("# Lunaris Dolby dax selection.")
            appendLine("# Read by $DAX_MODULE_ID at post-fs-data and by apply.sh --now.")
            appendLine("choice=$choice")
            appendLine("expected_sha256=$expected")
            appendLine("updated=${System.currentTimeMillis()}")
        }
        file.writeText(body)
    }

    fun readDaxStatus(): DaxStatus {
        val result = runRoot(
            """
            if [ -f $DAX_TARGET ]; then
                sha256sum $DAX_TARGET
                stat -c %s $DAX_TARGET
            else
                echo MISSING
            fi
            """.trimIndent()
        )
        if (!result.ok) {
            return DaxStatus(error = result.detail)
        }
        val lines = result.output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.firstOrNull() == "MISSING") {
            return DaxStatus(error = "$DAX_TARGET not found")
        }
        val hash = lines.firstOrNull()
            ?.split(Regex("\\s+"))
            ?.firstOrNull()
            ?.takeIf { SHA256.matches(it) }
        val size = lines.getOrNull(1)?.toLongOrNull()
        if (hash == null) {
            return DaxStatus(error = "Could not parse sha256sum output: ${result.output.take(200)}")
        }
        return DaxStatus(
            sha256 = hash,
            sizeBytes = size,
            label = daxLabel(hash)
        )
    }

    fun readModuleStatus(moduleId: String): ModuleStatus {
        val result = runRoot(
            """
            D=/data/adb/modules/$moduleId
            if [ ! -d "${'$'}D" ]; then
                echo STATUS=MISSING
            elif [ -f "${'$'}D/remove" ]; then
                echo STATUS=REMOVED
            elif [ -f "${'$'}D/disable" ]; then
                echo STATUS=DISABLED
            else
                echo STATUS=ENABLED
            fi
            sed -n 's/^version=//p' "${'$'}D/module.prop" 2>/dev/null | head -n 1 | sed 's/^/VERSION=/'
            """.trimIndent()
        )
        if (!result.ok) {
            return ModuleStatus(installed = false)
        }
        val status = result.output.lineSequence()
            .firstOrNull { it.startsWith("STATUS=") }
            ?.substringAfter('=')
            ?: return ModuleStatus(installed = false)
        val version = result.output.lineSequence()
            .firstOrNull { it.startsWith("VERSION=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
        return ModuleStatus(
            installed = status != "MISSING",
            enabled = status == "ENABLED",
            removed = status == "REMOVED",
            version = version
        )
    }

    fun applyDaxNow(): ShellResult {
        val script = "/data/adb/modules/$DAX_MODULE_ID/apply.sh"
        return runRoot(
            "if [ -f $script ]; then sh $script --now; else echo MODULE_MISSING; exit 2; fi",
            timeoutSeconds = 90
        )
    }

    fun readApplyLog(): String = runRoot(
        "tail -n 80 /data/adb/lunaris-dolby/apply.log 2>/dev/null"
    ).output

    fun diagnosticsFile(): File {
        val dir = File(context.cacheDir, "shared_presets").apply { mkdirs() }
        return File(dir, "dolby-diagnostics.txt")
    }

    fun daxLabel(hash: String?): String? = when (hash) {
        null -> null
        DaxHashes.STOCK_A14 -> "Stock HyperOS 1 A14 (F4)"
        DaxHashes.GOLDEN -> "F4 Golden Safe (mild boost)"
        DaxHashes.GOLDEN_LEGACY -> "F4 Golden legacy (unsafe)"
        else -> "Unknown / custom"
    }

    companion object {
        const val DAX_MODULE_ID = "lunaris_dolby_dax"
        const val SYSAPP_MODULE_ID = "lunaris_dolby_sysapp"
        const val DAX_TARGET = "/vendor/etc/dolby/dax-default.xml"

        private val ROOT_ID = Regex("uid=0\\b")
        private val SHA256 = Regex("[0-9a-f]{64}")

        private val SU_CANDIDATES = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/debug_ramdisk/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/magisk/su",
            "/data/adb/ap/bin/su"
        )
    }
}
