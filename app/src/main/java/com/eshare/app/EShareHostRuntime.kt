package com.eshare.app

import android.net.wifi.WifiManager
import android.util.Log
import java.lang.ref.WeakReference
import java.net.ServerSocket

/** Process-owned owner for the hotspot lease, TCP listener and host peer sessions. */
internal class EShareHostRuntime(
    private val sessions: EShareSessionRegistry<SharingSession>
) {
    private val lock = Any()
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    @Volatile private var server: ServerSocket? = null
    @Volatile private var hosting = false
    @Volatile private var starting = false
    @Volatile private var generation = 0L
    private var observer = WeakReference<Observer>(null)
    data class HostInvite(val ssid: String, val password: String, val securityType: Int, val payload: String)
    @Volatile private var activeInvite: HostInvite? = null
    val invite: HostInvite? get() = activeInvite
    fun publishInvite(value: HostInvite) { activeInvite = value }

    interface Observer {
        fun onHostStarted()
        fun onHostFailed(message: String)
    }

    val isHosting: Boolean get() = hosting
    val isStarting: Boolean get() = starting
    val hotspotReservation: WifiManager.LocalOnlyHotspotReservation?
        get() = synchronized(lock) { reservation }
    val serverSocket: ServerSocket? get() = server

    fun attach(value: Observer) {
        synchronized(lock) { observer = WeakReference(value) }
        if (hosting) notifyObserver { it.onHostStarted() }
    }

    fun detach(value: Observer?) {
        synchronized(lock) {
            if (observer.get() === value) observer.clear()
        }
    }

    fun start(
        hotspot: WifiManager.LocalOnlyHotspotReservation,
        listener: SharingSession.Listener,
        deviceName: String,
        port: Int
    ): Boolean {
        val token: Long
        synchronized(lock) {
            if (hosting || starting) return false
            reservation = hotspot
            starting = true
            token = ++generation
        }
        Thread({
            var created: ServerSocket? = null
            try {
                val listeningServer = ServerSocket(port)
                created = listeningServer
                val accepted = synchronized(lock) {
                    if (generation != token || reservation !== hotspot || !starting) false
                    else {
                        server = listeningServer
                        starting = false
                        hosting = true
                        true
                    }
                }
                if (!accepted) {
                    runCatching { listeningServer.close() }
                    return@Thread
                }
                EShareDiagnosticLog.record("host", "Application-owned Sharing Area server started")
                notifyObserver { it.onHostStarted() }
                SharingSession.host(listeningServer, listener, deviceName)
            } catch (error: Exception) {
                val shouldNotify = synchronized(lock) {
                    if (generation != token) false else {
                        server = null
                        starting = false
                        hosting = false
                        reservation = null
                        true
                    }
                }
                runCatching { created?.close() }
                runCatching { hotspot.close() }
                Log.e("eShare-Host", "Failed to start application-owned host server", error)
                EShareDiagnosticLog.record("host", "Application-owned host server failed", error)
                if (shouldNotify) notifyObserver {
                    it.onHostFailed("Gagal menjalankan server Sharing Area: ${error.message}")
                }
            }
        }, "eShare-Host-Runtime").apply { isDaemon = true; start() }
        return true
    }

    fun stop() {
        val oldServer: ServerSocket?
        val oldReservation: WifiManager.LocalOnlyHotspotReservation?
        synchronized(lock) {
            generation++
            starting = false
            hosting = false
            oldServer = server
            server = null
            oldReservation = reservation
            reservation = null
            activeInvite = null
        }
        runCatching { oldServer?.close() }
        sessions.hostSessions.toList().forEach { peer -> runCatching { peer.disconnect() } }
        sessions.hostSessions.clear()
        runCatching { oldReservation?.close() }
        EShareDiagnosticLog.record("host", "Application-owned Sharing Area stopped")
    }

    fun clearReservation() {
        val old = synchronized(lock) { reservation.also { reservation = null } }
        runCatching { old?.close() }
    }

    private inline fun notifyObserver(block: (Observer) -> Unit) {
        val target = synchronized(lock) { observer.get() } ?: return
        runCatching { block(target) }.onFailure {
            EShareDiagnosticLog.record("host-ui", "Host observer failed; server lifecycle continues", it)
        }
    }
}
