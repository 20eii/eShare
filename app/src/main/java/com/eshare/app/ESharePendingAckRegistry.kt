package com.eshare.app

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks batch acknowledgements for one persistent transfer session.
 * Keeps the existing replacement, completion, and shutdown semantics.
 */
internal class ESharePendingAckRegistry {
    private val pending = ConcurrentHashMap<String, CompletableFuture<String>>()

    fun register(id: String, ack: CompletableFuture<String>) {
        pending[id] = ack
    }

    fun take(id: String): CompletableFuture<String>? = pending.remove(id)

    fun remove(id: String) {
        pending.remove(id)
    }

    fun failAll(cause: Throwable?) {
        pending.values.forEach {
            it.completeExceptionally(cause ?: IOException("Koneksi ditutup."))
        }
        pending.clear()
    }
}
