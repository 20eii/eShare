package com.eshare.app

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.SparseIntArray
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
        var automaticFallbackAttempted = false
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
                        else -> "—"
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
                // A requested band is best-effort. If the device/OEM rejects the
                // custom Local-Only Hotspot configuration, retry once with Android's
                // normal automatic band selection before reporting a failure.
                if (requestedBand != HotspotBand.AUTO && customConfigurationSubmitted && !automaticFallbackAttempted) {
                    automaticFallbackAttempted = true
                    Log.w("eShare-WiFi", "Requested hotspot band $requestedBand rejected (reason=$reason); falling back to automatic")
                    try {
                        wifiManager.startLocalOnlyHotspot(this, handler)
                        return
                    } catch (fallbackError: Exception) {
                        Log.w("eShare-WiFi", "Automatic hotspot fallback could not start", fallbackError)
                    }
                }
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
            customConfigurationSubmitted = requestedBand != HotspotBand.AUTO &&
                Build.VERSION.SDK_INT >= 36 &&
                runCatching { startConfiguredHotspot(wifiManager, callback, requestedBand) }
                    .onFailure { Log.w("eShare-WiFi", "Optimized hotspot setup unavailable; using Android automatic mode", it) }
                    .getOrDefault(false)
            if (!customConfigurationSubmitted) {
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
     * Apply the saved user preference when Android 16 and the hardware expose
     * custom Local-Only Hotspot configuration. Older systems remain automatic.
     */
    private fun selectedHotspotBand(wifiManager: WifiManager): HotspotBand {
        if (Build.VERSION.SDK_INT < 36) return HotspotBand.AUTO
        val selected = appContext.getSharedPreferences("eshare_hotspot_settings", Context.MODE_PRIVATE)
            .getString("band", "5") ?: "5"
        return runCatching {
            val supports24 = wifiManager.is24GHzBandSupported()
            val supports5 = wifiManager.is5GHzBandSupported()
            when {
                selected == "2.4" && supports24 -> HotspotBand.GHZ_2_4
                selected == "5" && supports5 -> HotspotBand.GHZ_5
                supports24 -> HotspotBand.GHZ_2_4
                supports5 -> HotspotBand.GHZ_5
                else -> HotspotBand.AUTO
            }
        }.onFailure {
            Log.w("eShare-WiFi", "Unable to apply selected hotspot band; using Android automatic mode", it)
        }.getOrDefault(HotspotBand.AUTO)
    }

    /**
     * Android 16 exposes custom Local-Only Hotspot configuration. Reflection keeps
     * the app compatible with older compile/runtime levels; unsupported OEM builds
     * simply return false and use the standard automatic hotspot path.
     */
    private fun startConfiguredHotspot(
        wifiManager: WifiManager,
        callback: WifiManager.LocalOnlyHotspotCallback,
        band: HotspotBand
    ): Boolean {
        val builderClass = Class.forName("android.net.wifi.SoftApConfiguration\$Builder")
        val builder = builderClass.getConstructor().newInstance()
        val ssid = "eShare-" + java.util.UUID.randomUUID().toString().take(8)
        val password = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        val wifiSsidClass = Class.forName("android.net.wifi.WifiSsid")
        val wifiSsid = wifiSsidClass.getMethod("fromUtf8Text", String::class.java).invoke(null, ssid)
        builderClass.getMethod("setWifiSsid", wifiSsidClass).invoke(builder, wifiSsid)
        builderClass.getMethod(
            "setPassphrase", String::class.java, Int::class.javaPrimitiveType!!
        ).invoke(builder, password, 1 /* SECURITY_TYPE_WPA2_PSK */)
        val channels = SparseIntArray().apply {
            put(if (band == HotspotBand.GHZ_5) 2 else 1, 0)
        }
        builderClass.getMethod("setChannels", SparseIntArray::class.java).invoke(builder, channels)
        val configuration = builderClass.getMethod("build").invoke(builder)
        val method = WifiManager::class.java.getMethod(
            "startLocalOnlyHotspotWithConfiguration",
            Class.forName("android.net.wifi.SoftApConfiguration"),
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
