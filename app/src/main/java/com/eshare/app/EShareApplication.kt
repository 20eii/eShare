package com.eshare.app

import android.app.Application
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-scoped owner for live peer sessions. Activity instances only expose
 * the current state to their UI; recreating a screen does not replace this owner.
 */
internal class EShareApplication : Application() {
    val sessionRegistry = EShareSessionRegistry<SharingSession>()
    val outgoingSendControl = EShareOutgoingSendControl()
    val hostRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { EShareHostRuntime(this, sessionRegistry) }
    val outgoingTransferRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareOutgoingTransferRuntime(
            this,
            outgoingSendControl,
            incomingTransferRuntime.receivedFiles,
            incomingTransferRuntime.transferIdCounter
        )
    }
    val incomingTransferRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareIncomingTransferRuntime(this, sessionRegistry)
    }
    val sessionListenerBridge by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareSessionListenerBridge(
            incomingFileHandler = { name, mime, size, input ->
                incomingTransferRuntime.handleIncomingFile(
                    name, mime, size, input, "Perangkat", "Perangkat", System.currentTimeMillis()
                )
            },
            incomingFileFromHandler = { session, name, mime, size, input ->
                incomingTransferRuntime.handleIncomingFileFrom(session, name, mime, size, input)
            },
            hostSessions = sessionRegistry.hostSessions
        )
    }
}

/**
 * Thread-safe registry shared by every Activity instance in this process.
 * The primary joined session and host peer set have one process-level owner.
 */
internal class EShareSessionRegistry<T : Any> {
    @Volatile
    var primarySession: T? = null

    val hostSessions: MutableSet<T> = ConcurrentHashMap.newKeySet()
}
