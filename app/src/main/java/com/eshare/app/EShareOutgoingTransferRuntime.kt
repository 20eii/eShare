package com.eshare.app

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-owned outgoing batch coordinator.
 *
 * It owns the worker, source streams, metadata reads, session send/ACK wait,
 * queue recovery and history updates. UI observation is weak: no Activity is
 * captured by the transfer thread or retained by this runtime.
 */
internal class EShareOutgoingTransferRuntime(
    context: Context,
    private val control: EShareOutgoingSendControl,
    private val receivedFiles: MutableList<EShareReceivedFile>,
    private val transferIds: AtomicLong
) {
    private val appContext = context.applicationContext
    private val metadataReader = EShareOutgoingFileMetadataReader(appContext)
    private val sourceOpener = EShareOutgoingSourceOpener(appContext)
    private val fileStreamer = EShareOutgoingFileStreamer()
    private val pendingQueue = ESharePendingSendQueue(appContext)
    private val observerLock = Any()
    private var observerRef = WeakReference<Observer>(null)
    @Volatile private var activeWorker: Thread? = null
    @Volatile private var activeBatch = false
    @Volatile private var lastFailedResult: Result? = null

    data class Request(
        val session: SharingSession,
        val uris: List<Uri>,
        val targetPeerId: String?,
        val senderName: String,
        val recipientName: String,
        val transferTimestamp: Long,
        val batchId: String,
        val directSession: Boolean
    )

    data class Result(
        val success: Boolean,
        val cancelled: Boolean,
        val message: String,
        val restoredUris: List<Uri>,
        val targetPeerId: String?,
        val directSession: SharingSession?,
        val nextBatchId: String
    )

    interface Observer {
        fun onSendingChanged(sending: Boolean)
        fun onOutgoingProgress(item: EShareReceivedFile, percent: Int, message: String)
        fun onOutgoingItemsChanged()
        fun onOutgoingStatus(message: String)
        fun onOutgoingFinished(result: Result)
    }

    val isSending: Boolean get() = activeBatch

    fun attach(observer: Observer) {
        synchronized(observerLock) { observerRef = WeakReference(observer) }
        notifyObserver { it.onSendingChanged(activeBatch) }
        if (activeBatch) notifyObserver { it.onOutgoingItemsChanged() }
        lastFailedResult?.let { failed ->
            notifyObserver { it.onOutgoingFinished(failed) }
        }
    }

    fun detach(observer: Observer?) {
        synchronized(observerLock) {
            if (observerRef.get() === observer) observerRef.clear()
        }
    }

    /**
     * A failed result is retained until an Activity has applied it to its UI.
     * This prevents replay after rotation while preserving recovery if the
     * previous Activity was destroyed before its UI callback could run.
     */
    fun acknowledgeFailureResult(result: Result): Boolean =
        synchronized(observerLock) {
            if (lastFailedResult != result) return@synchronized false
            lastFailedResult = null
            true
        }

    @Synchronized
    fun start(request: Request): Boolean {
        if (activeBatch || request.uris.isEmpty() || !request.session.isConnected()) return false
        val cancellation = AtomicBoolean(false)
        lastFailedResult = null
        control.begin(request.session, cancellation)
        activeBatch = true
        (appContext as? EShareApplication)?.setForegroundTask("outgoing", "Mengirim file ke perangkat...")
        notifyObserver { it.onSendingChanged(true) }
        val worker = Thread({ runBatch(request, cancellation) }, "eShare-outgoing-batch")
            .apply { isDaemon = true }
        activeWorker = worker
        control.attachWorker(worker)
        try {
            worker.start()
        } catch (error: RuntimeException) {
            // If Android cannot create the worker thread, release every
            // process-owned transfer/foreground marker before returning control
            // to the Activity, which restores the original selected URI queue.
            Log.e("eShare-Transfer", "Unable to start outgoing worker thread", error)
            EShareDiagnosticLog.record("send-worker", "Outgoing worker thread could not be started", error)
            control.finish(cancellation)
            activeWorker = null
            activeBatch = false
            (appContext as? EShareApplication)?.clearForegroundTask("outgoing")
            notifyObserver { it.onSendingChanged(false) }
            return false
        }
        return true
    }

    fun cancel(): SharingSession? = control.cancel() as? SharingSession

    private fun runBatch(request: Request, cancellation: AtomicBoolean) {
        var items: List<EShareReceivedFile> = emptyList()
        var totalSent = 0L
        var nextBatchId = request.batchId
        var result: Result? = null
        try {
            if (cancellation.get()) throw IOException("Pengiriman dibatalkan.")
            val infos = request.uris.map { uri ->
                if (cancellation.get()) throw IOException("Pengiriman dibatalkan.")
                metadataReader.read(uri)
            }
            if (infos.any { it.size < 0L }) throw IOException("Ukuran file tidak diketahui. Pilih file lain.")
            val totalSize = infos.fold(0L) { total, info ->
                if (Long.MAX_VALUE - total < info.size) {
                    throw IOException("Total ukuran file terlalu besar untuk dihitung dengan aman.")
                }
                total + info.size
            }
            items = infos.map { info ->
                EShareReceivedFile(
                    info.name, info.size, info.mime, null, request.senderName,
                    outgoing = true, id = transferIds.incrementAndGet(),
                    status = "Mengirim", progress = 0, timestamp = request.transferTimestamp,
                    senderName = request.senderName, recipientName = request.recipientName
                )
            }
            synchronized(receivedFiles) { receivedFiles.addAll(items) }
            persistHistory()
            notifyObserver { it.onOutgoingItemsChanged() }

            var lastSpeedSampleAt = SystemClock.elapsedRealtime()
            var lastSpeedSampleBytes = 0L
            val outgoing = request.uris.mapIndexed { index, uri ->
                val info = infos[index]
                SharingSession.OutgoingFile(info.name, info.mime, info.size) { output ->
                    val stream = sourceOpener.open(uri, info.name, cancellation)
                    if (!control.attachSource(stream)) throw IOException("Pengiriman dibatalkan.")
                    try {
                        stream.use { input ->
                            fileStreamer.write(
                                input = input,
                                output = output,
                                expectedBytes = info.size,
                                displayName = info.name,
                                cancelled = cancellation,
                                onBytesSent = { bytes -> totalSent += bytes },
                                onProgress = { fileSent ->
                                    val now = SystemClock.elapsedRealtime()
                                    val intervalMs = (now - lastSpeedSampleAt).coerceAtLeast(1L)
                                    val speed = (totalSent - lastSpeedSampleBytes) * 1000.0 / intervalMs
                                    val percent = if (totalSize > 0L) {
                                        ((totalSent.toDouble() / totalSize.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                                    } else 100
                                    val remaining = (totalSize - totalSent).coerceAtLeast(0L)
                                    val eta = if (speed > 0.0) (remaining / speed).toLong() else 0L
                                    val item = items[index]
                                    item.progress = if (info.size > 0L) {
                                        ((fileSent.toDouble() / info.size.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                                    } else 100
                                    item.receivedBytes = fileSent.coerceIn(0L, info.size.coerceAtLeast(0L))
                                    item.speed = speed
                                    val progressMessage = "Mengirim " + info.name + " • " + percent + "% • " + formatBytes(totalSent) + " / " + formatBytes(totalSize) + "\nBaca & kirim: " + formatSpeed(speed) + " • Sisa: " + formatDuration(eta)
                                    (appContext as? EShareApplication)?.updateForegroundTask("outgoing", progressMessage)
                                    notifyObserver { it.onOutgoingProgress(item, percent, progressMessage) }
                                    lastSpeedSampleAt = now
                                    lastSpeedSampleBytes = totalSent
                                },
                                onStageMetrics = { readNanos, writeNanos, totalNanos ->
                                    EShareDiagnosticLog.record(
                                        "send-stage",
                                        "fileIndex=${index + 1} bytes=${info.size} sourceReadMs=${readNanos / 1_000_000L} outputWriteMs=${writeNanos / 1_000_000L} streamMs=${totalNanos / 1_000_000L}"
                                    )
                                },
                                diagnosticTag = "batchId=${request.batchId} fileIndex=${index + 1}"
                            )
                        }
                    } finally {
                        control.detachSource(stream)
                        runCatching { stream.close() }
                    }
                }
            }

            request.session.sendBatch(
                outgoing, request.targetPeerId, request.senderName, request.recipientName,
                request.transferTimestamp, request.batchId
            )
            items.forEach {
                it.status = "Selesai"
                it.progress = 100
                it.speed = 0.0
            }
            nextBatchId = UUID.randomUUID().toString()
            val queueCleared = pendingQueue.persist(emptyList(), nextBatchId)
            if (!queueCleared) {
                EShareDiagnosticLog.record(
                    "send-queue",
                    "WARNING: receiver acknowledged success, but the previous retry queue could not be cleared"
                )
            }
            request.uris.filter { uri ->
                uri.scheme == "file" && (uri.path ?: "").startsWith(
                    File(appContext.cacheDir, "manager-send").absolutePath + File.separator
                )
            }.forEach { uri -> runCatching { File(uri.path!!).delete() } }
            EShareDiagnosticLog.record(
                "send",
                "Sender received success ACK for ${outgoing.size} file(s), bytes=$totalSent"
            )
            result = Result(
                true, false,
                if (queueCleared) {
                    "Penerima sudah menyimpan ${outgoing.size} file."
                } else {
                    "Penerima sudah menyimpan ${outgoing.size} file, tetapi antrean retry lama gagal dibersihkan. Jangan kirim ulang file yang sama; periksa riwayat penerima terlebih dahulu."
                },
                emptyList(), null, null, nextBatchId
            )
        } catch (error: Exception) {
            Log.e("eShare-Transfer", "Sender batch failed; sessionConnected=${request.session.isConnected()} fileCount=${items.size}", error)
            EShareDiagnosticLog.record(
                "send-failed",
                "Sender batch failed; sessionConnected=${request.session.isConnected()} fileCount=${items.size}",
                error
            )
            items.forEach {
                if (it.status == "Mengirim") {
                    it.status = if (cancellation.get()) "Dibatalkan" else "Perlu dicek"
                }
                it.speed = 0.0
            }
            if (!pendingQueue.persist(request.uris, request.batchId)) {
                EShareDiagnosticLog.record("send-queue", "WARNING: failed send queue restore was not persisted")
            }
            val message = if (cancellation.get()) {
                "Pengiriman dibatalkan. Sebagian file mungkin sudah tersimpan; periksa riwayat penerima sebelum mengirim ulang. Pilihan file tetap dipertahankan."
            } else {
                "Pengiriman tidak terkonfirmasi: ${error.message}. Sebagian file mungkin sudah tersimpan; periksa riwayat penerima sebelum mengirim ulang. Pilihan file tetap dipertahankan."
            }
            result = Result(
                false, cancellation.get(), message, request.uris,
                request.targetPeerId, if (request.directSession) request.session else null,
                request.batchId
            )
        } finally {
            runCatching { persistHistory() }.onFailure { error ->
                EShareDiagnosticLog.record("history", "Outgoing history persistence failed; transfer lifecycle continues", error)
            }
            control.finish(cancellation)
            (appContext as? EShareApplication)?.clearForegroundTask("outgoing")
            activeWorker = null
            activeBatch = false
            val completed = result ?: Result(
                false, cancellation.get(), "Pengiriman berhenti tanpa hasil yang terkonfirmasi.",
                request.uris, request.targetPeerId,
                if (request.directSession) request.session else null, request.batchId
            )
            if (!completed.success) lastFailedResult = completed
            notifyObserver { it.onSendingChanged(false) }
            notifyObserver { it.onOutgoingItemsChanged() }
            notifyObserver { it.onOutgoingStatus(completed.message) }
            notifyObserver { it.onOutgoingFinished(completed) }
        }
    }

    private fun persistHistory() {
        val cutoff = System.currentTimeMillis() - HISTORY_RETENTION_MS
        val history = org.json.JSONArray()
        synchronized(receivedFiles) {
            receivedFiles.removeAll { it.timestamp < cutoff }
            receivedFiles.forEach { item ->
                val savedStatus = if (item.status == "Mengirim" || item.status == "Menerima") "Terputus" else item.status
                history.put(
                    org.json.JSONObject()
                        .put("name", item.name)
                        .put("size", item.size)
                        .put("mime", item.mime)
                        .put("source", item.source)
                        .put("outgoing", item.outgoing)
                        .put("status", savedStatus)
                        .put("timestamp", item.timestamp)
                        .put("senderName", item.senderName)
                        .put("recipientName", item.recipientName)
                )
            }
        }
        appContext.getSharedPreferences("eshare_sharing_history", Context.MODE_PRIVATE)
            .edit().putString("items", history.toString()).apply()
    }

    private inline fun notifyObserver(block: (Observer) -> Unit) {
        val observer = synchronized(observerLock) { observerRef.get() } ?: return
        try {
            block(observer)
        } catch (error: Exception) {
            EShareDiagnosticLog.record("send-ui", "Outgoing observer failed; transfer continues", error)
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB", "PB")
        var value = bytes.toDouble()
        var index = -1
        do { value /= 1024.0; index++ } while (value >= 1024.0 && index < units.lastIndex)
        return String.format(Locale.US, "%.1f %s", value, units[index]).replace('.', ',')
    }

    private fun formatSpeed(bytesPerSecond: Double): String =
        String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0)).replace('.', ',')

    private fun formatDuration(seconds: Long): String = when {
        seconds <= 0L -> "—"
        seconds < 60L -> "${seconds} dtk"
        seconds < 3600L -> "${seconds / 60} mnt"
        else -> "${seconds / 3600} jam ${(seconds % 3600) / 60} mnt"
    }

    private companion object {
        const val HISTORY_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    }
}
