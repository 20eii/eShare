package com.eshare.app

import android.content.Context
import android.os.Environment
import android.os.Process
import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * Tracks temporary File Manager work so interrupted staging files can be
 * safely recovered on the next process start.
 */
internal class EShareStagingRecovery(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "eshare_staging_recovery",
        Context.MODE_PRIVATE
    )
    private val lock = Any()

    fun register(file: File): Boolean {
        val path = runCatching { file.canonicalPath }.getOrNull() ?: return false
        synchronized(lock) {
            val journal = readJournal()
            journal.put(path, Process.myPid())
            return prefs.edit().putString("entries", journal.toString()).commit()
        }
    }

    fun unregister(file: File) {
        val path = runCatching { file.canonicalPath }.getOrNull() ?: return
        synchronized(lock) {
            val journal = readJournal()
            journal.remove(path)
            prefs.edit().putString("entries", journal.toString()).commit()
        }
    }

    fun cleanup(deleteStaging: (File) -> Boolean) {
        val entries = synchronized(lock) {
            val journal = try {
                JSONObject(prefs.getString("entries", "{}") ?: "{}")
            } catch (error: Exception) {
                Log.w("eShare-FileManager", "Jurnal staging tidak dapat dibaca; pembersihan dilewati.", error)
                return
            }
            journal.keys().asSequence().mapNotNull { path ->
                if (journal.optInt(path, -1) == Process.myPid()) null else path
            }.toList()
        }
        if (entries.isEmpty()) return

        Thread({
            entries.forEach { rawPath ->
                val staging = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return@forEach
                val name = staging.name
                val ownedName = name.contains(".eshare-part-") ||
                    name.contains(".eshare-extract-part-")
                val root = runCatching { Environment.getExternalStorageDirectory().canonicalFile }
                    .getOrNull() ?: return@forEach
                val parent = staging.parentFile ?: return@forEach
                val rootPath = root.canonicalPath.trimEnd(File.separatorChar) + File.separator
                val insideRoot = parent.canonicalPath == root.canonicalPath ||
                    parent.canonicalPath.startsWith(rootPath)
                if (!ownedName || !insideRoot) return@forEach

                val removed = !java.nio.file.Files.exists(
                    staging.toPath(),
                    java.nio.file.LinkOption.NOFOLLOW_LINKS
                ) || deleteStaging(staging)
                if (removed) unregister(staging)
                else Log.w("eShare-FileManager", "Staging lama belum dapat dibersihkan: $name")
            }
        }, "eShare-Staging-Recovery").apply { isDaemon = true; start() }
    }

    private fun readJournal(): JSONObject =
        runCatching { JSONObject(prefs.getString("entries", "{}") ?: "{}") }
            .getOrElse { JSONObject() }
}
