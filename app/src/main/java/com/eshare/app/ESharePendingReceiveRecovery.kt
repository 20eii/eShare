package com.eshare.app

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import java.io.IOException

/**
 * Durable journal and recovery for MediaStore files left pending by interrupted receives.
 * Only URIs previously recorded by this app are inspected or deleted.
 */
internal class ESharePendingReceiveRecovery(context: Context) {
    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver
    private val lock = Any()
    private val prefs by lazy(LazyThreadSafetyMode.NONE) {
        appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    fun remember(uri: Uri) {
        synchronized(lock) {
            val saved = prefs.getStringSet(KEY_URIS, emptySet()).orEmpty().toMutableSet()
            saved.add(uri.toString())
            if (!prefs.edit().putStringSet(KEY_URIS, saved).commit()) {
                throw IOException("Tidak bisa mencatat pemulihan file sementara.")
            }
        }
    }

    fun forget(uri: Uri) {
        synchronized(lock) {
            val saved = prefs.getStringSet(KEY_URIS, emptySet()).orEmpty().toMutableSet()
            if (saved.remove(uri.toString())) {
                prefs.edit().putStringSet(KEY_URIS, saved).commit()
            }
        }
    }

    fun deleteFailed(uri: Uri) {
        Thread({
            val deleted = runCatching { resolver.delete(uri, null, null) > 0 }.getOrDefault(false)
            if (deleted) forget(uri)
        }, "eShare-Receive-Cleanup").apply { isDaemon = true; start() }
    }

    fun cleanup() {
        val pendingUris = synchronized(lock) {
            prefs.getStringSet(KEY_URIS, emptySet()).orEmpty().toList()
        }
        if (pendingUris.isEmpty()) return
        Thread({
            pendingUris.forEach { rawUri ->
                val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return@forEach
                try {
                    val cursor = resolver.query(
                        uri,
                        arrayOf(MediaStore.Downloads.IS_PENDING),
                        null,
                        null,
                        null
                    ) ?: throw IOException("Status file pending tidak dapat dibaca.")
                    val isPending = cursor.use {
                        if (!it.moveToFirst()) false
                        else it.getInt(it.getColumnIndexOrThrow(MediaStore.Downloads.IS_PENDING)) == 1
                    }
                    // Published files are retained; only app-created pending rows are deleted.
                    if (isPending) {
                        val deleted = resolver.delete(uri, null, null)
                        if (deleted <= 0) throw IOException("File pending belum berhasil dibersihkan.")
                    }
                    forget(uri)
                } catch (error: Exception) {
                    Log.w("eShare-Receive", "Pemulihan file pending akan dicoba lagi.", error)
                }
            }
        }, "eShare-Receive-Recovery").apply { isDaemon = true; start() }
    }

    private companion object {
        const val PREFERENCES_NAME = "eshare_pending_receive_cleanup"
        const val KEY_URIS = "uris"
    }
}
