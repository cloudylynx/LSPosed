package com.sukisu.nova.lsposed

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Installs the official LSPosed + ZygiskNext Magisk modules.
 * Flow: check root -> detect root solution -> download zips -> flash via the
 * matching CLI -> (UI shows a reboot button).
 */
object LsposedInstaller {
    const val LSPOSED_URL =
        "https://github.com/LSPosed/LSPosed/releases/latest/download/LSPosed-v2.2.3-7982-release.zip"
    const val ZYGISK_NEXT_URL =
        "https://github.com/Dr-TSNG/ZygiskNext/releases/latest/download/Zygisk-Next-1.5.3-880-22a1bf5-release.zip"

    enum class RootKind(val label: String) {
        MAGISK("Magisk"), APATCH("APatch"), KERNELSU("KernelSU"), UNKNOWN("Unknown")
    }

    data class Step(val text: String, val ok: Boolean)

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun hasRoot(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val r = Shell.cmd("id -u").exec()
            r.isSuccess && r.out.firstOrNull()?.trim() == "0"
        }.getOrDefault(false)
    }

    /** Detect root solution by probing each CLI. */
    suspend fun detectRoot(): RootKind = withContext(Dispatchers.IO) {
        fun cmdExists(cmd: String): Boolean = runCatching {
            Shell.cmd("command -v $cmd >/dev/null 2>&1 && echo yes").exec()
                .out.firstOrNull()?.trim() == "yes"
        }.getOrDefault(false)
        when {
            cmdExists("magisk") -> RootKind.MAGISK
            cmdExists("apd") -> RootKind.APATCH
            cmdExists("ksud") -> RootKind.KERNELSU
            else -> RootKind.UNKNOWN
        }
    }

    suspend fun download(context: Context, url: String, name: String): File = withContext(Dispatchers.IO) {
        val out = File(context.cacheDir, name)
        val req = Request.Builder().url(url).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOExceptionLite("HTTP ${resp.code}")
            resp.body?.byteStream()?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOExceptionLite("empty body")
        }
        if (out.length() < 1000) throw IOExceptionLite("download too small")
        out
    }

    /** Flash a module zip with the CLI matching the detected root solution. */
    suspend fun flash(kind: RootKind, zip: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cmd = when (kind) {
                RootKind.MAGISK -> "magisk --install-module '${zip.absolutePath}'"
                RootKind.APATCH -> "apd module install '${zip.absolutePath}'"
                RootKind.KERNELSU -> "ksud module install '${zip.absolutePath}'"
                RootKind.UNKNOWN -> throw IOExceptionLite("unknown root solution")
            }
            val r = Shell.cmd(cmd).exec()
            val log = (r.out + r.err).joinToString("\n").takeLast(1200)
            if (!r.isSuccess) throw IOExceptionLite("flash failed: $log")
            log.ifBlank { "ok" }
        }
    }

    suspend fun reboot(): Boolean = withContext(Dispatchers.IO) {
        runCatching { Shell.cmd("svc power reboot").exec().isSuccess }.getOrDefault(false)
    }

    class IOExceptionLite(msg: String) : Exception(msg)
}
