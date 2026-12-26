package com.eshare.app

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Streams exactly the byte count announced in the transfer frame.
 *
 * This component owns source-read timeout handling, but not the source stream
 * lifecycle; the caller closes the stream after this method returns.
 */
internal class EShareOutgoingFileStreamer(
    private val sourceIdleTimeoutMs: Long = DEFAULT_SOURCE_IDLE_TIMEOUT_MS,
    private val watchdogPollMs: Long = DEFAULT_WATCHDOG_POLL_MS
) {
    init {
        require(sourceIdleTimeoutMs > 0L)
        require(watchdogPollMs > 0L)
    }

    @Throws(IOException::class)
    fun write(
        input: InputStream,
        output: OutputStream,
        expectedBytes: Long,
        displayName: String,
        cancelled: AtomicBoolean,
        onBytesSent: (Int) -> Unit,
        onProgress: (Long) -> Unit,
        onStageMetrics: ((readNanos: Long, writeNanos: Long, totalNanos: Long) -> Unit)? = null,
        diagnosticTag: String = ""
    ) {
        if (expectedBytes < 0L) throw IOException("Ukuran file $displayName tidak valid.")
        if (cancelled.get()) throw IOException("Pengiriman dibatalkan.")

        val worker = Thread.currentThread()
        val active = AtomicBoolean(true)
        val timedOut = AtomicBoolean(false)
        val lastReadAt = AtomicLong(System.nanoTime())
        val watchdog = Thread({
            try {
                while (active.get() && !cancelled.get()) {
                    Thread.sleep(watchdogPollMs)
                    val idleMs = (System.nanoTime() - lastReadAt.get()) / 1_000_000L
                    if (active.get() && idleMs >= sourceIdleTimeoutMs) {
                        timedOut.set(true)
                        runCatching { input.close() }
                        worker.interrupt()
                        break
                    }
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }, "eShare-source-read-watchdog").apply { isDaemon = true }
        watchdog.start()

        try {
            val buffer = ByteArray(BUFFER_SIZE)
            var sent = 0L
            var readNanos = 0L
            var writeNanos = 0L
            val transferStartedAt = System.nanoTime()
            var lastProgressAt = transferStartedAt
            var lastDiagnosticSampleAt = transferStartedAt
            var lastDiagnosticSampleBytes = 0L
            while (sent < expectedBytes) {
                if (cancelled.get()) throw IOException("Pengiriman dibatalkan.")
                if (timedOut.get()) throw sourceTimeout(displayName)

                val readStartedAt = System.nanoTime()
                val read = try {
                    input.read(buffer, 0, minOf(buffer.size.toLong(), expectedBytes - sent).toInt())
                } catch (error: IOException) {
                    if (timedOut.get()) throw sourceTimeout(displayName, error)
                    throw error
                } finally {
                    readNanos += System.nanoTime() - readStartedAt
                }
                lastReadAt.set(System.nanoTime())
                if (timedOut.get()) throw sourceTimeout(displayName)
                if (read < 0) {
                    throw EOFException("File $displayName berakhir sebelum ukuran yang diumumkan.")
                }
                if (read == 0) continue
                if (cancelled.get()) throw IOException("Pengiriman dibatalkan.")

                val writeStartedAt = System.nanoTime()
                try {
                    output.write(buffer, 0, read)
                } finally {
                    writeNanos += System.nanoTime() - writeStartedAt
                }
                sent += read
                onBytesSent(read)

                val now = System.nanoTime()
                val diagnosticElapsedNanos = now - lastDiagnosticSampleAt
                if (diagnosticElapsedNanos >= DIAGNOSTIC_SAMPLE_INTERVAL_NANOS || sent == expectedBytes) {
                    val sampleBytes = sent - lastDiagnosticSampleBytes
                    val rateBytesPerSecond = if (diagnosticElapsedNanos > 0L) {
                        sampleBytes * 1_000_000_000L / diagnosticElapsedNanos
                    } else 0L
                    EShareDiagnosticLog.record(
                        "send-rate",
                        "${diagnosticTag} bytes=$sent deltaBytes=$sampleBytes intervalMs=${diagnosticElapsedNanos / 1_000_000L} rateBytesPerSec=$rateBytesPerSecond"
                    )
                    lastDiagnosticSampleAt = now
                    lastDiagnosticSampleBytes = sent
                }
                val elapsedMs = (now - lastProgressAt) / 1_000_000L
                if (elapsedMs >= PROGRESS_INTERVAL_MS || sent == expectedBytes) {
                    onProgress(sent)
                    lastProgressAt = now
                }
            }
            val totalNanos = System.nanoTime() - transferStartedAt
            runCatching { onStageMetrics?.invoke(readNanos, writeNanos, totalNanos) }
        } finally {
            active.set(false)
            watchdog.interrupt()
        }
    }

    private fun sourceTimeout(displayName: String, cause: Throwable? = null) =
        IOException("Pembacaan sumber $displayName tidak aktif selama ${sourceIdleTimeoutMs / 1000L} detik.", cause)

    private companion object {
        const val BUFFER_SIZE = 1024 * 1024
        const val PROGRESS_INTERVAL_MS = 300L
        const val DIAGNOSTIC_SAMPLE_INTERVAL_NANOS = 1_000_000_000L
        const val DEFAULT_SOURCE_IDLE_TIMEOUT_MS = 120_000L
        const val DEFAULT_WATCHDOG_POLL_MS = 5_000L
    }
}
