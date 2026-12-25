package com.eshare.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import org.json.JSONArray
import java.io.File

/**
 * Persistent send-queue storage and URI permission housekeeping.
 * Keeps the ordered key and legacy StringSet key for cross-version compatibility.
 */
internal class ESharePendingSendQueue(context: Context) {
    private val appContext = context.applicationContext
    private val prefs by lazy(LazyThreadSafetyMode.NONE) {
        appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    data class RestoreResult(
        val uris: List<Uri>,
        val batchId: String?,
        val savedCount: Int,
        val usedLegacyOrder: Boolean,
        val unavailableCount: Int
    )

    fun persist(uris: List<Uri>, batchId: String): Boolean {
        // Keep content:// URIs too; they can be restored only while read access remains valid.
        val previousUris = runCatching {
            val ordered = prefs.getString(KEY_ORDERED_URIS, null)
            if (ordered != null) {
                val array = JSONArray(ordered)
                (0 until array.length()).map { array.getString(it) }
            } else {
                prefs.getStringSet(KEY_LEGACY_URIS, emptySet()).orEmpty().toList()
            }
        }.getOrDefault(emptyList()).toSet()
        val savedUris = uris.map(Uri::toString)
        val saved = prefs.edit()
            // StringSet does not guarantee iteration order; batch dedupe depends on file index.
            .putString(KEY_ORDERED_URIS, JSONArray(savedUris).toString())
            // Retain the old key so previous app versions can still read the queue.
            .putStringSet(KEY_LEGACY_URIS, savedUris.toSet())
            .putString(KEY_BATCH_ID, batchId)
            .commit()
        if (!saved) {
            EShareDiagnosticLog.record(
                "send-queue",
                "WARNING: pending transfer queue could not be committed to persistent storage"
            )
            return false
        }

        // Retain persisted grants only for URIs that remain in the successfully saved queue.
        val retained = savedUris.toSet()
        (previousUris - retained).forEach { raw ->
            runCatching {
                val uri = Uri.parse(raw)
                if (uri.scheme == "content") {
                    appContext.contentResolver.releasePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }.onFailure { error ->
                EShareDiagnosticLog.record(
                    "send-queue",
                    "Unable to release obsolete URI permission: " + error.message
                )
            }
        }
        return true
    }

    fun restore(): RestoreResult {
        val orderedRaw = prefs.getString(KEY_ORDERED_URIS, null)
        val legacySaved = prefs.getStringSet(KEY_LEGACY_URIS, emptySet()).orEmpty()
        val parsedOrdered = orderedRaw?.let { raw ->
            runCatching {
                val array = JSONArray(raw)
                (0 until array.length()).map { index -> array.getString(index) }
            }.getOrNull()
        }
        val usedLegacyOrder = parsedOrdered == null
        val saved = parsedOrdered ?: legacySaved.toList()
        val selection = restoreUrisAtomically(saved) { raw ->
            val uri = runCatching { Uri.parse(raw) }.getOrNull()
            if (uri == null) {
                false
            } else when (uri.scheme) {
                "file" -> uri.path?.let { File(it).isFile && File(it).canRead() } == true
                "content" -> {
                    val temporaryGrant = appContext.checkUriPermission(
                        uri,
                        Process.myPid(),
                        Process.myUid(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    ) == PackageManager.PERMISSION_GRANTED
                    val persistedGrant = appContext.contentResolver.persistedUriPermissions.any {
                        it.uri == uri && it.isReadPermission
                    }
                    temporaryGrant || persistedGrant
                }
                else -> false
            }
        }
        return RestoreResult(
            uris = selection.uris.map(Uri::parse),
            batchId = prefs.getString(KEY_BATCH_ID, null),
            savedCount = saved.size,
            usedLegacyOrder = usedLegacyOrder,
            unavailableCount = selection.unavailableCount
        )
    }

    internal data class UriRestoreSelection(
        val uris: List<String>,
        val unavailableCount: Int
    )

    internal companion object {
        internal fun restoreUrisAtomically(
            saved: List<String>,
            canRead: (String) -> Boolean
        ): UriRestoreSelection {
            val available = saved.filter { raw ->
                runCatching { canRead(raw) }.getOrDefault(false)
            }
            val unavailableCount = saved.size - available.size
            // Never turn a multi-file retry into a silent partial send.
            return if (unavailableCount == 0) {
                UriRestoreSelection(available, 0)
            } else {
                UriRestoreSelection(emptyList(), unavailableCount)
            }
        }

        const val PREFERENCES_NAME = "eshare_pending_send"
        const val KEY_ORDERED_URIS = "uris_ordered"
        const val KEY_LEGACY_URIS = "uris"
        const val KEY_BATCH_ID = "batch_id"
    }
}
