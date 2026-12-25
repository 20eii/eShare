package com.eshare.app

import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Coordinates per-file incoming deduplication and dispatch without owning
 * Activity, peer-session, storage, or UI state.
 */
internal object EShareIncomingTransferRouter {

    fun route(
        input: DataInputStream,
        byteCount: Long,
        relayRequired: Boolean,
        bufferSize: Int = 64 * 1024,
        claim: () -> Boolean?,
        release: () -> Unit,
        onCompletedDuplicate: () -> Unit = {},
        onConcurrentDuplicate: () -> Unit = {},
        relay: ((OutputStream) -> Unit) -> Unit,
        receiveLocally: () -> Unit
    ) {
        when (claim()) {
            true -> {
                EShareIncomingRelayStreamer.drainExactly(input, byteCount, bufferSize)
                onCompletedDuplicate()
                return
            }
            null -> {
                EShareIncomingRelayStreamer.drainExactly(input, byteCount, bufferSize)
                onConcurrentDuplicate()
                throw IOException("File yang sama sedang diproses. Coba ulang setelah proses pertama selesai.")
            }
            false -> Unit
        }

        try {
            if (relayRequired) {
                EShareIncomingRelayRouter.route(input, byteCount, bufferSize, relay)
            } else {
                receiveLocally()
            }
        } finally {
            release()
        }
    }
}
