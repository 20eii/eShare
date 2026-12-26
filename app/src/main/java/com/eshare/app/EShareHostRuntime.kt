package com.eshare.app

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.SparseIntArray
import android.util.Log
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.InetAddress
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
    private enum class HotspotBand { AUTO, GHZ_2_4, GHZ_5 }
    data class HostInvite(val ssid: String, val password: String, val securityType: Int, val payload: String)
    @Volatile private var activeInvite: HostInvite? = null
    @Volatile var activeBandLabel: String = "—"
        private set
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
            activeBandLabel = "—"
            ++generation
        }
        (appContext as? EShareApplication)?.setForegroundTask("host", "Menyiapkan Sharing Area...")
        val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        var callbackReservation: WifiManager.LocalOnlyHotspotReservation? = null
        val handler = Handler(Looper.getMainLooper())
        val requestedBand = selectedHotspotBand(wifiManager)
        var customConfigurationSubmitted = false
        val callback = object : WifiManager.LocalOnlyHotspotCallback() {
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
                if (Build.VERSION.SDK_INT >= 30) {
                    val config = value.softApConfiguration
                    ssid = config.ssid
                    password = config.passphrase
                    securityType = config.securityType
                    val configuredBand = runCatching {
                        config.javaClass.getMethod("getBand").invoke(config) as Int
                    }.getOrNull()
                    activeBandLabel = when {
                        configuredBand == null -> "—"
                        (configuredBand and 2) != 0 -> "5 GHz"
                        (configuredBand and 1) != 0 -> "2.4 GHz"
                        (configuredBand and 4) != 0 -> "6 GHz"
                        else -> if (requestedBand == HotspotBand.GHZ_2_4) "2.4 GHz" else if (requestedBand == HotspotBand.GHZ_5) "5 GHz" else "—"
                    }
                    Log.i("eShare-WiFi", "Hotspot ready; requestedBand=$requestedBand configuredBand=$configuredBand activeBand=$activeBandLabel securityType=$securityType")
                } else {
                    @Suppress("DEPRECATION")
                    val config = value.wifiConfiguration
                    ssid = config?.SSID?.trim('"')
                    password = config?.preSharedKey?.trim('"')
                    securityType = -1
                    val legacyBand = runCatching {
                        config?.javaClass?.getField("apBand")?.getInt(config)
                    }.getOrNull()
                    activeBandLabel = when (legacyBand) {
                        0 -> "2.4 GHz"
                        1 -> "5 GHz"
                        else -> "—"
                    }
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
                        activeBandLabel = "—"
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
                // Never replace an explicitly selected band with automatic mode.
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
        }
        try {
            if (requestedBand != HotspotBand.AUTO) {
                if (Build.VERSION.SDK_INT < 36) {
                    throw IllegalStateException("Pemilihan band hotspot membutuhkan Android 16.")
                }
                customConfigurationSubmitted = startConfiguredHotspot(wifiManager, callback, requestedBand)
                if (!customConfigurationSubmitted) {
                    throw IllegalStateException("Android tidak dapat menerapkan band hotspot yang dipilih.")
                }
            } else {
                wifiManager.startLocalOnlyHotspot(callback, handler)
            }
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

    /**
     * Read the single saved band preference. Android versions before 16 keep
     * the platform's default hotspot behavior because custom band selection
     * is not available through the Local-Only Hotspot API there.
     */
    private fun selectedHotspotBand(wifiManager: WifiManager): HotspotBand {
        if (Build.VERSION.SDK_INT < 36) return HotspotBand.AUTO
        val selected = appContext.getSharedPreferences("eshare_hotspot_settings", Context.MODE_PRIVATE)
            .getString("band", "5") ?: "5"
        return if (selected == "2.4") HotspotBand.GHZ_2_4 else HotspotBand.GHZ_5
    }

    /**
     * Android 16 exposes custom Local-Only Hotspot configuration. Reflection keeps
     * the app compatible with older compile/runtime levels. If the selected band
     * cannot be configured, hotspot startup fails instead of silently changing it.
     */
    private fun startConfiguredHotspot(
        wifiManager: WifiManager,
        callback: WifiManager.LocalOnlyHotspotCallback,
        band: HotspotBand
    ): Boolean {
        // Android 16 API 36.0 does not expose the newer setWifiSsid/setPassphrase
        // builder methods on every release. Let Android generate valid LOHS
        // credentials, and configure only the requested band/channel here.
        val builderClass = Class.forName("android.net.wifi.SoftApConfiguration\$Builder")
        val builder = builderClass.getConstructor().newInstance()
        val channels = SparseIntArray().apply {
            // Channel 0 asks Android to choose a legal channel within this band.
            put(if (band == HotspotBand.GHZ_5) 2 else 1, 0)
        }
        builderClass.getMethod("setChannels", SparseIntArray::class.java).invoke(builder, channels)
        val configuration = builderClass.getMethod("build").invoke(builder)
        val softApConfigurationClass = Class.forName("android.net.wifi.SoftApConfiguration")
        val method = WifiManager::class.java.getMethod(
            "startLocalOnlyHotspotWithConfiguration",
            softApConfigurationClass,
            java.util.concurrent.Executor::class.java,
            WifiManager.LocalOnlyHotspotCallback::class.java
        )
        method.invoke(wifiManager, configuration, appContext.mainExecutor, callback)
        Log.i("eShare-WiFi", "Requested Local-Only Hotspot band=$band")
        return true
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
     * Starts the existing SharingSession accept loop on the Wi-Fi Direct
     * Group Owner interface. The P2P group is owned by the P2P controller;
     * this runtime owns only the TCP listener and peer sessions.
     */
    fun startP2p(
        groupOwnerAddress: InetAddress,
        listener: SharingSession.Listener,
        deviceName: String,
        port: Int,
        frequencyMhz: Int
    ): Boolean {
        val token: Long
        synchronized(lock) {
            if (hosting || starting) return false
            starting = true
            activeBandLabel = when (frequencyMhz) {
                in 2400..2500 -> "2.4 GHz"
                in 4900..5900 -> "5 GHz"
                in 5925..7125 -> "6 GHz"
                else -> "—"
            }
            token = ++generation
        }
        (appContext as? EShareApplication)?.setForegroundTask("host", "Menyiapkan Sharing Area Wi-Fi Direct...")
        Thread({
            var created: ServerSocket? = null
            try {
                var localAddress: EShareP2pSocketProbe.LocalAddress? = null
                var lastError: Exception? = null
                repeat(12) { attempt ->
                    if (localAddress != null) return@repeat
                    try {
                        localAddress = EShareP2pSocketProbe.findGroupOwnerLocalAddress(groupOwnerAddress)
                    } catch (error: Exception) {
                        lastError = error
                        if (attempt < 11) Thread.sleep(450)
                    }
                }
                val selected = localAddress ?: throw IOException(
                    "IP interface Wi-Fi Direct belum tersedia untuk Group Owner $groupOwnerAddress.",
                    lastError
                )
                val listeningServer = EShareP2pSocketProbe.openServerSocket(selected.address, port)
                created = listeningServer
                val accepted = synchronized(lock) {
                    if (generation != token || !starting) false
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
                Log.i(
                    "eShare-Host",
                    "P2P Sharing Area listening iface=${selected.interfaceName}/${selected.address}/${selected.prefixLength}"
                )
                EShareDiagnosticLog.record(
                    "host-p2p",
                    "P2P Sharing Area server started on ${selected.interfaceName}/${selected.address}"
                )
                notifyObserver { it.onHostStarted() }
                SharingSession.host(listeningServer, listener, deviceName)
            } catch (error: Exception) {
                val shouldNotify = synchronized(lock) {
                    if (generation != token) false else {
                        server = null
                        starting = false
                        hosting = false
                        true
                    }
                }
                runCatching { created?.close() }
                Log.e("eShare-Host", "Failed to start P2P Sharing Area server", error)
                EShareDiagnosticLog.record("host-p2p", "P2P host server failed", error)
                if (shouldNotify) {
                    (appContext as? EShareApplication)?.clearForegroundTask("host")
                    notifyObserver {
                        it.onHostFailed("Gagal menjalankan server Wi-Fi Direct: ${error.message}")
                    }
                }
            }
        }, "eShare-P2P-Host-Runtime").apply { isDaemon = true; start() }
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
            activeBandLabel = "—"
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
            activeBandLabel = "—"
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
