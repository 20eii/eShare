package com.eshare.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.net.InetAddress
import java.util.UUID

/**
 * Process-owned Wi-Fi Direct group lifecycle.
 *
 * A successful connect/create callback only acknowledges the request. A session
 * is published after the system broadcasts an established group and supplies
 * connection info. The controller never changes the device's ordinary Wi-Fi
 * connection or trusts an IP address from a QR code.
 */
internal class EShareP2pController(context: Context) {
    data class Link(
        val isGroupOwner: Boolean,
        val groupOwnerAddress: InetAddress,
        val ssid: String,
        val passphrase: String,
        val frequencyMhz: Int
    ) {
        val bandLabel: String
            get() = when {
                frequencyMhz in 2400..2500 -> "2.4 GHz"
                frequencyMhz in 4900..5900 -> "5 GHz"
                frequencyMhz > 0 -> "$frequencyMhz MHz"
                else -> "Frekuensi belum dilaporkan"
            }
    }

    interface Listener {
        fun onState(message: String)
        fun onConnected(link: Link)
        fun onFailed(code: String, message: String)
    }

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val channel = manager.initialize(appContext, Looper.getMainLooper(), null)
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var listener: Listener? = null
    @Volatile private var ownsGroup = false
    @Volatile private var hasJoinedGroup = false
    @Volatile var activeLink: Link? = null
        private set
    @Volatile private var joining = false
    @Volatile private var pendingSsid = ""
    @Volatile private var pendingPassphrase = ""
    private var receiverRegistered = false
    private var generation = 0

    private val timeout = Runnable {
        if (joining) {
            joining = false
            manager.cancelConnect(channel, null)
            listener?.onFailed("JOIN_TIMEOUT", "Perangkat belum berhasil bergabung dalam 30 detik.")
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> resolveEstablishedGroup()
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (state == WifiP2pManager.WIFI_P2P_STATE_DISABLED) {
                        fail("WIFI_P2P_DISABLED", "Wi-Fi Direct dimatikan oleh sistem.")
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
    }

    @Synchronized
    fun createGroup(target: Listener) {
        begin(target)
        val suffix = UUID.randomUUID().toString().replace("-", "").take(8)
        val ssid = "DIRECT-eShare-$suffix"
        val passphrase = UUID.randomUUID().toString().replace("-", "").take(16)
        val selectedBand = appContext.getSharedPreferences("eshare_hotspot_settings", Context.MODE_PRIVATE)
            .getString("band", "5") ?: "5"
        val requestedBand = if (selectedBand == "2.4") {
            WifiP2pConfig.GROUP_OWNER_BAND_2GHZ
        } else {
            WifiP2pConfig.GROUP_OWNER_BAND_5GHZ
        }
        val requestGeneration = generation
        val config = runCatching {
            WifiP2pConfig.Builder()
                .setNetworkName(ssid)
                .setPassphrase(passphrase)
                .setGroupOperatingBand(requestedBand)
                .build()
        }.getOrElse {
            fail("GROUP_CONFIG_FAILED", it.message ?: "Konfigurasi Wi-Fi Direct gagal.")
            return
        }
        target.onState("Membuat Sharing Area Wi-Fi Direct...")
        manager.createGroup(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                if (requestGeneration != generation) return
                ownsGroup = true
                target.onState("Permintaan area diterima. Menunggu grup Wi-Fi Direct aktif...")
            }
            override fun onFailure(reason: Int) {
                if (requestGeneration != generation) return
                fail("CREATE_GROUP_FAILED", "Android menolak pembuatan area (kode $reason).")
            }
        })
        pendingSsid = ssid
        pendingPassphrase = passphrase
    }

    @Synchronized
    fun join(invite: EShareP2pInvitePayload.Invite, target: Listener) {
        begin(target)
        pendingSsid = invite.ssid
        pendingPassphrase = invite.passphrase
        val requestGeneration = generation
        val config = runCatching {
            WifiP2pConfig.Builder()
                .setNetworkName(invite.ssid)
                .setPassphrase(invite.passphrase)
                .build()
        }.getOrElse {
            fail("JOIN_CONFIG_FAILED", it.message ?: "QR Wi-Fi Direct tidak dapat diproses.")
            return
        }
        joining = true
        listener?.onState("Menghubungkan ke Sharing Area...")
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, JOIN_TIMEOUT_MS)
        manager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                if (requestGeneration != generation) return
                // Request accepted is not proof that the P2P group is formed.
                listener?.onState("Permintaan diterima Android. Menunggu koneksi Wi-Fi Direct...")
            }
            override fun onFailure(reason: Int) {
                if (requestGeneration != generation) return
                fail("JOIN_REJECTED", "Android menolak permintaan bergabung (kode $reason).")
            }
        })
    }

    @Synchronized
    fun stop() {
        generation++
        joining = false
        handler.removeCallbacks(timeout)
        val shouldRemoveGroup = ownsGroup || hasJoinedGroup
        ownsGroup = false
        hasJoinedGroup = false
        activeLink = null
        listener = null
        if (shouldRemoveGroup) {
            manager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = Unit
                override fun onFailure(reason: Int) {
                    EShareDiagnosticLog.record("wifi-p2p", "removeGroup gagal: $reason")
                }
            })
        } else {
            manager.cancelConnect(channel, null)
        }
    }

    @Synchronized
    private fun begin(target: Listener) {
        generation++
        handler.removeCallbacks(timeout)
        joining = false
        listener = target
    }

    private fun resolveEstablishedGroup() {
        val expectedGeneration = generation
        manager.requestConnectionInfo(channel) { info: WifiP2pInfo? ->
            if (expectedGeneration != generation) return@requestConnectionInfo
            if (info?.groupFormed != true) {
                if (activeLink != null) {
                    activeLink = null
                    hasJoinedGroup = false
                    fail("P2P_DISCONNECTED", "Koneksi Wi-Fi Direct terputus.")
                }
                return@requestConnectionInfo
            }
            if (activeLink != null) return@requestConnectionInfo
            val goAddress = info.groupOwnerAddress ?: return@requestConnectionInfo
            manager.requestGroupInfo(channel) { group ->
                if (expectedGeneration != generation || group == null) return@requestGroupInfo
                val ssid = group.networkName?.takeIf { it.isNotBlank() } ?: pendingSsid
                val passphrase = group.passphrase?.takeIf { it.isNotBlank() } ?: pendingPassphrase
                if (ssid.isBlank() || passphrase.isBlank()) {
                    fail("GROUP_CREDENTIALS_MISSING", "Informasi jaringan Wi-Fi Direct belum tersedia.")
                    return@requestGroupInfo
                }
                hasJoinedGroup = true
                val link = Link(
                    isGroupOwner = info.isGroupOwner,
                    groupOwnerAddress = goAddress,
                    ssid = ssid,
                    passphrase = passphrase,
                    frequencyMhz = group.frequency
                )
                activeLink = link
                joining = false
                handler.removeCallbacks(timeout)
                listener?.onConnected(link)
            }
        }
    }

    @Synchronized
    private fun fail(code: String, message: String) {
        joining = false
        activeLink = null
        handler.removeCallbacks(timeout)
        listener?.onFailed(code, message)
    }

    companion object {
        private const val JOIN_TIMEOUT_MS = 30_000L
    }
}
