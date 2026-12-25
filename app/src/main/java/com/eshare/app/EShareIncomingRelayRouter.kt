package com.eshare.app

import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Keeps the incoming TCP frame aligned when a targeted relay cannot finish.
 * The caller supplies the actual peer send operation; this class owns only
 * payload accounting and draining, not Activity, session, or UI state.
 */
internal object EShareIncomingRelayRouter {

    fun route(
        input: DataInputStream,
        byteCount: Long,
        bufferSize: Int = 64 * 1024,
        send: (writePayload: (OutputStream) -> Unit) -> Unit
    ) {
        require(byteCount >= 0L) { "byteCount must not be negative" }
        var remaining = byteCount
        try {
            send { output ->
                val copied = EShareIncomingRelayStreamer.copyExactly(
                    input = input,
                    output = output,
                    byteCount = remaining,
                    bufferSize = bufferSize
                )
                remaining -= copied
            }
        } catch (error: Exception) {
            val copyFailure = error as? EShareIncomingRelayStreamer.CopyException
            if (copyFailure != null) {
                remaining = (remaining - copyFailure.bytesRead).coerceAtLeast(0L)
            }
            EShareIncomingRelayStreamer.drainExactly(
                input = input,
                byteCount = remaining,
                bufferSize = bufferSize
            )
            throw SharingSession.TargetRouteException(
                "Penerima terputus atau gagal menerima. File tidak dialihkan ke perangkat lain."
            )
        }
    }
}
