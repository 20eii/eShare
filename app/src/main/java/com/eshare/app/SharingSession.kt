package com.eshare.app

import android.net.Network
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * One persistent, full-duplex TCP session.
 *
 * Each peer owns an independent reader, writer lock and ACK map. Session-aware
 * receive callbacks preserve the origin connection so the host can safely route
 * data and membership events without guessing which peer produced a callback.
 */
internal class SharingSession private constructor(
    private val socket: Socket,
    private val listener: Listener,
    val peerId: String = UUID.randomUUID().toString(),
    private val hostSide: Boolean = false,
    private val onClosed: (() -> Unit)? = null
) : EShareOutgoingSession {
    val isHostSide: Boolean get() = hostSide
    data class PeerInfo(val id: String, val name: String)
    class TargetRouteException(message: String) : IOException(message)

    interface Listener {
        fun onConnected(session: SharingSession)
        @Throws(IOException::class)
        fun onIncomingFile(name: String, mime: String, size: Long, input: DataInputStream)
        fun onIncomingBatchComplete(fileCount: Int, totalBytes: Long)
        fun onDisconnected(cause: Throwable?)
        fun onPeerDisconnected(session: SharingSession, cause: Throwable?) { onDisconnected(cause) }
        fun onPeerIdentity(session: SharingSession, peerId: String, displayName: String) = Unit
        fun onMembersChanged(session: SharingSession, members: List<PeerInfo>) = Unit
        fun onSharingEvent(session: SharingSession, event: String, deviceName: String) = Unit
        fun onIncomingBatchFailedFrom(session: SharingSession, fileCount: Int, error: String) = Unit

        /** Host accept-loop failures are not peer disconnect events. */
        fun onHostAcceptFailed(cause: Throwable) = Unit

        /** Origin-aware callback; legacy listeners remain source-compatible. */
        @Throws(IOException::class)
        fun onIncomingFileFrom(
            session: SharingSession,
            name: String,
            mime: String,
            size: Long,
            input: DataInputStream
        ) = onIncomingFile(name, mime, size, input)

        /** Origin-aware batch completion callback. */
        fun onIncomingBatchCompleteFrom(
            session: SharingSession,
            fileCount: Int,
            totalBytes: Long
        ) = onIncomingBatchComplete(fileCount, totalBytes)
    }

    data class OutgoingFile(
        val name: String,
        val mime: String,
        val size: Long,
        val writeTo: (DataOutputStream) -> Unit
    )

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream(), BUFFER_SIZE))
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), BUFFER_SIZE))
    private val writerLock = Any()
    // Antrean batch adil dan berbatas waktu; tidak menahan writerLock saat menunggu ACK.
    private val batchLock = java.util.concurrent.locks.ReentrantLock(true)
    private val closed = AtomicBoolean(false)
    private val closedLatch = CountDownLatch(1)
    private val handshakeLatch = CountDownLatch(1)
    @Volatile private var handshakeComplete = false
    private val pendingAcks = ESharePendingAckRegistry()
    @Volatile var remotePeerId: String = ""
        private set
    @Volatile var localPeerId: String = peerId
        private set
    @Volatile var remotePeerName: String = "Perangkat"
        private set
    @Volatile var incomingTargetPeerId: String = "host"
        private set
    @Volatile var incomingBatchId: String = ""
        private set
    @Volatile var incomingFileIndex: Int = 0
        private set
    @Volatile var incomingSenderName: String = "Perangkat"
        private set
    @Volatile var incomingRecipientName: String = "Perangkat"
        private set
    @Volatile var incomingTransferTimestamp: Long = System.currentTimeMillis()
        private set
    @Volatile private var localDeviceName: String = "Android"

    init {
        socket.tcpNoDelay = true
        socket.keepAlive = true
        // Request larger kernel buffers for sustained local-hotspot transfers.
        // Keep these best-effort: unsupported devices must retain normal sockets.
        runCatching { socket.sendBufferSize = SOCKET_BUFFER_SIZE }
        runCatching { socket.receiveBufferSize = SOCKET_BUFFER_SIZE }
        // Batasi koneksi yang belum menyelesaikan handshake agar socket mentah
        // tidak bisa menahan reader thread tanpa batas.
        socket.soTimeout = HANDSHAKE_TIMEOUT_MS
    }

    private fun start(deviceName: String = "Android") {
        localDeviceName = deviceName.ifBlank { "Android" }.take(80)
        EShareDiagnosticLog.record("session", "Persistent socket session started")
        EShareDiagnosticLog.record(
            "socket-info",
            "local=${socket.localAddress.hostAddress}:${socket.localPort} remote=${socket.inetAddress.hostAddress}:${socket.port} sendBuffer=${runCatching { socket.sendBufferSize }.getOrDefault(-1)} receiveBuffer=${runCatching { socket.receiveBufferSize }.getOrDefault(-1)} tcpNoDelay=${socket.tcpNoDelay} keepAlive=${socket.keepAlive}"
        )
        if (!hostSide) {
            synchronized(writerLock) {
                output.writeUTF(CMD_HELLO)
                output.writeUTF(deviceName.ifBlank { "Android" }.take(80))
                output.flush()
            }
        }
        Thread({ readLoop() }, "eShare-session-reader").apply { isDaemon = true; start() }
    }

    fun sendMembers(members: List<PeerInfo>) {
        if (closed.get() || !hostSide || remotePeerId.isBlank()) return
        synchronized(writerLock) {
            check(!closed.get()) { "Perangkat sudah terputus." }
            output.writeUTF(CMD_MEMBERS)
            output.writeInt(members.size.coerceAtMost(MAX_PEERS))
            members.take(MAX_PEERS).forEach {
                output.writeUTF(it.id.take(128))
                output.writeUTF(it.name.take(80))
            }
            output.flush()
        }
    }

    /** Host broadcasts membership events to every connected device in the area. */
    fun sendSharingEvent(event: String, deviceName: String) {
        if (closed.get() || !hostSide || remotePeerId.isBlank()) return
        synchronized(writerLock) {
            if (closed.get()) return
            output.writeUTF(CMD_EVENT)
            output.writeUTF(event.take(24))
            output.writeUTF(deviceName.ifBlank { "Perangkat" }.take(80))
            output.flush()
        }
    }

    @Throws(Exception::class)
    fun sendBatch(
        files: List<OutgoingFile>,
        targetPeerId: String? = null,
        senderName: String = "Perangkat",
        recipientName: String = "Perangkat",
        transferTimestamp: Long = System.currentTimeMillis(),
        batchId: String? = null
    ) {
        check(!closed.get()) { "Sharing Area sudah terputus." }
        // Validasi dilakukan sebelum header apa pun ditulis agar input invalid
        // tidak memutus sesi TCP yang sebenarnya masih sehat.
        EShareOutgoingFramePolicy.requireValidFiles(files, MAX_FILES)
        val loggedTotalBytes = EShareOutgoingFramePolicy.loggedTotalBytes(files)
        // Satu batch per sesi. Antrean fair mencegah pengirim lain menunggu
        // tanpa batas di monitor writer; timeout antrean tidak memutus sesi sehat.
        val acquired = try {
            batchLock.tryLock(ACK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Menunggu giliran transfer dibatalkan.", e)
        }
        if (!acquired) {
            throw IOException("Antrean transfer terlalu lama menunggu. Coba kirim kembali.")
        }
        try {
            val id = batchId?.takeIf { it.isNotBlank() && it.length <= 128 } ?: UUID.randomUUID().toString()
            val ack = CompletableFuture<String>()
            // Catat sebelum mendaftarkan ACK agar kegagalan logger tidak meninggalkan
            // future yatim di pendingAcks.
            EShareDiagnosticLog.record("send", "Batch started id=$id files=${files.size} bytes=$loggedTotalBytes")
            pendingAcks.register(id, ack)
        // Jika penulisan berhenti sebelum seluruh frame ter-flush, socket tidak
        // boleh dipakai lagi: peer masih menunggu sisa payload batch ini.
        var payloadComplete = false
        try {
            val lastPayloadActivity = AtomicLong(System.nanoTime())
            val watchdogActive = AtomicBoolean(true)
            val payloadWriterThread = Thread.currentThread()
            val payloadWatchdog = Thread({
                try {
                    while (watchdogActive.get() && !closed.get()) {
                        Thread.sleep(PAYLOAD_IDLE_CHECK_MS)
                        val idleMs = TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - lastPayloadActivity.get()
                        )
                        if (watchdogActive.get() && idleMs >= PAYLOAD_IDLE_TIMEOUT_MS) {
                            val timeout = IOException(
                                "Transfer tidak menunjukkan aktivitas selama ${PAYLOAD_IDLE_TIMEOUT_MS / 1000} detik. Koneksi ditutup agar sesi tidak menggantung."
                            )
                            EShareDiagnosticLog.record("send", "Payload write idle timeout id=$id idleMs=$idleMs", timeout)
                            closeInternal(timeout)
                            payloadWriterThread.interrupt()
                            break
                        }
                    }
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }, "eShare-payload-watchdog").apply { isDaemon = true }
            payloadWatchdog.start()
            val payloadStartedAt = System.nanoTime()
            try {
                synchronized(writerLock) {
                    check(!closed.get()) { "Sharing Area sudah terputus." }
                    if (!hostSide && !targetPeerId.isNullOrBlank()) {
                        output.writeUTF(CMD_TARGET)
                        output.writeUTF(targetPeerId.take(128))
                    }
                    output.writeUTF(CMD_TRANSFER_META)
                    output.writeUTF(senderName.ifBlank { "Perangkat" }.take(80))
                    output.writeUTF(recipientName.ifBlank { "Perangkat" }.take(80))
                    output.writeLong(transferTimestamp)
                    output.writeUTF(CMD_BATCH)
                    output.writeUTF(id)
                    output.writeInt(files.size)
                    // Perbarui aktivitas pada setiap operasi tulis file. Jika pembacaan
                    // sumber atau penulisan socket macet, watchdog menutup socket.
                    val payloadOutput = DataOutputStream(object : java.io.OutputStream() {
                        override fun write(value: Int) {
                            lastPayloadActivity.set(System.nanoTime())
                            output.write(value)
                        }

                        override fun write(buffer: ByteArray, offset: Int, length: Int) {
                            lastPayloadActivity.set(System.nanoTime())
                            output.write(buffer, offset, length)
                        }

                        override fun flush() {
                            lastPayloadActivity.set(System.nanoTime())
                            output.flush()
                        }
                    })
                    for (file in files) {
                        output.writeUTF(file.name)
                        output.writeLong(file.size)
                        output.writeUTF(file.mime)
                        file.writeTo(payloadOutput)
                    }
                    output.flush()
                    payloadComplete = true
                }
            } finally {
                watchdogActive.set(false)
                payloadWatchdog.interrupt()
            }
            val payloadElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - payloadStartedAt)
            Log.i(TAG, "Batch payload flushed id=$id files=${files.size}; waiting for receiver ACK")
            EShareDiagnosticLog.record("send-stage", "payloadFlushed id=$id files=${files.size} bytes=$loggedTotalBytes payloadMs=$payloadElapsedMs")
            val ackWaitStartedAt = System.nanoTime()
            val response = ack.get(ACK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val ackWaitMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - ackWaitStartedAt)
            EShareDiagnosticLog.record("send-stage", "ackReceived id=$id result=$response ackWaitMs=$ackWaitMs")
            Log.i(TAG, "Batch ACK completed id=$id result=$response")
            if (response != ACK_OK) throw IOException("Penerima menolak batch: $response")
        } catch (e: java.util.concurrent.TimeoutException) {
            val timeout = IOException("Penerima tidak memberi konfirmasi dalam 180 detik. Koneksi ditutup agar transfer berikutnya tidak salah sinkron.", e)
            EShareDiagnosticLog.record("send", "Batch ACK timed out; closing session id=$id", timeout)
            closeInternal(timeout)
            throw timeout
        } catch (e: Throwable) {
            EShareDiagnosticLog.record("send", "Batch send/ACK failed id=$id", e)
            if (!payloadComplete) {
                val interrupted = IOException(
                    "Penulisan batch terhenti sebelum payload lengkap. Koneksi ditutup agar data berikutnya tidak salah dibaca.",
                    e
                )
                closeInternal(interrupted)
            }
            throw e
            } finally {
                pendingAcks.remove(id)
            }
        } finally {
            batchLock.unlock()
        }
    }

    private fun readLoop() {
        var failure: Throwable? = null
        try {
            while (!closed.get()) {
                val command = input.readUTF()
                val expectedHandshake = if (hostSide) CMD_HELLO else CMD_WELCOME
                if (!handshakeComplete && command != expectedHandshake) {
                    throw IOException("Perintah diterima sebelum handshake selesai.")
                }
                when (command) {
                    CMD_HELLO -> {
                        if (!hostSide) throw IOException("Handshake HELLO tidak valid.")
                        remotePeerName = input.readUTF().take(80).ifBlank { "Perangkat" }
                        remotePeerId = peerId
                        synchronized(writerLock) {
                            output.writeUTF(CMD_WELCOME)
                            output.writeUTF(peerId)
                            output.writeUTF(localDeviceName)
                            output.flush()
                        }
                        if (handshakeComplete) throw IOException("Handshake HELLO duplikat.")
                        handshakeComplete = true
                        socket.soTimeout = 0
                        listener.onConnected(this)
                        listener.onPeerIdentity(this, remotePeerId, remotePeerName)
                        handshakeLatch.countDown()
                    }
                    CMD_WELCOME -> {
                        if (hostSide) throw IOException("Handshake WELCOME tidak valid.")
                        localPeerId = input.readUTF().take(128)
                        remotePeerId = "host"
                        remotePeerName = input.readUTF().take(80).ifBlank { "Host" }
                        if (handshakeComplete) throw IOException("Handshake WELCOME duplikat.")
                        handshakeComplete = true
                        socket.soTimeout = 0
                        listener.onConnected(this)
                        listener.onPeerIdentity(this, localPeerId, remotePeerName)
                        handshakeLatch.countDown()
                    }
                    CMD_MEMBERS -> {
                        if (hostSide) throw IOException("Daftar anggota hanya boleh dikirim host.")
                        val count = input.readInt()
                        if (count !in 0..MAX_PEERS) throw IOException("Jumlah anggota tidak valid.")
                        val members = ArrayList<PeerInfo>(count)
                        repeat(count) {
                            members.add(PeerInfo(input.readUTF().take(128), input.readUTF().take(80)))
                        }
                        listener.onMembersChanged(this, members)
                    }
                    CMD_EVENT -> {
                        if (hostSide) throw IOException("Event area hanya boleh dikirim host.")
                        val event = input.readUTF().take(24)
                        val deviceName = input.readUTF().take(80).ifBlank { "Perangkat" }
                        listener.onSharingEvent(this, event, deviceName)
                    }
                    CMD_TARGET -> {
                        if (!hostSide) throw IOException("Target hanya boleh ditentukan pengirim anggota.")
                        incomingTargetPeerId = input.readUTF().take(128)
                    }
                    CMD_TRANSFER_META -> {
                        incomingSenderName = input.readUTF().take(80).ifBlank { "Perangkat" }
                        incomingRecipientName = input.readUTF().take(80).ifBlank { "Perangkat" }
                        incomingTransferTimestamp = input.readLong().takeIf { it > 0L } ?: System.currentTimeMillis()
                    }
                    CMD_BATCH -> receiveBatch()
                    CMD_ACK -> {
                        val id = input.readUTF()
                        val result = input.readUTF()
                        val waiter = pendingAcks.take(id)
                        Log.i(TAG, "ACK received id=$id result=$result matched=${waiter != null}")
                        EShareDiagnosticLog.record("ack", "ACK received id=$id result=$result matched=${waiter != null}")
                        waiter?.complete(result)
                    }
                    CMD_PING -> synchronized(writerLock) {
                        output.writeUTF(CMD_PONG)
                        output.flush()
                    }
                    CMD_PONG -> Unit
                    CMD_CLOSE -> {
                        failure = IOException("Perangkat lain meninggalkan Sharing Area.")
                        break
                    }
                    else -> throw IOException("Perintah sesi tidak dikenal: $command")
                }
            }
        } catch (e: EOFException) {
            failure = e
            if (!closed.get()) {
                Log.w(TAG, "Peer closed the persistent transfer socket (EOF)", e)
                EShareDiagnosticLog.record("socket-eof", "Peer closed persistent transfer socket", e)
            }
        } catch (e: Throwable) {
            if (!closed.get()) {
                failure = e
                Log.e(TAG, "Session reader failed; closing persistent transfer socket", e)
                EShareDiagnosticLog.record("reader-failed", "Session reader failed; socket will close", e)
            }
        } finally {
            closeInternal(failure)
        }
    }

    private fun receiveBatch() {
        val id = input.readUTF()
        if (id.isBlank() || id.length > 128) throw IOException("ID batch tidak valid.")
        incomingBatchId = id
        val count = input.readInt()
        EShareDiagnosticLog.record("receive", "Batch header received id=$id files=$count")
        EShareIncomingFramePolicy.requireValidFileCount(count, MAX_FILES)
        var total = 0L
        var routeFailure: String? = null
        for (index in 1..count) {
            incomingFileIndex = index
            val name = input.readUTF()
            val size = input.readLong()
            val mime = input.readUTF()
            EShareIncomingFramePolicy.requireValidFileSize(size)
            EShareIncomingFramePolicy.requireWithinBatchLimit(total, size)
            if (routeFailure != null) {
                drainExactly(input, size)
            } else {
                try {
                    listener.onIncomingFileFrom(this, name, mime, size, input)
                } catch (e: TargetRouteException) {
                    // Callback relay wajib menghabiskan payload file sebelum melempar.
                    routeFailure = e.message ?: "Perangkat tujuan tidak tersedia."
                } catch (e: IOException) {
                    // Receiver lokal menghabiskan sisa payload file saat storage gagal.
                    // Tandai batch gagal, tetapi drain file berikutnya agar framing
                    // protokol tetap sinkron dan ACK ERROR tetap dapat dikirim.
                    routeFailure = e.message ?: "Penerimaan file gagal."
                    EShareDiagnosticLog.record("receive", "File rejected; draining remaining batch payload", e)
                }
            }
            // Total hanya untuk statistik batch. Saturasi agar ukuran file besar
            // tidak menyebabkan overflow setelah payload selesai dibaca.
            total = EShareIncomingFramePolicy.addToBatchTotal(total, size)
        }
        synchronized(writerLock) {
            output.writeUTF(CMD_ACK)
            output.writeUTF(id)
            output.writeUTF(routeFailure?.let { "ERROR: $it" } ?: ACK_OK)
            output.flush()
        }
        Log.i(TAG, "ACK sent id=$id files=$count bytes=$total success=${routeFailure == null}")
        EShareDiagnosticLog.record("ack", "ACK sent id=$id files=$count bytes=$total success=${routeFailure == null}")
        // ACK sudah dikirim. Kegagalan callback UI/riwayat tidak boleh
        // menutup socket yang masih sehat atau meninggalkan target batch lama.
        try {
            if (routeFailure == null) {
                listener.onIncomingBatchCompleteFrom(this, count, total)
            } else {
                listener.onIncomingBatchFailedFrom(this, count, routeFailure!!)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Batch notification callback failed; keeping session alive", e)
            EShareDiagnosticLog.record("receive", "Batch notification callback failed after ACK", e)
        } finally {
            incomingTargetPeerId = "host"
            incomingBatchId = ""
            incomingFileIndex = 0
        }
    }

    private fun drainExactly(stream: DataInputStream, byteCount: Long) {
        var remaining = byteCount
        val buffer = ByteArray(BUFFER_SIZE)
        while (remaining > 0L) {
            val read = stream.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) throw EOFException("Koneksi putus saat membersihkan payload transfer.")
            if (read == 0) continue
            remaining -= read
        }
    }

    override fun disconnect() {
        closeInternal(IOException("Anda keluar dari Sharing Area."))
    }

    private fun closeInternal(cause: Throwable?) {
        if (!closed.compareAndSet(false, true)) return
        EShareDiagnosticLog.record("socket-close", "Closing session socket", cause)
        try { socket.close() } catch (_: Exception) { }
        pendingAcks.failAll(cause)
        closedLatch.countDown()
        handshakeLatch.countDown()
        // Disconnect notification is secondary to socket cleanup. A history/UI
        // callback failure must not escape closeInternal and mask the original
        // transport error or interrupt cleanup initiated by send/receive workers.
        try {
            onClosed?.invoke()
        } catch (e: Exception) {
            Log.w(TAG, "Session close hook failed", e)
        }
        try {
            listener.onPeerDisconnected(this, cause)
        } catch (e: Exception) {
            Log.w(TAG, "Peer-disconnect callback failed after socket cleanup", e)
            runCatching {
                EShareDiagnosticLog.record("disconnect-callback", "Peer-disconnect callback failed", e)
            }
        }
    }

    fun isConnected(): Boolean = handshakeComplete && !closed.get() && socket.isConnected && !socket.isClosed

    private fun awaitClosed() {
        try { closedLatch.await() } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    companion object {
        private const val TAG = "eShare-Session"
        private const val BUFFER_SIZE = 1024 * 1024
        private const val SOCKET_BUFFER_SIZE = 4 * 1024 * 1024
        private const val MAX_FILES = 1000
        private const val ACK_TIMEOUT_SECONDS = 180L
        private const val HANDSHAKE_TIMEOUT_MS = 15_000
        private const val PAYLOAD_IDLE_TIMEOUT_MS = 120_000L
        private const val PAYLOAD_IDLE_CHECK_MS = 5_000L
        private const val CMD_BATCH = "BATCH"
        private const val CMD_ACK = "ACK"
        private const val CMD_PING = "PING"
        private const val CMD_PONG = "PONG"
        private const val CMD_CLOSE = "CLOSE"
        private const val CMD_HELLO = "HELLO"
        private const val CMD_WELCOME = "WELCOME"
        private const val CMD_MEMBERS = "MEMBERS"
        private const val CMD_EVENT = "EVENT"
        private const val CMD_TARGET = "TARGET"
        private const val CMD_TRANSFER_META = "TRANSFER_META"
        private const val MAX_PEERS = 32
        private const val ACK_OK = "OK"

        /**
         * Host accepts peers concurrently; each peer has independent I/O state.
         */
        fun host(server: ServerSocket, listener: Listener, deviceName: String = "Android") {
            val activePeers = java.util.concurrent.atomic.AtomicInteger(0)
            Thread({
                while (!server.isClosed) {
                    try {
                        val peer = server.accept()
                        if (activePeers.incrementAndGet() > MAX_PEERS) {
                            activePeers.decrementAndGet()
                            runCatching { peer.close() }
                            continue
                        }
                        try {
                            SharingSession(
                                peer,
                                listener,
                                hostSide = true,
                                onClosed = { activePeers.decrementAndGet() }
                            ).start(deviceName)
                        } catch (error: Throwable) {
                            activePeers.decrementAndGet()
                            runCatching { peer.close() }
                            throw error
                        }
                    } catch (e: Throwable) {
                        if (!server.isClosed) {
                            Log.e(TAG, "Host accept failed", e)
                            listener.onHostAcceptFailed(e)
                        }
                        break
                    }
                }
            }, "eShare-session-accept").apply { isDaemon = true; start() }
        }

        @Throws(IOException::class)
        fun join(
            network: Network,
            host: String,
            port: Int,
            listener: Listener,
            deviceName: String = "Android"
        ): SharingSession {
            val peer = Socket()
            try {
                network.bindSocket(peer)
                peer.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                return joinConnectedSocket(peer, listener, deviceName)
            } catch (e: Throwable) {
                // Binding/connect can fail before the connected socket is handed
                // to the shared handshake path.
                runCatching { peer.close() }
                throw e
            }
        }

        /**
         * Join over Wi-Fi Direct without binding to Android's default Network.
         * The socket is explicitly bound to the local IPv4 address on the P2P
         * interface before connecting to the Group Owner.
         */
        @Throws(IOException::class)
        fun joinP2p(
            groupOwnerAddress: InetAddress,
            port: Int,
            listener: Listener,
            deviceName: String = "Android"
        ): SharingSession {
            val peer = EShareP2pSocketProbe.openClientSocket(
                groupOwnerAddress,
                port,
                CONNECT_TIMEOUT_MS
            )
            return joinConnectedSocket(peer, listener, deviceName)
        }

        @Throws(IOException::class)
        private fun joinConnectedSocket(
            peer: Socket,
            listener: Listener,
            deviceName: String
        ): SharingSession {
            try {
                val session = SharingSession(peer, listener)
                session.start(deviceName)
                val completed = try {
                    session.handshakeLatch.await(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    session.disconnect()
                    throw IOException("Handshake Sharing Area dibatalkan.", e)
                }
                if (!completed || !session.isConnected()) {
                    session.disconnect()
                    throw IOException("Host tidak menyelesaikan handshake Sharing Area dalam batas waktu.")
                }
                return session
            } catch (e: Throwable) {
                // A failed handshake must not leak the connected P2P socket.
                runCatching { peer.close() }
                throw e
            }
        }

        private const val CONNECT_TIMEOUT_MS = 15_000
    }
}
