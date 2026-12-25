package com.eshare.app

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.lang.ref.WeakReference

/**
 * Stable listener instance retained by SharingSession.
 *
 * Incoming file callbacks are handled by the application-owned transfer runtime.
 * Other UI notifications are weakly forwarded to the currently attached Activity.
 */
internal class EShareSessionListenerBridge(
    private val incomingFileHandler: ((String, String, Long, DataInputStream) -> Unit)? = null,
    private val incomingFileFromHandler: ((SharingSession, String, String, Long, DataInputStream) -> Unit)? = null,
    private val hostSessions: MutableSet<SharingSession>? = null,
    private val application: EShareApplication? = null
) : SharingSession.Listener {
    @Volatile
    private var current = WeakReference<SharingSession.Listener>(null)
    @Volatile private var joinedSessionTaskKey: String? = null

    @Synchronized
    fun attach(listener: SharingSession.Listener) {
        current = WeakReference(listener)
    }

    @Synchronized
    fun detach(listener: SharingSession.Listener?) {
        if (listener != null && current.get() === listener) {
            current = WeakReference(null)
        }
    }

    override fun onConnected(session: SharingSession) {
        if (session.isHostSide) hostSessions?.add(session)
        val taskKey = "session:${session.peerId}"
        if (!session.isHostSide) joinedSessionTaskKey = taskKey
        application?.setForegroundTask(taskKey, "Terhubung ke Sharing Area. Menjaga koneksi tetap aktif.")
        current.get()?.onConnected(session)
    }

    override fun onIncomingFile(name: String, mime: String, size: Long, input: DataInputStream) {
        val handler = incomingFileHandler
        if (handler != null) {
            handler(name, mime, size, input)
            return
        }
        val target = current.get()
        if (target != null) {
            target.onIncomingFile(name, mime, size, input)
        } else {
            drainDetachedPayload(input, size)
            throw IOException("Tampilan penerima sedang dibuat ulang. Kirim ulang file setelah layar siap.")
        }
    }

    override fun onIncomingFileFrom(
        session: SharingSession,
        name: String,
        mime: String,
        size: Long,
        input: DataInputStream
    ) {
        val handler = incomingFileFromHandler
        if (handler != null) {
            handler(session, name, mime, size, input)
            return
        }
        val target = current.get()
        if (target != null) {
            target.onIncomingFileFrom(session, name, mime, size, input)
        } else {
            drainDetachedPayload(input, size)
            throw IOException("Tampilan penerima sedang dibuat ulang. Kirim ulang file setelah layar siap.")
        }
    }

    override fun onIncomingBatchComplete(fileCount: Int, totalBytes: Long) {
        current.get()?.onIncomingBatchComplete(fileCount, totalBytes)
    }

    override fun onIncomingBatchCompleteFrom(
        session: SharingSession,
        fileCount: Int,
        totalBytes: Long
    ) {
        current.get()?.onIncomingBatchCompleteFrom(session, fileCount, totalBytes)
    }

    override fun onIncomingBatchFailedFrom(session: SharingSession, fileCount: Int, error: String) {
        current.get()?.onIncomingBatchFailedFrom(session, fileCount, error)
    }

    override fun onPeerDisconnected(session: SharingSession, cause: Throwable?) {
        if (session.isHostSide) hostSessions?.remove(session)
        application?.clearForegroundTask("session:${session.peerId}")
        current.get()?.onPeerDisconnected(session, cause)
    }

    override fun onPeerIdentity(session: SharingSession, peerId: String, displayName: String) {
        current.get()?.onPeerIdentity(session, peerId, displayName)
    }

    override fun onMembersChanged(session: SharingSession, members: List<SharingSession.PeerInfo>) {
        current.get()?.onMembersChanged(session, members)
    }

    override fun onSharingEvent(session: SharingSession, event: String, deviceName: String) {
        current.get()?.onSharingEvent(session, event, deviceName)
    }

    override fun onHostAcceptFailed(cause: Throwable) {
        application?.hostRuntime?.handleAcceptLoopFailure(cause)
        current.get()?.onHostAcceptFailed(cause)
    }

    override fun onDisconnected(cause: Throwable?) {
        joinedSessionTaskKey?.let { application?.clearForegroundTask(it) }
        joinedSessionTaskKey = null
        current.get()?.onDisconnected(cause)
    }

    private fun drainDetachedPayload(input: DataInputStream, byteCount: Long) {
        if (byteCount < 0L) throw IOException("Ukuran payload tidak valid.")
        var remaining = byteCount
        val buffer = ByteArray(BUFFER_SIZE)
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) throw EOFException("Koneksi terputus saat membersihkan payload.")
            if (read == 0) continue
            remaining -= read
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
