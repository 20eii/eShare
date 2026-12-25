package com.eshare.app

import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Small session contract keeps cancellation ownership independently testable.
 */
internal interface EShareOutgoingSession {
    fun disconnect()
}

/**
 * Owns the cancellable resources for one outgoing batch without retaining UI.
 */
internal class EShareOutgoingSendControl {
    @Volatile
    var session: EShareOutgoingSession? = null
        private set

    @Volatile
    var sourceStream: InputStream? = null
        private set

    @Volatile
    var workerThread: Thread? = null
        private set

    @Volatile
    var cancellation: AtomicBoolean? = null
        private set

    @Synchronized
    fun begin(session: EShareOutgoingSession, cancellation: AtomicBoolean) {
        check(this.cancellation == null) { "An outgoing transfer is already active." }
        this.session = session
        this.cancellation = cancellation
        sourceStream = null
        workerThread = null
    }

    fun attachWorker(thread: Thread) {
        workerThread = thread
        if (isCancelled()) thread.interrupt()
    }

    fun attachSource(stream: InputStream): Boolean {
        sourceStream = stream
        if (isCancelled()) {
            closeSource(stream)
            if (sourceStream === stream) sourceStream = null
            return false
        }
        return true
    }

    fun detachSource(stream: InputStream) {
        if (sourceStream === stream) sourceStream = null
    }

    fun isCancelled(): Boolean = cancellation?.get() == true

    /**
     * Signals cancellation before touching blocking resources. Returns the
     * session that was active so the owner can update its own session pointer.
     */
    @Synchronized
    fun cancel(): EShareOutgoingSession? {
        cancellation?.set(true)
        val activeWorker = workerThread
        val activeSource = sourceStream
        val activeSession = session
        activeWorker?.interrupt()
        if (activeSource != null) {
            try {
                Thread({ closeSource(activeSource) }, "eShare-Cancel-Source")
                    .apply { isDaemon = true }
                    .start()
            } catch (error: RuntimeException) {
                // Still disconnect below: closing the session is the fallback
                // that unblocks the worker if the source-close helper cannot start.
                EShareDiagnosticLog.record(
                    "send-cancel",
                    "Unable to start source-close helper; falling back to session disconnect",
                    error
                )
            }
        }
        runCatching { activeSession?.disconnect() }
        return activeSession
    }

    @Synchronized
    fun finish(expectedCancellation: AtomicBoolean) {
        if (cancellation !== expectedCancellation) return
        sourceStream?.let(::closeSource)
        sourceStream = null
        workerThread = null
        session = null
        cancellation = null
    }

    private fun closeSource(stream: InputStream) {
        runCatching { stream.close() }
    }
}
