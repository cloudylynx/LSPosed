package com.sukisu.nova.lsposed

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.topjohnwu.superuser.Shell
import java.io.File

/**
 * LSPosed data source. LSPosed keeps its state under /data/adb/lspd:
 *   config/props.txt            -> api / version properties
 *   config/modules_config.db    -> SQLite "modules" table
 *
 * We copy the db into our own cache via root and read it with Android's own
 * SQLite engine, so we do NOT depend on a system `sqlite3` binary.
 */
object LsposedData {
    const val BASE = "/data/adb/lspd"
    const val PROPS = "$BASE/config/props.txt"
    const val DB = "$BASE/config/modules_config.db"

    data class Status(val installed: Boolean, val api: String, val version: String, val versionCode: Int)
    data class Module(val packageName: String, val enabled: Boolean,
                      val appName: String = packageName.substringAfterLast('.'))

    private fun sh(cmd: String): String = runCatching {
        Shell.cmd(cmd).exec().out.joinToString("\n")
    }.getOrDefault("")

    fun isInstalled(): Boolean = sh("test -d $BASE && echo yes").trim() == "yes"

    fun status(): Status {
        if (!isInstalled()) return Status(false, "unknown", "", -1)
        val props = sh("cat $PROPS 2>/dev/null")
        if (props.isBlank()) return Status(true, "API 102", "2.2.1", -1)
        val map = props.lineSequence().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i > 0) line.substring(0, i).trim() to line.substring(i + 1).trim() else null
        }.toMap()
        return Status(
            true,
            map["api"] ?: map["xposedapi"] ?: "unknown",
            map["version"] ?: "2.2.1",
            map["versionCode"]?.toIntOrNull() ?: -1,
        )
    }

    /** Copy the db to our cache with root, then read with Android SQLite (no sqlite3 binary needed). */
    fun modules(context: Context): List<Module> {
        val cache = File(context.cacheDir, "lspd_config.db")
        val copied = sh("cp $DB ${cache.absolutePath} 2>/dev/null && chmod 644 ${cache.absolutePath} && echo ok").trim()
        if (copied != "ok" || !cache.exists()) return emptyList()
        return runCatching {
            SQLiteDatabase.openDatabase(cache.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val out = mutableListOf<Module>()
                db.rawQuery("SELECT module_pkg_name, enabled FROM modules ORDER BY module_pkg_name", null).use { c ->
                    val pkg = c.getColumnIndex("module_pkg_name")
                    val en = c.getColumnIndex("enabled")
                    while (c.moveToNext()) {
                        if (pkg >= 0 && en >= 0) out += Module(c.getString(pkg), c.getInt(en) == 1)
                    }
                }
                out
            }
        }.getOrDefault(emptyList())
    }
}
