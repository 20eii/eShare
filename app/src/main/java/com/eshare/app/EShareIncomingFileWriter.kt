package com.eshare.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream

/**
 * Persists incoming transfer payloads using application-scoped storage access.
 * The caller remains responsible for session ownership and UI/history callbacks.
 */
internal class EShareIncomingFileWriter(
    context: Context,
    private val pendingRecovery: ESharePendingReceiveRecovery
) {
    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver
    private val receiveNameLock = Any()

    fun receive(
        input: DataInputStream,
        name: String,
        size: Long,
        mime: String,
        onProgress: ((Int, Double) -> Unit)? = null,
        onTransferStatus: ((Int, Long, Long, Double) -> Unit)? = null,
        diagnosticTag: String = ""
    ): Pair<Uri, String> {
        EShareIncomingFilePolicy.requireValidSize(size)
        val safeName = EShareIncomingFilePolicy.safeDisplayName(name)
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/eShare"
        val values = ContentValues().apply {
            if (mime.isNotBlank()) put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        // Keep consuming the complete TCP payload after storage errors so the next
        // frame remains aligned and the session can report a normal batch failure.
        var uri: Uri? = null
        var chosenName = safeName
        var output: OutputStream? = null
        var storageFailure: Exception? = null
        try {
            val storage = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val reserveBytes = 5L * 1024L * 1024L
            if (storage.availableBytes < reserveBytes || size > storage.availableBytes - reserveBytes) {
                throw IOException("Ruang penyimpanan tidak cukup untuk menerima $safeName.")
            }

            // Serialize name-check + insert across concurrent incoming peer sessions.
            val dot = safeName.lastIndexOf('.').takeIf { it > 0 } ?: safeName.length
            val baseName = safeName.substring(0, dot)
            val extension = safeName.substring(dot)
            synchronized(receiveNameLock) {
                var suffix = 1
                while (true) {
                    val queryName = chosenName
                    val exists = EShareTimedStorageCall.call("Pemeriksaan nama $queryName") {
                        val cursor = resolver.query(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                            "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?",
                            arrayOf(relativePath, queryName), null
                        ) ?: throw IOException("Tidak bisa memeriksa nama file tujuan $queryName")
                        cursor.use { it.moveToFirst() }
                    }
                    if (!exists) break
                    chosenName = "$baseName ($suffix)$extension"
                    suffix++
                }
                values.put(MediaStore.Downloads.DISPLAY_NAME, chosenName)
                val insertName = chosenName
                uri = EShareTimedStorageCall.call(
                    "Pembuatan file $insertName",
                    lateResultCleanup = { lateUri: Uri ->
                        runCatching { resolver.delete(lateUri, null, null) }
                    }
                ) {
                    resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("Tidak bisa membuat file $insertName di Download/eShare")
                }
                pendingRecovery.remember(uri ?: throw IOException("URI file sementara tidak tersedia"))
            }
            val destinationUri = uri ?: throw IOException("URI tujuan $chosenName tidak tersedia")
            output = EShareTimedStorageCall.call(
                "Pembukaan file tujuan $chosenName",
                lateResultCleanup = { lateOutput: OutputStream -> runCatching { lateOutput.close() } }
            ) {
                BufferedOutputStream(
                    resolver.openOutputStream(destinationUri)
                        ?: throw IOException("Tidak bisa membuka file tujuan $chosenName"),
                    BUFFER_SIZE
                )
            }
        } catch (e: Exception) {
            storageFailure = e
        }

        try {
            val buffer = ByteArray(BUFFER_SIZE)
            var remaining = size
            var received = 0L
            var socketReadNanos = 0L
            var bufferedWriteNanos = 0L
            var flushNanos = 0L
            var closeNanos = 0L
            var finalizeNanos = 0L
            val transferStartedAt = System.nanoTime()
            var lastSpeedSampleAt = SystemClock.elapsedRealtime()
            var lastSpeedSampleBytes = 0L
            var lastDiagnosticSampleAt = lastSpeedSampleAt
            var lastDiagnosticSampleBytes = 0L
            while (remaining > 0L) {
                val readStartedAt = System.nanoTime()
                val read = try {
                    input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                } finally {
                    socketReadNanos += System.nanoTime() - readStartedAt
                }
                if (read < 0) throw EOFException("Koneksi putus di tengah file $safeName")
                if (read == 0) continue
                if (storageFailure == null) {
                    try {
                        val destination = output ?: throw IOException("Stream tujuan $safeName tidak tersedia.")
                        val writeStartedAt = System.nanoTime()
                        try {
                            destination.write(buffer, 0, read)
                        } finally {
                            bufferedWriteNanos += System.nanoTime() - writeStartedAt
                        }
                    } catch (e: Exception) {
                        storageFailure = e
                        val failedOutput = output
                        output = null
                        if (failedOutput != null) {
                            Thread({ runCatching { failedOutput.close() } }, "eShare-Receive-Stream-Cleanup")
                                .apply { isDaemon = true; start() }
                        }
                    }
                }
                remaining -= read
                received += read
                val now = SystemClock.elapsedRealtime()
                val diagnosticIntervalMs = now - lastDiagnosticSampleAt
                if (diagnosticIntervalMs >= DIAGNOSTIC_SAMPLE_INTERVAL_MS || remaining == 0L) {
                    val sampleBytes = received - lastDiagnosticSampleBytes
                    val rateBytesPerSecond = if (diagnosticIntervalMs > 0L) {
                        sampleBytes * 1000L / diagnosticIntervalMs
                    } else 0L
                    EShareDiagnosticLog.record(
                        "receive-rate",
                        "${diagnosticTag} bytes=$received deltaBytes=$sampleBytes intervalMs=$diagnosticIntervalMs rateBytesPerSec=$rateBytesPerSecond"
                    )
                    lastDiagnosticSampleAt = now
                    lastDiagnosticSampleBytes = received
                }
                if (now - lastSpeedSampleAt >= PROGRESS_INTERVAL_MS || remaining == 0L) {
                    val intervalMs = (now - lastSpeedSampleAt).coerceAtLeast(1L)
                    val speed = (received - lastSpeedSampleBytes) * 1000.0 / intervalMs
                    val percent = if (size > 0L) {
                        ((received.toDouble() / size.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                    } else 100
                    try {
                        onProgress?.invoke(percent, speed)
                    } catch (e: Exception) {
                        Log.w("eShare-Transfer", "Callback progres penerimaan gagal; transfer tetap dilanjutkan.", e)
                    }
                    try {
                        onTransferStatus?.invoke(percent, received, size, speed)
                    } catch (e: Exception) {
                        Log.w("eShare-Transfer", "Pembaruan tampilan progres gagal; transfer tetap dilanjutkan.", e)
                    }
                    lastSpeedSampleAt = now
                    lastSpeedSampleBytes = received
                }
            }

            if (storageFailure == null) {
                try {
                    val completedOutput = output
                    if (completedOutput != null) {
                        val flushStartedAt = System.nanoTime()
                        try {
                            EShareTimedStorageCall.call("Flush file $safeName") { completedOutput.flush() }
                        } finally {
                            flushNanos += System.nanoTime() - flushStartedAt
                        }
                        val closeStartedAt = System.nanoTime()
                        try {
                            EShareTimedStorageCall.call("Penutupan file $safeName") { completedOutput.close() }
                        } finally {
                            closeNanos += System.nanoTime() - closeStartedAt
                        }
                    }
                    output = null
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    val savedUri = uri ?: throw IOException("URI penyimpanan $safeName tidak tersedia")
                    val finalizeStartedAt = System.nanoTime()
                    val updated = try {
                        EShareTimedStorageCall.call(
                            "Penyelesaian penyimpanan $safeName",
                            lateResultCleanup = {
                                if (runCatching { resolver.delete(savedUri, null, null) > 0 }.getOrDefault(false)) {
                                    pendingRecovery.forget(savedUri)
                                }
                            }
                        ) {
                            resolver.update(savedUri, doneValues, null, null)
                        }
                    } finally {
                        finalizeNanos += System.nanoTime() - finalizeStartedAt
                    }
                    if (updated <= 0) throw IOException("Tidak bisa menyelesaikan penyimpanan $safeName")
                    pendingRecovery.forget(savedUri)
                    val totalNanos = System.nanoTime() - transferStartedAt
                    EShareDiagnosticLog.record(
                        "receive-stage",
                        "${diagnosticTag} bytes=$received socketReadMs=${socketReadNanos / 1_000_000L} bufferedWriteMs=${bufferedWriteNanos / 1_000_000L} flushMs=${flushNanos / 1_000_000L} closeMs=${closeNanos / 1_000_000L} finalizeMs=${finalizeNanos / 1_000_000L} streamAndSaveMs=${totalNanos / 1_000_000L}"
                    )
                    return savedUri to chosenName
                } catch (e: Exception) {
                    storageFailure = e
                }
            }
            throw IOException(
                "Gagal menyimpan $safeName: ${storageFailure?.message ?: "penyimpanan tidak tersedia"}",
                storageFailure
            )
        } catch (e: Exception) {
            val failedOutput = output
            output = null
            if (failedOutput != null) {
                Thread({ runCatching { failedOutput.close() } }, "eShare-Receive-Final-Cleanup")
                    .apply { isDaemon = true; start() }
            }
            uri?.let { failedUri -> pendingRecovery.deleteFailed(failedUri) }
            throw e
        }
    }

    private companion object {
        const val BUFFER_SIZE = 1024 * 1024
        const val DIAGNOSTIC_SAMPLE_INTERVAL_MS = 1_000L
        const val PROGRESS_INTERVAL_MS = 500L
    }
}
