package com.eshare.app

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.lang.ref.WeakReference
import java.net.ServerSocket

/** Process-owned owner for the hotspot lease, TCP listener and host peer sessions. */
internal class EShareHostRuntime(
    private val appContext: Context,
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
        fun onHotspotReady(ssid: String, password: String, securityType: Int)
        fun onHotspotStopped()
        fun onHotspotFailed(reason: Int, retry: Int)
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

    /** Request and retain the local-only hotspot without binding its callback to an Activity. */
    fun requestHotspot(retry: Int = 0) {
        val token = synchronized(lock) {
            if (hosting || starting || reservation != null) return
            starting = true
            ++generation
        }
        (appContext as? EShareApplication)?.setForegroundTask("host", "Menyiapkan Sharing Area...")
        val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        var callbackReservation: WifiManager.LocalOnlyHotspotReservation? = null
        try {
            wifiManager.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(value: WifiManager.LocalOnlyHotspotReservation) {
                    callbackReservation = value
                    val accepted = synchronized(lock) {
                        if (generation != token || !starting) false
                        else {
                            reservation = value
                            starting = false
                            true
                        }
                    }
                    if (!accepted) {
                        runCatching { value.close() }
                        return
                    }
                    val ssid: String?
                    val password: String?
                    val securityType: Int
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        val config = value.softApConfiguration
                        ssid = config.ssid
                        password = config.passphrase
                        securityType = config.securityType
                    } else {
                        @Suppress("DEPRECATION")
                        val config = value.wifiConfiguration
                        ssid = config?.SSID?.trim('"')
                        password = config?.preSharedKey?.trim('"')
                        securityType = -1
                    }
                    if (ssid.isNullOrBlank() || (password.isNullOrBlank() && securityType != 0)) {
                        clearReservation()
                        notifyObserver { it.onHostFailed("Hotspot aktif, tetapi detail undangan tidak dapat dibaca. Coba buat area lagi.") }
                        return
                    }
                    notifyObserver { it.onHotspotReady(ssid, password ?: "", securityType) }
                }

                override fun onStopped() {
                    var stoppedServer: ServerSocket? = null
                    val wasActive = synchronized(lock) {
                        if (reservation !== callbackReservation) false
                        else {
                            reservation = null
                            starting = false
                            hosting = false
                            stoppedServer = server
                            server = null
                            activeInvite = null
                            true
                        }
                    }
                    if (wasActive) {
                        (appContext as? EShareApplication)?.clearForegroundTask("host")
                        runCatching { stoppedServer?.close() }
                        sessions.hostSessions.toList().forEach { peer -> runCatching { peer.disconnect() } }
                        sessions.hostSessions.clear()
                        notifyObserver { it.onHotspotStopped() }
                    }
                }

                override fun onFailed(reason: Int) {
                    val wasCurrent = synchronized(lock) {
                        if (generation != token) false
                        else {
                            starting = false
                            reservation = null
                            true
                        }
                    }
                    if (wasCurrent) {
                        (appContext as? EShareApplication)?.clearForegroundTask("host")
                        notifyObserver { it.onHotspotFailed(reason, retry) }
                    }
                }
            }, Handler(Looper.getMainLooper()))
        } catch (error: SecurityException) {
            synchronized(lock) { if (generation == token) starting = false }
            (appContext as? EShareApplication)?.clearForegroundTask("host")
            notifyObserver { it.onHostFailed("Izin kurang buat hotspot lokal: ${error.message}") }
        } catch (error: Exception) {
            synchronized(lock) { if (generation == token) starting = false }
            (appContext as? EShareApplication)?.clearForegroundTask("host")
            notifyObserver { it.onHostFailed("Gagal mulai terima: ${error.message}") }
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
                if (shouldNotify) {
                    (appContext as? EShareApplication)?.clearForegroundTask("host")
                    notifyObserver { it.onHostFailed("Gagal menjalankan server Sharing Area: ${error.message}") }
                }
            }
        }, "eShare-Host-Runtime").apply { isDaemon = true; start() }
        return true
    }

    /**
     * A fatal accept-loop error leaves the hotspot lease alive but unusable.
     * Tear down the whole host session so the UI can offer a clean restart.
     */
    fun handleAcceptLoopFailure(cause: Throwable) {
        val oldServer: ServerSocket?
        val oldReservation: WifiManager.LocalOnlyHotspotReservation?
        synchronized(lock) {
            if (!hosting) return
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
        (appContext as? EShareApplication)?.clearForegroundTask("host")
        EShareDiagnosticLog.record("host", "Host accept loop failed; Sharing Area stopped", cause)
        notifyObserver {
            it.onHostFailed("Server Sharing Area berhenti menerima koneksi. Buat Sharing Area baru untuk melanjutkan.")
        }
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
        (appContext as? EShareApplication)?.clearForegroundTask("host")
        EShareDiagnosticLog.record("host", "Application-owned Sharing Area stopped")
    }

    fun clearReservation() {
        val old = synchronized(lock) { reservation.also { reservation = null } }
        runCatching { old?.close() }
        (appContext as? EShareApplication)?.clearForegroundTask("host")
    }

    private inline fun notifyObserver(block: (Observer) -> Unit) {
        val target = synchronized(lock) { observer.get() } ?: return
        runCatching { block(target) }.onFailure {
            EShareDiagnosticLog.record("host-ui", "Host observer failed; server lifecycle continues", it)
        }
    }
}
