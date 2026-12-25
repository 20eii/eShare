package com.eshare.app

import android.content.Context

/**
 * Persistent and in-flight receive deduplication for transfer batches.
 *
 * Claim results preserve the Activity contract:
 * true  = already completed,
 * null  = another session is currently receiving the same item,
 * false = this caller owns the receive claim.
 */
internal class EShareTransferDedupe(context: Context) {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val inFlight = mutableSetOf<String>()

    fun claim(key: String): Boolean? = synchronized(lock) {
        val completed = appContext
            .getSharedPreferences("eshare_received_dedupe", Context.MODE_PRIVATE)
            .getStringSet("completed", emptySet())
            .orEmpty()
        when {
            completed.contains(key) -> true
            !inFlight.add(key) -> null
            else -> false
        }
    }

    fun release(key: String) {
        synchronized(lock) {
            inFlight.remove(key)
        }
    }

    fun markComplete(key: String): Boolean = synchronized(lock) {
        val prefs = appContext.getSharedPreferences(
            "eshare_received_dedupe",
            Context.MODE_PRIVATE
        )
        val completed = prefs.getStringSet("completed", emptySet())
            .orEmpty()
            .toMutableSet()
        completed.add(key)
        // Keep the persistent ledger bounded.
        while (completed.size > MAX_COMPLETED_IDS) {
            completed.remove(completed.first())
        }
        // Synchronous commit reports whether the dedupe marker is durable.
        prefs.edit().putStringSet("completed", completed).commit()
    }

    private companion object {
        const val MAX_COMPLETED_IDS = 2000
    }
}
