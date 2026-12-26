package com.eshare.app.debug

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.eshare.app.EShareP2pSocketProbe
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale

/** Debug-only end-to-end Wi-Fi Direct socket diagnostic. */
class P2pDiagnosticActivity : ComponentActivity(), WifiP2pManager.ChannelListener {
    companion object {
        private const val PORT = 38971
        private const val BENCH_BYTES = 64L * 1024L * 1024L
        private const val BENCH_BUFFER_SIZE = 256 * 1024
        private const val BENCH_TIMEOUT_MS = 120_000
        private const val JOIN_TIMEOUT_MS = 30_000L
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val PROBE_LINE = "ESHARE_P2P_SOCKET_PROBE_V1"
        private const val CREATE_BUSY_RETRIES = 3
        private const val CREATE_BUSY_RETRY_DELAY_MS = 1_200L
    }

    private lateinit var manager: WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val main = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private var server: ServerSocket? = null
    private var client: Socket? = null
    private var invite: Invite? = null
    private var stopping = false
    private var clientProbeStarted = false
    private var goProbeStarted = false
    private var createRequestGeneration = 0

    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var qr: ImageView
    private lateinit var hostButton: Button
    private lateinit var joinButton: Button

    private data class Invite(val ssid: String, val passphrase: String, val port: Int)

    private val permissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (requiredPermissions().all {
                result[it] == true || ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
            }) initializeP2p()
        else showStatus("Izin belum diberikan", "Izin Wi-Fi perangkat terdekat diperlukan untuk tes ini.")
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val enabled = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) ==
                        WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    showStatus(if (enabled) "Wi-Fi Direct aktif" else "Wi-Fi Direct tidak aktif",
                        if (enabled) "Siap membuat atau bergabung ke area uji." else "Aktifkan Wi-Fi lalu coba lagi.")
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> requestConnectionInfo()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        manager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
        channel = manager.initialize(this, mainLooper, this)
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(receiver, filter)
        receiverRegistered = true
        ensurePermissions()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
            setBackgroundColor(0xFF07130D.toInt())
        }
        setContentView(ScrollView(this).apply { addView(root) })
        root.addView(TextView(this).apply {
            text = "eShare · P2P Diagnostic"
            textSize = 23f
            setTextColor(0xFFF1F8F3.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Mode debug untuk membuktikan koneksi Wi-Fi Direct dan jalur socket TCP."
            textSize = 14f
            setTextColor(0xFFA5B9AD.toInt())
            setPadding(0, dp(8), 0, dp(18))
        })
        status = TextView(this).apply {
            text = "Menyiapkan…"
            textSize = 18f
            setTextColor(0xFF10D98A.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        root.addView(status)
        details = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFD4E3D9.toInt())
            setPadding(0, dp(8), 0, dp(18))
            text = "Belum ada koneksi."
        }
        root.addView(details)
        hostButton = button("BUAT AREA UJI") { createGroup() }
        root.addView(hostButton)
        joinButton = button("GABUNG DENGAN QR") { scanQr() }
        root.addView(joinButton)
        qr = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        root.addView(qr, LinearLayout.LayoutParams(-1, dp(300)))
        root.addView(button("HENTIKAN PENGUJIAN") { stopGroup() })
        root.addView(TextView(this).apply {
            text = "QR v2 hanya memuat SSID, passphrase, dan port. IP Group Owner tidak pernah diambil dari QR."
            textSize = 12f
            setTextColor(0xFF8FA99A.toInt())
            setPadding(0, dp(18), 0, 0)
        })
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun showStatus(title: String, message: String) {
        runOnUiThread { status.text = title; details.text = message }
    }

    private fun requiredPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun ensurePermissions() {
        val missing = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) initializeP2p() else permissions.launch(missing.toTypedArray())
    }

    private fun hasPermissions() = requiredPermissions().all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun initializeP2p() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
            showStatus("Wi-Fi Direct tidak didukung", "Perangkat ini tidak menyediakan fitur Wi-Fi Direct.")
            hostButton.isEnabled = false
            joinButton.isEnabled = false
        } else showStatus("Siap menguji", "Penerima: Buat Area Uji. Pengirim: Gabung dengan QR.")
    }

    private fun createGroup() {
        if (!hasPermissions()) return ensurePermissions()
        if (!::manager.isInitialized || channel == null) {
            return showStatus("Wi-Fi Direct belum siap", "Tunggu inisialisasi selesai lalu coba lagi.")
        }
        closeSockets()
        val ssid = "DIRECT-eShare-" + (1000..9999).random()
        val passphrase = randomPassword()
        val config = try {
            WifiP2pConfig.Builder().setNetworkName(ssid).setPassphrase(passphrase).build()
        } catch (error: Exception) {
            return showStatus("Konfigurasi gagal", error.message ?: error.javaClass.simpleName)
        }
        invite = Invite(ssid, passphrase, PORT)
        goProbeStarted = false
        createRequestGeneration++
        val requestId = createRequestGeneration
        hostButton.isEnabled = false
        showStatus("Membuat area Wi-Fi Direct…",
            "Menunggu Android membentuk Group Owner. Jika layanan sedang sibuk, eShare akan mencoba ulang otomatis.")
        requestCreateGroup(config, requestId, 0)
    }

    private fun requestCreateGroup(config: WifiP2pConfig, requestId: Int, retry: Int) {
        if (requestId != createRequestGeneration || stopping) return
        val activeChannel = channel ?: return
        manager.createGroup(activeChannel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                if (requestId != createRequestGeneration) return
                showStatus("Permintaan diterima", "Menunggu broadcast group terbentuk dan detail group tersedia…")
            }
            override fun onFailure(reason: Int) {
                if (requestId != createRequestGeneration) return
                if (reason == WifiP2pManager.BUSY && retry < CREATE_BUSY_RETRIES) {
                    val nextAttempt = retry + 1
                    showStatus("Layanan Wi-Fi Direct sibuk",
                        "Android masih menyelesaikan operasi sebelumnya. Mencoba ulang ($nextAttempt/$CREATE_BUSY_RETRIES)…")
                    main.postDelayed({
                        requestCreateGroup(config, requestId, nextAttempt)
                    }, CREATE_BUSY_RETRY_DELAY_MS)
                } else {
                    hostButton.isEnabled = true
                    showStatus("Gagal membuat area", "WifiP2pManager error=$reason" +
                        if (reason == WifiP2pManager.BUSY) "\\nLayanan tetap sibuk setelah $CREATE_BUSY_RETRIES percobaan ulang. Hentikan koneksi P2P lain lalu coba lagi." else "")
                }
            }
        })
    }

    private fun randomPassword(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        val random = SecureRandom()
        return buildString { repeat(16) { append(chars[random.nextInt(chars.length)]) } }
    }

    private fun requestConnectionInfo() {
        if (!hasPermissions()) return
        val activeChannel = channel ?: return
        manager.requestConnectionInfo(activeChannel) { info ->
            if (info?.groupFormed != true) {
                if (invite != null) showStatus("Menunggu perangkat bergabung…", "Android belum mengonfirmasi groupFormed.")
                return@requestConnectionInfo
            }
            main.removeCallbacks(joinTimeout)
            if (info.isGroupOwner) {
                manager.requestGroupInfo(activeChannel) { group ->
                    if (group != null) startGoSocket(group)
                    else showStatus("Group terbentuk, detail belum siap", "Menunggu informasi group dari Android.")
                }
            } else {
                val currentInvite = invite ?: return@requestConnectionInfo
                val goAddress = info.groupOwnerAddress ?: return@requestConnectionInfo
                if (clientProbeStarted) return@requestConnectionInfo
                clientProbeStarted = true
                showStatus("Wi-Fi Direct tersambung", "groupFormed=true. Menguji TCP ke " +
                    goAddress.hostAddress + ":" + currentInvite.port + " dengan bind IP lokal P2P.")
                Thread({ runClientProbe(goAddress, currentInvite.port) }, "eShare-P2P-Client-Probe").start()
            }
        }
    }

    private fun startGoSocket(group: WifiP2pGroup) {
        val currentInvite = invite ?: return
        if (!group.isGroupOwner || goProbeStarted) return
        goProbeStarted = true
        showStatus("Group terbentuk · menyiapkan socket", "Mencari IPv4 interface p2p* lalu bind listener ke IP tersebut…")
        Thread({
            var failure: Exception? = null
            repeat(12) {
                if (stopping) return@Thread
                try {
                    val local = findP2pLocalAddress()
                    val listener = EShareP2pSocketProbe.openServerSocket(local, currentInvite.port)
                    server = listener
                    val payload = JSONObject()
                        .put("v", 2).put("mode", "p2p")
                        .put("ssid", currentInvite.ssid)
                        .put("passphrase", currentInvite.passphrase)
                        .put("port", currentInvite.port).toString()
                    val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, 720, 720)
                    val bitmap = android.graphics.Bitmap.createBitmap(720, 720, android.graphics.Bitmap.Config.RGB_565)
                    for (x in 0 until 720) for (y in 0 until 720) {
                        bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    }
                    runOnUiThread { qr.setImageBitmap(bitmap); qr.visibility = View.VISIBLE }
                    showStatus("AREA SIAP · QR DAPAT DIPINDAI",
                        "GO interface=" + local.hostAddress + "\nSSID=" + group.networkName +
                            "\nTCP listener=" + listener.localSocketAddress + "\nMenunggu client…")
                    acceptClients(listener)
                    return@Thread
                } catch (error: Exception) {
                    failure = error
                    Thread.sleep(450)
                }
            }
            goProbeStarted = false
            showStatus("Socket P2P gagal disiapkan", failure?.message ?: "Interface p2p* belum memiliki IPv4.")
        }, "eShare-P2P-GO-Probe").start()
    }

    private fun findP2pLocalAddress(): Inet4Address {
        val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
        for (iface in interfaces) {
            val name = iface.name.lowercase(Locale.ROOT)
            if (!(name.startsWith("p2p") || name.contains("-p2p"))) continue
            if (!runCatching { iface.isUp }.getOrDefault(false)) continue
            val address = iface.interfaceAddresses.firstNotNullOfOrNull { it.address as? Inet4Address }
            if (address != null && !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                return address
            }
        }
        throw java.io.IOException("IPv4 interface p2p* belum tersedia.")
    }

    private fun acceptClients(listener: ServerSocket) {
        Thread({
            try {
                while (!listener.isClosed && !stopping) {
                    val peer = listener.accept()
                    Thread({
                        peer.use { socket ->
                            socket.soTimeout = CONNECT_TIMEOUT_MS
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                            val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                            val request = reader.readLine()
                            writer.write(if (request == PROBE_LINE) "ESHARE_P2P_OK\\n" else "ESHARE_P2P_BAD_REQUEST\\n")
                            writer.flush()
                            if (request == PROBE_LINE) {
                                socket.soTimeout = BENCH_TIMEOUT_MS
                                val tx = writeBenchmarkPayload(socket, BENCH_BYTES)
                                val rx = readBenchmarkPayload(socket, BENCH_BYTES)
                                showStatus("TCP BENCHMARK SELESAI · GROUP OWNER",
                                    "GO local=" + socket.localSocketAddress +
                                        "\\nClient remote=" + socket.remoteSocketAddress +
                                        "\\nGO kirim → client: " + formatRate(tx) +
                                        "\\nGO terima ← client: " + formatRate(rx) +
                                        "\\nData per arah=" + formatSize(BENCH_BYTES) +
                                        "\\nSocket sendBuffer=" + socket.sendBufferSize +
                                        " • receiveBuffer=" + socket.receiveBufferSize +
                                        "\\nTes tanpa file/storage; payload dibuat di memori.")
                            } else {
                                showStatus("Request TCP tidak valid",
                                    "GO local=" + socket.localSocketAddress + "\\nClient remote=" +
                                        socket.remoteSocketAddress + "\\nrequest=" + request)
                            }
                        }
                    }, "eShare-P2P-GO-Peer").start()
                }
            } catch (error: Exception) {
                if (!listener.isClosed) showStatus("Listener berhenti", error.message ?: error.javaClass.simpleName)
            }
        }, "eShare-P2P-GO-Accept").start()
    }

    private fun scanQr() {
        if (!hasPermissions()) return ensurePermissions()
        showStatus("Membuka pemindai QR…", "Scan QR yang ditampilkan perangkat penerima.")
        GmsBarcodeScanning.getClient(this).startScan()
            .addOnSuccessListener { barcode ->
                val parsed = parseInvite(barcode.rawValue)
                if (parsed == null) {
                    showStatus("QR tidak valid", "Butuh payload JSON v2 dengan mode=p2p, SSID DIRECT-, passphrase, dan port.")
                } else {
                    invite = parsed
                    joinGroup(parsed)
                }
            }
            .addOnCanceledListener { showStatus("Scan dibatalkan", "Tekan Gabung dengan QR untuk mencoba lagi.") }
            .addOnFailureListener { error -> showStatus("Scanner gagal", error.message ?: error.javaClass.simpleName) }
    }

    private fun parseInvite(raw: String?): Invite? = runCatching {
        require(!raw.isNullOrBlank())
        val json = JSONObject(raw!!)
        val ssid = json.getString("ssid")
        val password = json.getString("passphrase")
        val port = json.getInt("port")
        require(json.getInt("v") == 2 && json.getString("mode") == "p2p")
        require(ssid.startsWith("DIRECT-") && ssid.toByteArray(Charsets.UTF_8).size <= 32)
        require(password.length in 8..63 && port in 1..65535)
        Invite(ssid, password, port)
    }.getOrNull()

    private fun joinGroup(value: Invite) {
        closeSockets()
        clientProbeStarted = false
        goProbeStarted = false
        val config = try {
            WifiP2pConfig.Builder().setNetworkName(value.ssid).setPassphrase(value.passphrase).build()
        } catch (error: Exception) {
            return showStatus("Konfigurasi join gagal", error.message ?: error.javaClass.simpleName)
        }
        showStatus("Mengirim permintaan join…",
            "connect() hanya menandakan permintaan diterima. Menunggu broadcast dan groupFormed.")
        manager.connect(channel!!, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                showStatus("Permintaan join diterima", "Belum dianggap terhubung. Menunggu konfirmasi Android…")
                main.removeCallbacks(joinTimeout)
                main.postDelayed(joinTimeout, JOIN_TIMEOUT_MS)
            }
            override fun onFailure(reason: Int) {
                showStatus("Permintaan join gagal", "WifiP2pManager error=" + reason)
            }
        })
    }

    private val joinTimeout = Runnable {
        channel?.let { activeChannel ->
            manager.cancelConnect(activeChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = Unit
                override fun onFailure(reason: Int) = Unit
            })
        }
        showStatus("JOIN TIMEOUT", "Tidak ada groupFormed dalam 30 detik. Permintaan dibatalkan.")
    }

    private fun runClientProbe(go: InetAddress, port: Int) {
        try {
            val socket = EShareP2pSocketProbe.openClientSocket(go, port, CONNECT_TIMEOUT_MS)
            client = socket
            socket.soTimeout = CONNECT_TIMEOUT_MS
            val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            writer.write(PROBE_LINE + "\\n")
            writer.flush()
            val response = reader.readLine()
            if (response != "ESHARE_P2P_OK") throw java.io.IOException("Handshake benchmark ditolak: $response")
            socket.soTimeout = BENCH_TIMEOUT_MS
            val rx = readBenchmarkPayload(socket, BENCH_BYTES)
            val tx = writeBenchmarkPayload(socket, BENCH_BYTES)
            showStatus("TCP BENCHMARK SELESAI · CLIENT",
                "Client local=" + socket.localSocketAddress +
                    "\\nRemote GO=" + socket.remoteSocketAddress +
                    "\\nClient terima ← GO: " + formatRate(rx) +
                    "\\nClient kirim → GO: " + formatRate(tx) +
                    "\\nData per arah=" + formatSize(BENCH_BYTES) +
                    "\\nSocket sendBuffer=" + socket.sendBufferSize +
                    " • receiveBuffer=" + socket.receiveBufferSize +
                    "\\nTes tanpa file/storage; payload dibuat di memori.")
            socket.close()
        } catch (error: Exception) {
            showStatus("TCP PROBE GAGAL", error.javaClass.simpleName + ": " +
                (error.message ?: "tanpa detail"))
        } finally {
            client = null
        }
    }

    /** Writes a fixed in-memory payload and returns measured bytes/second. */
    private fun writeBenchmarkPayload(socket: Socket, byteCount: Long): Double {
        val output = socket.getOutputStream()
        val buffer = ByteArray(BENCH_BUFFER_SIZE)
        java.security.SecureRandom().nextBytes(buffer)
        var remaining = byteCount
        val started = System.nanoTime()
        while (remaining > 0L) {
            val count = minOf(buffer.size.toLong(), remaining).toInt()
            output.write(buffer, 0, count)
            remaining -= count
        }
        output.flush()
        val elapsed = (System.nanoTime() - started).coerceAtLeast(1L)
        return byteCount.toDouble() * 1_000_000_000.0 / elapsed.toDouble()
    }

    /** Reads exactly the fixed payload length without touching filesystem storage. */
    private fun readBenchmarkPayload(socket: Socket, byteCount: Long): Double {
        val input = socket.getInputStream()
        val buffer = ByteArray(BENCH_BUFFER_SIZE)
        var remaining = byteCount
        val started = System.nanoTime()
        while (remaining > 0L) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.EOFException("Koneksi putus saat benchmark TCP.")
            if (count == 0) continue
            remaining -= count
        }
        val elapsed = (System.nanoTime() - started).coerceAtLeast(1L)
        return byteCount.toDouble() * 1_000_000_000.0 / elapsed.toDouble()
    }

    private fun formatRate(bytesPerSecond: Double): String =
        String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))

    private fun formatSize(bytes: Long): String =
        String.format(Locale.US, "%.0f MiB", bytes.toDouble() / (1024.0 * 1024.0))

    private fun closeSockets() {
        runCatching { server?.close() }
        server = null
        runCatching { client?.close() }
        client = null
    }

    private fun stopGroup() {
        stopping = true
        createRequestGeneration++
        hostButton.isEnabled = true
        main.removeCallbacks(joinTimeout)
        closeSockets()
        qr.visibility = View.GONE
        invite = null
        goProbeStarted = false
        clientProbeStarted = false
        channel?.let { activeChannel ->
            manager.removeGroup(activeChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { showStatus("Pengujian dihentikan", "Group Wi-Fi Direct sudah dilepas.") }
                override fun onFailure(reason: Int) { showStatus("Pengujian dihentikan", "removeGroup error=" + reason) }
            })
        }
        stopping = false
    }

    override fun onChannelDisconnected() {
        showStatus("Channel Wi-Fi Direct terputus", "Buka ulang mode diagnostik untuk inisialisasi ulang.")
    }

    override fun onDestroy() {
        main.removeCallbacks(joinTimeout)
        closeSockets()
        if (receiverRegistered) runCatching { unregisterReceiver(receiver) }
        if (hasPermissions()) channel?.let { activeChannel ->
            runCatching { manager.removeGroup(activeChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = Unit
                override fun onFailure(reason: Int) = Unit
            }) }
        }
        super.onDestroy()
    }
}
