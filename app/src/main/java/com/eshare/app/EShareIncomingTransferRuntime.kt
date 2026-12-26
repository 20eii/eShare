package com.eshare.app

import android.content.Context
import android.net.Uri
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

/**
 * Application-owned incoming transfer coordinator.
 *
 * The session reader calls this coordinator directly. File persistence, relay,
 * deduplication and history updates therefore continue even if no Activity is
 * attached. UI observation is weak and never owns the transfer operation.
 */
internal class EShareIncomingTransferRuntime(
    context: Context,
    private val sessions: EShareSessionRegistry<SharingSession>
) {
    private val appContext = context.applicationContext
    private val observerLock = Any()
    private var observerRef = WeakReference<Observer>(null)

    interface Observer {
        fun onIncomingStarted(item: EShareReceivedFile)
        fun onIncomingProgress(
            item: EShareReceivedFile,
            percent: Int,
            speed: Double,
            receivedBytes: Long,
            totalBytes: Long
        )
        fun onIncomingChanged(item: EShareReceivedFile)
        fun onIncomingStateChanged()
    }

    val receivedFiles: MutableList<EShareReceivedFile> = mutableListOf()
    val transferIdCounter = AtomicLong(1L)

    val pendingRecovery by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ESharePendingReceiveRecovery(appContext)
    }

    val fileWriter by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareIncomingFileWriter(appContext, pendingRecovery)
    }

    val dedupe by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareTransferDedupe(appContext)
    }

    @Synchronized
    fun attach(observer: Observer) {
        synchronized(observerLock) { observerRef = WeakReference(observer) }
        notifyObserver { it.onIncomingStateChanged() }
    }

    @Synchronized
    fun detach(observer: Observer?) {
        synchronized(observerLock) {
            if (observerRef.get() === observer) observerRef.clear()
        }
    }

    fun handleIncomingFileFrom(
        session: SharingSession,
        name: String,
        mime: String,
        size: Long,
        input: DataInputStream
    ) {
        val targetId = session.incomingTargetPeerId
        val fileIndex = session.incomingFileIndex
        val transferKey = "${session.incomingBatchId}:$fileIndex".take(256)
        val relayRequired = sessions.hostSessions.contains(session) && targetId != "host"

        EShareIncomingTransferRouter.route(
            input = input,
            byteCount = size,
            relayRequired = relayRequired,
            claim = { dedupe.claim(transferKey) },
            release = { dedupe.release(transferKey) },
            onCompletedDuplicate = {
                EShareDiagnosticLog.record("receive", "Duplicate completed file skipped id=$transferKey")
            },
            onConcurrentDuplicate = {
                EShareDiagnosticLog.record("receive", "Concurrent duplicate file rejected id=$transferKey")
            },
            relay = { writePayload ->
                val target = sessions.hostSessions.firstOrNull {
                    it.peerId == targetId && it.isConnected()
                } ?: throw IOException("Perangkat tujuan sudah terputus.")
                target.sendBatch(
                    listOf(SharingSession.OutgoingFile(name, mime, size) { output ->
                        writePayload(output)
                    }),
                    senderName = session.incomingSenderName,
                    recipientName = target.remotePeerName,
                    transferTimestamp = session.incomingTransferTimestamp,
                    batchId = "$transferKey:relay"
                )
                if (!dedupe.markComplete(transferKey)) {
                    throw IOException("File sudah diteruskan, tetapi penanda deduplikasi relay gagal disimpan.")
                }
                EShareDiagnosticLog.record("relay", "Targeted file relayed id=$transferKey size=$size")
            },
            receiveLocally = {
                receiveLocally(
                    name, mime, size, input,
                    session.incomingSenderName,
                    session.incomingRecipientName,
                    session.incomingTransferTimestamp,
                    transferKey
                )
            }
        )
    }

    fun handleIncomingFile(
        name: String,
        mime: String,
        size: Long,
        input: DataInputStream,
        senderName: String,
        recipientName: String,
        transferTimestamp: Long
    ) {
        receiveLocally(name, mime, size, input, senderName, recipientName, transferTimestamp, null)
    }

    private fun receiveLocally(
        name: String,
        mime: String,
        size: Long,
        input: DataInputStream,
        senderName: String,
        recipientName: String,
        transferTimestamp: Long,
        dedupeKey: String?
    ) {
        val safeName = EShareIncomingFilePolicy.safeDisplayName(name)
        EShareDiagnosticLog.record("receive", "Incoming file started size=$size mime=$mime")
        val item = EShareReceivedFile(
            safeName, size, mime, null, senderName,
            outgoing = false,
            id = transferIdCounter.incrementAndGet(),
            status = "Menerima",
            progress = 0,
            timestamp = transferTimestamp,
            senderName = senderName,
            recipientName = recipientName
        )
        val foregroundTaskKey = "incoming:${item.id}"
        var payloadConsumerStarted = false
        try {
            (appContext as? EShareApplication)?.setForegroundTask(foregroundTaskKey, "Menerima ${safeName}...")
            synchronized(receivedFiles) { receivedFiles.add(item) }
            persistHistorySafely()
            notifyObserver { it.onIncomingStarted(item) }

            // From this point the file writer owns consuming exactly `size` bytes,
            // including draining the payload when storage setup or writes fail.
            payloadConsumerStarted = true
            val savedFile = fileWriter.receive(
                input = input,
                name = safeName,
                size = size,
                mime = mime,
                onTransferStatus = { percent, received, total, speed ->
                    item.progress = percent
                    item.speed = speed
                    item.receivedBytes = received
                    val remaining = (total - received).coerceAtLeast(0L)
                    val etaSeconds = if (speed > 0.0) (remaining / speed).toLong().coerceAtLeast(0L) else -1L
                    val etaText = when {
                        etaSeconds < 0L -> "menghitung sisa waktu..."
                        etaSeconds >= 3600L -> "sisa ~" + (etaSeconds / 3600) + "j " + ((etaSeconds % 3600) / 60) + "m"
                        etaSeconds >= 60L -> "sisa ~" + (etaSeconds / 60) + " menit"
                        else -> "sisa ~" + etaSeconds + " detik"
                    }
                    val speedText = if (speed > 0.0) String.format("%.1f MB/s", speed / 1048576.0) else "menghitung kecepatan..."
                    (appContext as? EShareApplication)?.updateForegroundTask(
                        foregroundTaskKey,
                        "Menerima " + safeName + " • " + percent + "% • " + speedText + " • " + etaText
                    )
                    notifyObserver { it.onIncomingProgress(item, percent, speed, received, total) }
                },
                diagnosticTag = "batchFile=$dedupeKey"
            )
            item.uri = savedFile.first
            item.name = savedFile.second
            item.status = "Selesai"
            item.progress = 100
            item.receivedBytes = size
            item.speed = 0.0
            EShareDiagnosticLog.record("receive", "File persisted successfully size=$size mime=$mime")
            if (dedupeKey != null && !dedupe.markComplete(dedupeKey)) {
                EShareDiagnosticLog.record(
                    "receive",
                    "WARNING: file saved but dedupe marker was not persisted id=$dedupeKey"
                )
            }
            persistHistorySafely()
            notifyObserver { it.onIncomingChanged(item) }
        } catch (error: Exception) {
            // If setup failed before the writer took ownership, consume the payload
            // here so the persistent TCP reader remains aligned for the next frame.
            if (!payloadConsumerStarted) {
                try {
                    EShareIncomingRelayStreamer.drainExactly(input, size)
                } catch (drainError: Exception) {
                    error.addSuppressed(drainError)
                }
            }
            item.status = "Gagal"
            item.speed = 0.0
            persistHistorySafely()
            notifyObserver { it.onIncomingChanged(item) }
            throw error
        } finally {
            (appContext as? EShareApplication)?.clearForegroundTask(foregroundTaskKey)
        }
    }

    private fun persistHistorySafely() {
        try {
            persistHistory()
        } catch (error: Exception) {
            EShareDiagnosticLog.record(
                "receive-history",
                "Unable to persist receive history; transfer continues",
                error
            )
        }
    }

    private fun persistHistory() {
        val cutoff = System.currentTimeMillis() - HISTORY_RETENTION_MS
        val history = org.json.JSONArray()
        synchronized(receivedFiles) {
            receivedFiles.removeAll { it.timestamp < cutoff }
            receivedFiles.forEach { item ->
                val savedStatus = if (item.status == "Mengirim" || item.status == "Menerima") {
                    "Terputus"
                } else item.status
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
            EShareDiagnosticLog.record("receive-ui", "Incoming transfer observer failed; transfer continues", error)
        }
    }

    private companion object {
        const val HISTORY_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    }
}
