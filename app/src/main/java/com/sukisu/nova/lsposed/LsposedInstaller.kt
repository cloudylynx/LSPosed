package com.sukisu.nova.lsposed

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Downloads and installs the official LSPosed and ZygiskNext modules. */
object LsposedInstaller {
    const val LSPOSED_URL =
        "https://github.com/LSPosed/LSPosed/releases/latest/download/LSPosed-v2.2.3-7982-release.zip"
    const val ZYGISK_NEXT_URL =
        "https://github.com/Dr-TSNG/ZygiskNext/releases/latest/download/Zygisk-Next-1.5.3-880-22a1bf5-release.zip"

    enum class RootKind(val label: String) {
        MAGISK("Magisk"), APATCH("APatch"), KERNELSU("KernelSU"), UNKNOWN("Unknown")
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun hasRoot(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val result = Shell.cmd("id -u").exec()
            result.isSuccess && result.out.firstOrNull()?.trim() == "0"
        }.getOrDefault(false)
    }

    suspend fun detectRoot(): RootKind = withContext(Dispatchers.IO) {
        fun commandExists(command: String): Boolean = runCatching {
            Shell.cmd("command -v $command >/dev/null 2>&1 && echo yes").exec()
                .out.firstOrNull()?.trim() == "yes"
        }.getOrDefault(false)

        when {
            commandExists("magisk") -> RootKind.MAGISK
            commandExists("apd") -> RootKind.APATCH
            commandExists("ksud") -> RootKind.KERNELSU
            else -> RootKind.UNKNOWN
        }
    }

    suspend fun download(context: Context, url: String, name: String): File = withContext(Dispatchers.IO) {
        val output = File(context.cacheDir, name)
        val request = Request.Builder().url(url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw InstallerException("HTTP ${response.code}")
            response.body.byteStream().use { input ->
                output.outputStream().use { file -> input.copyTo(file) }
            }
        }
        if (output.length() < 1000) throw InstallerException("download too small")
        output
    }

    suspend fun flash(kind: RootKind, zip: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val command = when (kind) {
                RootKind.MAGISK -> "magisk --install-module '${zip.absolutePath}'"
                RootKind.APATCH -> "apd module install '${zip.absolutePath}'"
                RootKind.KERNELSU -> "ksud module install '${zip.absolutePath}'"
                RootKind.UNKNOWN -> throw InstallerException("unknown root solution")
            }
            val result = Shell.cmd(command).exec()
            val output = (result.out + result.err).joinToString("\n").takeLast(1200)
            if (!result.isSuccess) throw InstallerException("flash failed: $output")
            output.ifBlank { "ok" }
        }
    }

    suspend fun reboot(): Boolean = withContext(Dispatchers.IO) {
        runCatching { Shell.cmd("svc power reboot").exec().isSuccess }.getOrDefault(false)
    }

    class InstallerException(message: String) : Exception(message)
}
