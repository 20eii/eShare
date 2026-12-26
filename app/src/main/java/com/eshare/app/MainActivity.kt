package com.eshare.app

import android.Manifest
import android.content.ContentValues
import android.app.AlertDialog
import android.app.ProgressDialog
import android.animation.ValueAnimator
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.InsetDrawable
import android.content.res.ColorStateList
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.Settings
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.AccelerateInterpolator
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.SweepGradient
import android.widget.Button
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.MediaController
import android.widget.SeekBar
import android.widget.VideoView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.HorizontalScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import coil.ImageLoader
import coil.request.ImageRequest
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.DataInputStream
import java.io.EOFException
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.File
import java.util.zip.ZipFile
import android.media.MediaPlayer
import android.graphics.Matrix
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.Locale
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.CodeEditor
import org.eclipse.tm4e.core.registry.IThemeSource

class MainActivity : ComponentActivity() {

    companion object {
        private const val PORT = 8888
        private const val BUFFER_SIZE = 64 * 1024
        private const val SHARING_HISTORY_RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
    }

    private val plusJakartaTypeface by lazy(LazyThreadSafetyMode.NONE) {
        Typeface.createFromAsset(assets, "fonts/PlusJakartaSans.ttf")
    }

    // Gunakan monospace bawaan Android agar tidak membundel font tambahan yang besar.
    private val jetBrainsMonoTypeface by lazy(LazyThreadSafetyMode.NONE) {
        Typeface.create("monospace", Typeface.NORMAL)
    }

    private fun applyAppTypography(view: View) {
        if (view is TextView) {
            val style = view.typeface?.style ?: Typeface.NORMAL
            view.typeface = when (view.tag) {
                "eshare_mono" -> Typeface.create(jetBrainsMonoTypeface, style)
                "eshare_weight_800" -> Typeface.create(plusJakartaTypeface, 800, false)
                "eshare_weight_600" -> Typeface.create(plusJakartaTypeface, 600, false)
                "eshare_weight_500" -> Typeface.create(plusJakartaTypeface, 500, false)
                else -> Typeface.create(plusJakartaTypeface, style)
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyAppTypography(view.getChildAt(index))
            }
        }
    }

    // File Manager memakai bobot semi-bold agar label lebih tegas,
    // tanpa mengubah angka monospace atau ikon berbasis ImageView.
    private fun applyFileManagerTypography(view: View) {
        if (view is TextView && view.tag != "eshare_mono") {
            val style = view.typeface?.style ?: Typeface.NORMAL
            view.typeface = Typeface.create(plusJakartaTypeface, 600, false)
            if (style == Typeface.ITALIC) {
                view.typeface = Typeface.create(view.typeface, Typeface.ITALIC)
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                applyFileManagerTypography(view.getChildAt(index))
            }
        }
    }

    private fun replaceScreen(root: View, animate: Boolean = true) {
        if (!::screenHost.isInitialized) return
        screenHost.animate().cancel()
        screenHost.removeAllViews()
        applyAppTypography(root)
        root.alpha = if (animate) 0f else 1f
        root.translationY = if (animate) eshareDp(8).toFloat() else 0f
        screenHost.addView(root, 0)
        // Setiap halaman penuh punya root inset listener masing-masing (Beranda,
        // Saya/halaman turunan, Sharing Area, dan File Manager). Minta ulang inset
        // setelah root benar-benar terpasang agar status bar Android selalu
        // diperhitungkan saat berpindah halaman, bukan hanya saat Activity dibuat.
        ViewCompat.requestApplyInsets(root)
        floatingTransferPill?.let { attachFloatingTransferPill(root, it) }
        if (floatingTransferPill != null) refreshFloatingTransferPill()
        if (animate) {
            root.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private lateinit var screenHost: FrameLayout
    private lateinit var statusText: TextView
    private lateinit var progressText: TextView
    private lateinit var progressContainer: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var qrImage: ImageView
    private var receiveQrProgress: ProgressBar? = null
    private var receiveQrHint: TextView? = null
    private var receiveQrFrame: View? = null
    private var receiveSsidText: TextView? = null
    private var receivePasswordText: TextView? = null
    private var receivePasswordToggle: ImageView? = null
    private var receiveWaitText: TextView? = null
    private var receivePasswordVisible = false
    private var receiveRadarSweep: View? = null
    private val receiveRadarRings = mutableListOf<View>()
    private val receiveRadarAnimators = mutableListOf<ValueAnimator>()
    private var qrRevealAnimator: ValueAnimator? = null
    private var qrPulseAnimator: ValueAnimator? = null
    private var receiveWaitAnimator: ValueAnimator? = null
    private val receiveWaitDots = mutableListOf<TextView>()
    private var scannerPageOpen = false
    private var scannedSsid: String = ""
    private var scannedPassword: String = ""
    private var scannedIp: String = ""

    private val hostRuntime: EShareHostRuntime get() = appRuntime.hostRuntime
    private val hotspotReservation: WifiManager.LocalOnlyHotspotReservation? get() = hostRuntime.hotspotReservation
    private val serverSocket: ServerSocket? get() = hostRuntime.serverSocket
    // Session dan worker dimiliki Application agar tidak ikut hilang saat Activity dibuat ulang.
    private val appRuntime: EShareApplication get() = application as EShareApplication
    private var attachedSessionListener: SharingSession.Listener? = null
    private var attachedIncomingTransferObserver: EShareIncomingTransferRuntime.Observer? = null
    private var attachedOutgoingTransferObserver: EShareOutgoingTransferRuntime.Observer? = null
    private var attachedHostRuntimeObserver: EShareHostRuntime.Observer? = null
    private var sharingSession: SharingSession?
        get() = appRuntime.sessionRegistry.primarySession
        set(value) { appRuntime.sessionRegistry.primarySession = value }
    private val outgoingSendControl: EShareOutgoingSendControl get() = appRuntime.outgoingSendControl
    private val incomingTransferRuntime: EShareIncomingTransferRuntime get() = appRuntime.incomingTransferRuntime
    private val outgoingTransferRuntime: EShareOutgoingTransferRuntime get() = appRuntime.outgoingTransferRuntime
    private val activeSendSession: SharingSession? get() = outgoingSendControl.session as? SharingSession
    private val activeSendInputStream: java.io.InputStream? get() = outgoingSendControl.sourceStream
    private val activeSendWorkerThread: Thread? get() = outgoingSendControl.workerThread
    private val activeSendCancellation: java.util.concurrent.atomic.AtomicBoolean? get() = outgoingSendControl.cancellation
    private val hostSessions: MutableSet<SharingSession> get() = appRuntime.sessionRegistry.hostSessions
    private val outgoingFileMetadataReader by lazy(LazyThreadSafetyMode.NONE) {
        EShareOutgoingFileMetadataReader(applicationContext)
    }
    private val sharingMembers = java.util.concurrent.CopyOnWriteArrayList<SharingSession.PeerInfo>()
    @Volatile private var suppressDisconnectPopup = false
    @Volatile private var lastConnectedHostName: String = "Perangkat host"
    @Volatile private var hostExitEventReceived = false
        private var pendingJoinAfterPermission = false
    private val receiving: Boolean get() = hostRuntime.isHosting
    @Volatile private var startingReceive = false

    @Volatile private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var senderSocket: Socket? = null
    @Volatile private var sending = false
    @Volatile private var connectionAttemptActive = false
    @Volatile private var joinAttemptGeneration = 0L
    @Volatile private var sendCancelled = false
    @Volatile private var sendStarted = false
    private var pendingSendAfterWifi = false
    private var pendingScanAfterWifi = false
    private var pendingJoinAfterWifi = false

    private val selectedUris = mutableListOf<Uri>()

    private fun receivedTransferKey(batchId: String, fileIndex: Int): String =
        "$batchId:$fileIndex".take(256)

    // Atomic claim: completed=true, in-flight=null, newly claimed=false.
    private fun claimIncomingTransfer(key: String): Boolean? = incomingTransferRuntime.dedupe.claim(key)

    private fun releaseIncomingTransfer(key: String) = incomingTransferRuntime.dedupe.release(key)

    private fun markReceivedTransferComplete(key: String): Boolean =
        incomingTransferRuntime.dedupe.markComplete(key)

    private fun drainIncomingPayload(input: DataInputStream, size: Long) {
        var remaining = size
        val buffer = ByteArray(BUFFER_SIZE)
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) throw EOFException("Koneksi putus saat melewati file duplikat.")
            if (read == 0) continue
            remaining -= read
        }
    }

    private var pendingSendBatchId: String = java.util.UUID.randomUUID().toString()

    private fun resetPendingSendBatchId() {
        pendingSendBatchId = java.util.UUID.randomUUID().toString()
    }
    // Tujuan transfer terakhir disimpan agar retry tidak berubah menjadi broadcast.
    private var retrySendTargetPeerId: String? = null
    private var retrySendDirectSession: SharingSession? = null

    private val pendingSendQueue by lazy(LazyThreadSafetyMode.NONE) {
        ESharePendingSendQueue(applicationContext)
    }

    private fun persistPendingSendQueue(): Boolean =
        pendingSendQueue.persist(selectedUris, pendingSendBatchId)

    // Clear the durable queue before changing the in-memory selection or UI.
    private fun clearPendingSendQueueSafely(): Boolean {
        val nextBatchId = java.util.UUID.randomUUID().toString()
        if (!pendingSendQueue.persist(emptyList(), nextBatchId)) return false
        selectedUris.clear()
        pendingSendBatchId = nextBatchId
        return true
    }

    private fun restorePendingSendQueue() {
        val restored = pendingSendQueue.restore()
        pendingSendBatchId = restored.batchId
            ?.takeIf { it.isNotBlank() && it.length <= 128 }
            ?: java.util.UUID.randomUUID().toString()
        selectedUris.clear()
        // A live application-owned worker already owns this snapshot. Do not
        // expose the persisted retry copy as a second sendable queue in a new Activity.
        if (outgoingTransferRuntime.isSending) {
            pendingManagerSendReturn = false
            return
        }
        if (restored.unavailableCount > 0) {
            // Never expose only the readable subset of a saved multi-file batch.
            // Keep the persisted record intact so the user can re-share the complete selection.
            startupPendingSendUnavailableCount = restored.unavailableCount
            startupArchiveCleanupNotice = true
            pendingManagerSendReturn = false
            return
        }
        selectedUris.addAll(restored.uris)
        pendingManagerSendReturn = restored.uris.isNotEmpty()
        // Migrasi antrean lama dari StringSet dapat mengubah urutan; buang batch ID
        // lama agar dedupe tidak menganggap file pada indeks berbeda sebagai duplikat.
        if (restored.usedLegacyOrder && restored.savedCount > 0) {
            resetPendingSendBatchId()
            startupArchiveCleanupNotice = true
            if (!persistPendingSendQueue()) {
                // Keep the legacy record untouched and never expose a queue whose
                // new batch ID was not durably committed.
                selectedUris.clear()
                pendingManagerSendReturn = false
                startupPendingSendQueuePersistFailed = true
            }
        }
    }
    // Satu sumber kebenaran pilihan: path absolut, bukan warna/highlight View.
    private val selectedPaths = linkedSetOf<String>()
    private val selectedManagerFiles: MutableSet<File> = object : AbstractMutableSet<File>() {
        override val size: Int get() = selectedPaths.size
        override fun add(element: File): Boolean = selectedPaths.add(element.absolutePath)
        override fun contains(element: File): Boolean = selectedPaths.contains(element.absolutePath)
        override fun remove(element: File): Boolean = selectedPaths.remove(element.absolutePath)
        override fun clear() = selectedPaths.clear()
        override fun iterator(): MutableIterator<File> {
            val paths = selectedPaths.iterator()
            return object : MutableIterator<File> {
                override fun hasNext(): Boolean = paths.hasNext()
                override fun next(): File = File(paths.next())
                override fun remove() = paths.remove()
            }
        }
    }
    private var managerClipboard: List<File> = emptyList()
    private var managerClipboardMove: Boolean = false
    // Hide the selection action bar while the dedicated long-press action sheet is open.
    private var managerContextSheetVisible: Boolean = false
    // Keep one File Manager selection sheet alive at a time.
    private var activeManagerSelectionDialog: android.app.Dialog? = null
    // Aksi kembali khusus untuk halaman preview mandiri (foto, video, dan HTML).
    private var standalonePreviewBackAction: (() -> Unit)? = null
    private var managerDirectory: File = Environment.getExternalStorageDirectory()
    private var managerVisibleEntries: List<File> = emptyList()
    // Simpan instance halaman File Manager saat berpindah ke halaman lain.
    // View ini dipasang kembali saat dikunjungi, bukan dibangun ulang.
    private val managerMediaUriCache = java.util.concurrent.ConcurrentHashMap<String, Uri>()
    private val managerMediaUriMisses = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val managerVideoDurationCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val storageCategoryStatsLock = Any()
    @Volatile private var storageCategoryStatsCache: Pair<String, Map<String, Long>>? = null
    private var cachedFileManagerRoot: LinearLayout? = null
    private var cachedFileManagerDirectoryPath: String? = null
    private var managerSearchQuery: String = ""
    private var managerOpenedFromProfile: Boolean = false
    private var managerRangeAnchorIndex: Int = -1
    private var managerSortMode: Int = 0
    private var managerDisplayMode: Int = 0
    private var managerScrollPosition: Int = 0
    private var managerScrollOffset: Int = 0
    private var managerScrollAnchorKey: String? = null
    private val managerThumbnailExecutor = java.util.concurrent.Executors.newFixedThreadPool(2)
    private val managerThumbnailCache = object : LinkedHashMap<String, Bitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 24
    }
    private val managerImageLoader by lazy(LazyThreadSafetyMode.NONE) {
        ImageLoader.Builder(applicationContext).crossfade(false).build()
    }
    private var managerExpandedPill: String? = null
    private var managerHiddenExpanded: Boolean = false
    private var managerSearchVisible: Boolean = false
    private var managerQuickFilter: String? = null
    private var managerChipScrollX: Int = 0
    private var managerChipScrollTarget: String? = null
    private var sharingFilter: String = "Semua"
    @Volatile private var sharingSessionStartedAt: Long = 0L
    private var currentTransferPercent: Int = 0
    private var currentTransferSpeed: Double = 0.0
    private var orbitRingView: EShareOrbitRingView? = null
    private var orbitPercentText: TextView? = null
    private var orbitSpeedText: TextView? = null
    private var orbitHeroBackdropView: EShareOrbitHeroBackdropView? = null
    private var sharingSpeedText: TextView? = null
    private var sharingSentText: TextView? = null
    private var sharingReceivedText: TextView? = null
    private var managerOperationAnimator: ValueAnimator? = null
    private var managerOrbitAnimator: ValueAnimator? = null
    private var activeManagerProgressUi: ManagerProgressUi? = null
    private var orbitBeamAnimator: ValueAnimator? = null
    private var orbitAnimationRequested = false
    private var orbitActivityStarted = false
    private var floatingTransferPill: TextView? = null
    private var sharingEtaText: TextView? = null
    @Volatile private var floatingTransferLabel: String? = null
    private val transferUiHandler = Handler(Looper.getMainLooper())
    private var transferUiTickerRunning = false
    private val transferUiTicker = object : Runnable {
        override fun run() {
            transferUiTickerRunning = false
            refreshFloatingTransferPill()
            updateSharingEtaLabel()
            updateSessionTransferStats()
            val active = synchronized(receivedFiles) { receivedFiles.any { it.status == "Mengirim" || it.status == "Menerima" } }
            if (active) startTransferUiTicker()
        }
    }
    private val transferIdCounter get() = incomingTransferRuntime.transferIdCounter
    private var pendingFileManagerPermission = false
    private var pendingSendFileSelection = false
    private var pendingApkInstall: File? = null
    private val receivedFiles: MutableList<EShareReceivedFile> get() = incomingTransferRuntime.receivedFiles
    @Volatile private var autoSendAfterInitialJoin = false
    private var localDeviceLabel: String = ""
    private var scannedSecurityType: Int = -1
    private var currentInvitePayload: String = ""
    private var scannedP2pInvite: EShareP2pInvitePayload.Invite? = null
    private var inviteCardExpanded: Boolean = false

    private fun localDeviceDisplayName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim().ifBlank { "Android" }
        return listOf(manufacturer, model).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Perangkat Android" }
    }

    private fun localDeviceIdentity(): String {
        val prefs = getSharedPreferences("eshare_device_identity", Context.MODE_PRIVATE)
        val installId = prefs.getString("install_id", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("install_id", it).apply()
        }
        val hardwareName = localDeviceDisplayName()
        return "$hardwareName · ${installId.take(4).uppercase(Locale.US)}".take(80)
    }

    private fun isSharingAreaHost(): Boolean = receiving && serverSocket?.isClosed == false &&
        (hotspotReservation != null || appRuntime.p2pController.activeLink?.isGroupOwner == true)

    private fun isSharingAreaActive(): Boolean = isSharingAreaHost() || sharingSession?.isConnected() == true

    private val firstLaunchPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val denied = result.filterValues { !it }.keys
            if (denied.isNotEmpty()) {
                Log.i("eShare-Permission", "Some initial permissions were denied: $denied")
            }
            // Akses Semua File adalah special app access dan harus dibuka terpisah.
            continueInitialFilePermissionSetup()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Log.i("eShare-Permission", "Notification permission denied; transfers remain available.")
            }
        }

    private val bluetoothConnectPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) requestBluetoothEnable()
            else setStatus("Izin Bluetooth ditolak. Kamu masih bisa membagikan undangan lewat Share Link atau QR Code.")
        }

    private val bluetoothEnableLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) shareAppApkViaBluetooth()
            else setStatus("Bluetooth belum diaktifkan.")
        }

    private fun startBluetoothInvite() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            bluetoothConnectPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else requestBluetoothEnable()
    }

    private fun requestBluetoothEnable() {
        runCatching {
            bluetoothEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }.onFailure { setStatus("Tidak bisa membuka pengaturan Bluetooth: " + it.message) }
    }

    private fun shareAppApkViaBluetooth() {
        runCatching {
            val sourceApk = File(applicationInfo.sourceDir)
            if (!sourceApk.isFile || !sourceApk.canRead()) throw IllegalStateException("File instalasi eShare tidak dapat dibaca.")
            val shareDirectory = File(cacheDir, "eshare-share").apply { mkdirs() }
            val sharedApk = File(shareDirectory, "eShare.apk")
            sourceApk.inputStream().use { input -> FileOutputStream(sharedApk).use { output -> input.copyTo(output) } }
            val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", sharedApk)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_TEXT, "eShare — aplikasi transfer file langsung antarperangkat. https://20eii.github.io/eShare/")
                clipData = android.content.ClipData.newUri(contentResolver, "eShare.apk", apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Kirim eShare.apk via Bluetooth"))
        }.onFailure { setStatus("Tidak dapat menyiapkan eShare.apk untuk dibagikan: ${it.message}") }
    }

    // Minta izin hanya setelah pengguna memulai aktivitas Sharing Area/transfer.
    // Penolakan tidak pernah memblokir hotspot, kirim, atau terima file.
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) return

        val preferences = getSharedPreferences("eshare_permissions", Context.MODE_PRIVATE)
        if (preferences.getBoolean("notification_permission_prompted", false)) return
        try {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            preferences.edit().putBoolean("notification_permission_prompted", true).apply()
        } catch (error: IllegalStateException) {
            // A lifecycle timing issue must not consume the user's one-time prompt.
            Log.w("eShare-Permission", "Unable to request notification permission now.", error)
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.all { it }) {
                prepareReceiveStart()
            } else {
                setStatus("Izin ditolak. Hotspot lokal butuh izin perangkat Wi-Fi terdekat / lokasi.")
            }
        }

    private val sendPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.all { it }) {
                if (pendingJoinAfterPermission) {
                    pendingJoinAfterPermission = false
                    connectToSharingArea()
                } else {
                    sendFiles()
                }
            } else {
                pendingJoinAfterPermission = false
                setStatus("Izin ditolak. Join hotspot penerima butuh izin perangkat Wi-Fi terdekat / lokasi.")
            }
        }

    // Pemilihan berkas untuk fitur Kirim dilakukan di browser internal eShare.
    // Tidak membuka pemilih dokumen bawaan Android.
    private var sendSelectionMode = false
    // Menandai pilihan File Manager yang menunggu Sharing Area dibuat/dimasuki.
    private var pendingManagerSendReturn = false
    private var startupArchiveCleanupNotice = false
    private var startupPendingSendUnavailableCount = 0
    private var startupPendingSendQueuePersistFailed = false

    private fun startSendFileSelection() {
        // File boleh dipilih sebelum peer tersedia. finishSendFileSelection()
        // menyimpan pilihan dan mengembalikan pengguna ke alur Buat/Gabung Area.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingFileManagerPermission = true
            pendingSendFileSelection = true
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 4102)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            pendingFileManagerPermission = true
            pendingSendFileSelection = true
            AlertDialog.Builder(this)
                .setTitle("Izin akses file")
                .setMessage("Izinkan eShare membaca penyimpanan agar file dapat dipilih langsung di dalam aplikasi.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Buka Pengaturan") { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName")))
                    } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }.show()
            return
        }
        selectedManagerFiles.clear()
        managerRangeAnchorIndex = -1
        managerSearchQuery = ""
        managerSearchVisible = false
        managerQuickFilter = null
        managerDirectory = Environment.getExternalStorageDirectory()
        sendSelectionMode = true
        showFileManager()
    }

    private fun finishSendFileSelection() {
        val selected = selectedManagerFiles.filter { it.exists() && it.canRead() }
        if (selected.isEmpty()) {
            setStatus("Pilih minimal satu file atau folder yang bisa dibaca.")
            return
        }
        fun continueWithUris(uris: List<Uri>) {
            val previousUris = selectedUris.toList()
            val previousBatchId = pendingSendBatchId
            selectedUris.clear()
            selectedUris.addAll(uris)
            resetPendingSendBatchId()
            if (!persistPendingSendQueue()) {
                selectedUris.clear()
                selectedUris.addAll(previousUris)
                pendingSendBatchId = previousBatchId
                setStatus("Antrean baru belum berhasil disimpan. Pilihan file sebelumnya tetap dipertahankan.")
                updateFileText()
                return
            }
            // Tujuan retry lama hanya diganti setelah antrean baru tersimpan permanen.
            retrySendTargetPeerId = null
            retrySendDirectSession = null
            updateFileText()
            if (hasAnyTransferPeer()) {
                pendingManagerSendReturn = false
                selectedManagerFiles.clear()
                managerRangeAnchorIndex = -1
                sendSelectionMode = false
                chooseTransferRecipient()
            } else {
                // Simpan pilihan dan URI selama pengguna membuat atau bergabung ke area.
                pendingManagerSendReturn = true
                sendSelectionMode = true
                setStatus("Pilihan file disimpan. Buat atau gabung Sharing Area untuk melanjutkan.")
                showDashboard()
            }
        }
        val folders = selected.filter { it.isDirectory }
        val files = selected.filter { it.isFile }
        if (folders.isEmpty()) {
            continueWithUris(files.map { Uri.fromFile(it) })
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Kirim folder sebagai ZIP?")
            .setMessage("Folder yang dipilih akan dikemas menjadi arsip ZIP sementara sebelum dikirim. File biasa tetap dikirim apa adanya.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Lanjutkan") { _, _ -> prepareManagerFolderSend(selected, files, ::continueWithUris) }
            .show()
    }

    private fun prepareManagerFolderSend(selected: List<File>, files: List<File>, continueWithUris: (List<Uri>) -> Unit) {
        val progress = ProgressDialog(this).apply {
            setTitle("Menyiapkan folder")
            setMessage("Memindai dan mengemas folder…")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            show()
        }
        Thread {
            var archive: File? = null
            var failure: Exception? = null
            try {
                val tempDirectory = File(cacheDir, "manager-send").apply { mkdirs() }
                archive = File(tempDirectory, "eShare-folder-${System.currentTimeMillis()}.zip")
                val zip = net.lingala.zip4j.ZipFile(archive)
                zip.setRunInThread(true)
                val parameters = net.lingala.zip4j.model.ZipParameters().apply {
                    compressionMethod = net.lingala.zip4j.model.enums.CompressionMethod.DEFLATE
                    compressionLevel = net.lingala.zip4j.model.enums.CompressionLevel.NORMAL
                }
                val selectedFolders = selected.filter { it.isDirectory }
                fun canonicalPath(file: File): String =
                    runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                // Folder bertingkat tidak perlu dikemas dua kali. File yang sudah
                // berada di dalam folder terpilih juga tidak dikirim sebagai item kedua.
                val topLevelFolders = selectedFolders.filter { folder ->
                    val path = canonicalPath(folder)
                    selectedFolders.none { other ->
                        other != folder &&
                            path.startsWith(canonicalPath(other).trimEnd(File.separatorChar) + File.separator)
                    }
                }
                topLevelFolders.forEachIndexed { index, source ->
                    if (!source.exists() || !source.isDirectory || !source.canRead()) {
                        throw IOException("Folder tidak bisa dibaca: ${source.name}")
                    }
                    zip.addFolder(source, parameters)
                    val monitor = zip.progressMonitor
                    while (monitor.state == net.lingala.zip4j.progress.ProgressMonitor.State.BUSY) {
                        val itemPercent = monitor.percentDone.coerceIn(0, 99)
                        val overallPercent = ((index * 100L + itemPercent) / topLevelFolders.size)
                            .toInt().coerceIn(0, 99)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                progress.progress = overallPercent
                                progress.setMessage("Mengemas ${source.name} • ${itemPercent}%")
                            }
                        }
                        Thread.sleep(100L)
                    }
                    if (monitor.result == net.lingala.zip4j.progress.ProgressMonitor.Result.ERROR) {
                        throw IOException(monitor.exception?.message ?: "Gagal mengemas folder ${source.name}.")
                    }
                    val completed = (((index + 1) * 100L) / topLevelFolders.size)
                        .toInt().coerceAtMost(99)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            progress.progress = completed
                            progress.setMessage("Selesai: ${source.name}")
                        }
                    }
                }
                if (topLevelFolders.isEmpty()) throw IOException("Tidak ada folder yang bisa dikemas.")
                if (archive?.isFile != true || (archive?.length() ?: 0L) <= 0L) {
                    throw IOException("Arsip ZIP kosong atau tidak terbentuk.")
                }
            } catch (error: Exception) {
                failure = error
                archive?.delete()
            }
            runOnUiThread {
                progress.dismiss()
                if (failure != null || archive?.isFile != true) {
                    setStatus("Gagal menyiapkan folder untuk dikirim: ${failure?.message ?: "ZIP tidak terbentuk"}")
                    return@runOnUiThread
                }
                val selectedFolders = selected.filter { it.isDirectory }
                fun canonicalPath(file: File): String =
                    runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                val standaloneFiles = files.filter { file ->
                    val path = canonicalPath(file)
                    selectedFolders.none { folder ->
                        path.startsWith(canonicalPath(folder).trimEnd(File.separatorChar) + File.separator)
                    }
                }
                continueWithUris(standaloneFiles.map { Uri.fromFile(it) } + Uri.fromFile(archive!!))
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.EShareAppTheme)
        super.onCreate(savedInstanceState)
        // Aktifkan edge-to-edge agar WindowInsets sistem diteruskan ke RecyclerView.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        localDeviceLabel = localDeviceIdentity()
        managerDisplayMode = getSharedPreferences("eshare_file_manager", Context.MODE_PRIVATE)
            .getInt("display_mode", 0).coerceIn(0, 2)
        restoreSharingHistory()
        restorePendingSendQueue()
        cleanupStaleManagerSendArchives()
        cleanupStaleManagerShareArchives()
        EShareDiagnosticLog.initialize(applicationContext)
        cleanupInterruptedPendingReceives()
        cleanupInterruptedManagerStaging()
        setContentView(buildUi())
        ensureFloatingTransferPill()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (scannerPageOpen) {
                    scannerPageOpen = false
                    autoSendAfterInitialJoin = false
                    showDashboard()
                } else if (standalonePreviewBackAction != null) {
                    standalonePreviewBackAction?.invoke()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
        val openedFromExternalFile = intent?.action == Intent.ACTION_SEND ||
            intent?.action == Intent.ACTION_SEND_MULTIPLE || intent?.action == Intent.ACTION_VIEW
        showDashboard()
        val showFirstRunOnboarding = !openedFromExternalFile &&
            !getSharedPreferences("eshare_onboarding", Context.MODE_PRIVATE)
                .getBoolean("completed", false)
        if (showFirstRunOnboarding) {
            showOnboarding()
        }
        // Reattach the current screen to sessions that outlive Activity recreation.
        createSessionListener()
        attachOutgoingTransferObserver()
        attachHostRuntimeObserver()
        sending = outgoingTransferRuntime.isSending || connectionAttemptActive
        setStatus("Buat Area atau Gabung Area untuk mulai berbagi.")
        if (startupArchiveCleanupNotice) {
            setStatus(
                when {
                    startupPendingSendUnavailableCount > 0 ->
                        "${startupPendingSendUnavailableCount} file dari antrean sebelumnya tidak lagi bisa diakses. Tidak ada file yang dikirim sebagian; bagikan ulang seluruh pilihan file."
                    startupPendingSendQueuePersistFailed ->
                        "Antrean lama belum berhasil diperbarui. Pengiriman ditahan; pilih dan bagikan ulang file agar antrean tersimpan dengan aman."
                    else ->
                        "Antrean lama diperbarui. Jika file dari aplikasi lain tidak bisa dipulihkan, bagikan ulang file tersebut."
                }
            )
            startupArchiveCleanupNotice = false
        }
        handleIncomingFileIntent(intent)
        if (!showFirstRunOnboarding) requestInitialPermissionsOnce()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingFileIntent(intent)
    }

    /**
     * Terima file dari menu Bagikan / Buka dengan Android.
     * ACTION_SEND menyimpan URI asli agar file besar tidak perlu disalin.
     * ACTION_VIEW memakai cache sementara karena viewer internal berbasis File.
     */
    private fun handleIncomingFileIntent(incoming: Intent?) {
        if (incoming == null) return
        val action = incoming.action ?: return
        try {
            when (action) {
                Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                    val extraUris = when (action) {
                        Intent.ACTION_SEND_MULTIPLE ->
                            incoming.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.toList().orEmpty()
                        else -> listOfNotNull(incoming.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                    }
                    val clipUris = (0 until (incoming.clipData?.itemCount ?: 0)).mapNotNull { index ->
                        incoming.clipData?.getItemAt(index)?.uri
                    }
                    val incomingUris = (extraUris + clipUris).distinct()
                    if (incomingUris.isEmpty()) {
                        setStatus("Aplikasi sumber tidak menyertakan file yang bisa dibagikan.")
                        return
                    }
                    // Catat grant yang sudah dimiliki agar grant baru bisa dilepas
                    // bila penyimpanan antrean gagal setelah takePersistable berhasil.
                    val persistedUrisBeforeShare = contentResolver.persistedUriPermissions
                        .asSequence()
                        .filter { it.isReadPermission }
                        .map { it.uri }
                        .toSet()
                    // Minta izin persisten bila penyedia membagikan URI dengan
                    // flag persistable. Jika tidak, antrean hanya dapat dipulihkan
                    // selama izin sementara Android masih berlaku.
                    val hasReadGrant =
                        incoming.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0
                    val hasPersistableGrant =
                        incoming.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0
                    if (hasReadGrant && hasPersistableGrant) {
                        incomingUris.filter { it.scheme == "content" }.forEach { uri ->
                            runCatching {
                                contentResolver.takePersistableUriPermission(
                                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            }.onFailure { error ->
                                EShareDiagnosticLog.record(
                                    "send-queue",
                                    "Unable to persist incoming URI read grant: " + error.message
                                )
                            }
                        }
                    } else if (!hasReadGrant) {
                        EShareDiagnosticLog.record(
                            "send-queue",
                            "Incoming share did not include a read permission flag; recovery depends on the provider's temporary grant."
                        )
                    }
                    val previousUris = selectedUris.toList()
                    val previousBatchId = pendingSendBatchId
                    selectedUris.clear()
                    selectedUris.addAll(incomingUris)
                    resetPendingSendBatchId()
                    if (!persistPendingSendQueue()) {
                        // Restore the previous in-memory queue before returning.
                        selectedUris.clear()
                        selectedUris.addAll(previousUris)
                        pendingSendBatchId = previousBatchId
                        // Release only grants newly acquired for this share. A URI
                        // still referenced by the previous queue must retain access.
                        incomingUris.asSequence()
                            .filter {
                                it.scheme == "content" &&
                                    it !in persistedUrisBeforeShare &&
                                    it !in previousUris
                            }
                            .forEach { uri ->
                                runCatching {
                                    contentResolver.releasePersistableUriPermission(
                                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    )
                                }.onFailure { error ->
                                    EShareDiagnosticLog.record(
                                        "send-queue",
                                        "Unable to roll back URI permission after queue commit failure: " +
                                            error.message
                                    )
                                }
                            }
                        setStatus("Antrean baru belum berhasil disimpan. Pilihan file sebelumnya tetap dipertahankan.")
                        updateFileText()
                        return
                    }
                    selectedManagerFiles.clear()
                    sendSelectionMode = false
                    updateFileText()
                    showDashboard()
                    if (hasAnyTransferPeer()) {
                        chooseTransferRecipient()
                    } else {
                        autoSendAfterInitialJoin = true
                        setStatus("${incomingUris.size} file siap dikirim. Buat atau gabung Sharing Area untuk melanjutkan.")
                    }
                }
                Intent.ACTION_VIEW -> {
                    val uri = incoming.data ?: return
                    val displayName = outgoingFileMetadataReader.read(uri).name
                    val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "shared_file" }
                    val cacheDir = File(cacheDir, "external_open").apply { mkdirs() }
                    val stagedFile = File(cacheDir, "${System.currentTimeMillis()}_$safeName")
                    val input = if (uri.scheme == "file") {
                        FileInputStream(File(uri.path ?: throw IOException("Lokasi file tidak valid.")))
                    } else {
                        contentResolver.openInputStream(uri) ?: throw IOException("Tidak bisa membaca file dari aplikasi sumber.")
                    }
                    input.use { source ->
                        java.io.FileOutputStream(stagedFile).use { target -> source.copyTo(target) }
                    }
                    if (!clearPendingSendQueueSafely()) {
                        stagedFile.delete()
                        setStatus("Antrean pengiriman sebelumnya belum berhasil dibersihkan. File tidak jadi dibuka agar pilihan lama tetap aman.")
                        return
                    }
                    selectedManagerFiles.clear()
                    showDashboard()
                    openManagerFile(stagedFile)
                }
            }
        } catch (e: Exception) {
            Log.e("eShare-ExternalIntent", "Unable to handle incoming file intent", e)
            setStatus("eShare tidak bisa membuka file tersebut: ${e.message ?: "format tidak didukung"}.")
            showDashboard()
        } finally {
            incoming.action = null
            incoming.data = null
            incoming.clipData = null
            incoming.removeExtra(Intent.EXTRA_STREAM)
        }
    }

    /**
     * Minta izin penting sekali pada pembukaan pertama aplikasi.
     * Android tetap mewajibkan pengguna mengonfirmasi akses Semua File di Settings.
     */
    private fun requestInitialPermissionsOnce() {
        val prefs = getSharedPreferences("eshare_permission_setup", Context.MODE_PRIVATE)
        if (prefs.getBoolean("initial_setup_requested", false)) return
        showPermissionGuide()
    }

    private fun startInitialPermissionRequests() {
        getSharedPreferences("eshare_permission_setup", Context.MODE_PRIVATE)
            .edit().putBoolean("initial_setup_requested", true).apply()

        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.NEARBY_WIFI_DEVICES
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.POST_NOTIFICATIONS
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.ACCESS_FINE_LOCATION
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                needed += Manifest.permission.READ_EXTERNAL_STORAGE
            }
        }
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.BLUETOOTH_CONNECT
        }

        if (needed.isNotEmpty()) firstLaunchPermissionLauncher.launch(needed.toTypedArray())
        else continueInitialFilePermissionSetup()
    }

    private fun continueInitialFilePermissionSetup() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
            showDashboard()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Izin pengelola file")
            .setMessage("Agar File Manager eShare dapat menampilkan dan mengelola file serta folder di perangkat, aktifkan izin Izinkan akses untuk mengelola semua file pada halaman Pengaturan berikutnya.")
            .setNegativeButton("Nanti") { _, _ -> showDashboard() }
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                try {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
                showDashboard()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (pendingFileManagerPermission) {
            val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
                else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                pendingFileManagerPermission = false
                if (pendingSendFileSelection) {
                    pendingSendFileSelection = false
                    startSendFileSelection()
                } else {
                    openFileManager()
                }
            }
        }
        pendingApkInstall?.let { apk ->
            pendingApkInstall = null
            if (!apk.isFile || !apk.canRead()) {
                setStatus("File APK tidak ditemukan atau tidak dapat dibaca.")
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()) {
                launchManagerApkInstaller(apk)
            } else {
                setStatus("Izin instalasi aplikasi belum diaktifkan. Pilih Install pada file APK untuk mencoba lagi.")
            }
        }
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (pendingSendAfterWifi && wifiManager.isWifiEnabled) {
            pendingSendAfterWifi = false
            setStatus("Wi-Fi aktif. Melanjutkan pengiriman...")
            Handler(Looper.getMainLooper()).post { sendFiles() }
        } else if (pendingScanAfterWifi && wifiManager.isWifiEnabled) {
            pendingScanAfterWifi = false
            setStatus("Wi-Fi aktif. Membuka pemindai QR...")
            Handler(Looper.getMainLooper()).post { scanQr() }
        } else if (pendingJoinAfterWifi && wifiManager.isWifiEnabled) {
            pendingJoinAfterWifi = false
            setStatus("Wi-Fi aktif. Melanjutkan koneksi Sharing Area...")
            Handler(Looper.getMainLooper()).post { connectToSharingArea() }
        }
    }

    override fun onStart() {
        super.onStart()
        orbitActivityStarted = true
        startSharingOrbitAnimationIfNeeded()
        activeManagerProgressUi?.let { startManagerOrbitAnimation(it) }
    }

    override fun onStop() {
        // Pause visual work while the Activity is not visible; retain the request
        // so the beam can resume when the user returns to the Sharing Area.
        orbitActivityStarted = false
        stopSharingOrbitAnimation(clearRequest = false)
        managerOrbitAnimator?.cancel()
        managerOrbitAnimator = null
        managerOperationAnimator?.cancel()
        managerOperationAnimator = null
        super.onStop()
    }

    override fun onDestroy() {
        stopSharingOrbitAnimation()
        stopCameraScanner()
        stopReceiveQrAnimation()
        // Activity dapat dibuat ulang saat sistem membuka pemilih dokumen atau
        // menangani perubahan konfigurasi. Itu bukan perintah keluar dari Area.
        // Jangan tutup socket/SoftAP atau lease Wi-Fi selama Activity belum finishing.
        if (isFinishing) {
            // Gunakan jalur pembatalan yang sama dengan tombol Batal agar stream,
            // worker, token dan socket dibersihkan konsisten saat Activity ditutup.
            if (activeSendSession != null) requestActiveSendCancellation()
            stopReceive(showStatus = false)
            unregisterNetworkCallback()
        }
        appRuntime.sessionListenerBridge.detach(attachedSessionListener)
        attachedSessionListener = null
        incomingTransferRuntime.detach(attachedIncomingTransferObserver)
        attachedIncomingTransferObserver = null
        outgoingTransferRuntime.detach(attachedOutgoingTransferObserver)
        attachedOutgoingTransferObserver = null
        hostRuntime.detach(attachedHostRuntimeObserver)
        attachedHostRuntimeObserver = null
        super.onDestroy()
    }

    // ---------- UI ----------

    private fun buildUi(): View {
        screenHost = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#0D1713"), Color.parseColor("#0A120F"), Color.parseColor("#08100D")))
        }
        return screenHost
    }

    private fun pageRoot(includeNavigationInset: Boolean = true): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(eshareDp(20), eshareDp(28), eshareDp(20), eshareDp(20))
        setBackgroundColor(Color.parseColor("#0A120F"))
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        // Halaman penuh memakai edge-to-edge; semua aksi di bagian bawah harus
        // berhenti di atas navigation gesture / three-button bar Android.
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // Pastikan header halaman Saya berada di bawah status bar, termasuk
            // pada perangkat dengan cutout / status bar yang lebih tinggi.
            view.setPadding(
                eshareDp(20),
                eshareDp(32) + bars.top,
                eshareDp(20),
                if (includeNavigationInset) eshareDp(20) + bars.bottom else 0
            )
            insets
        }
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                ViewCompat.requestApplyInsets(view)
                view.removeOnAttachStateChangeListener(this)
            }
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
    }

    private fun showOnboarding() {
        replaceScreen(
            EShareOnboardingView(
                activity = this,
                onFinish = {
                    showDashboard()
                    showPermissionGuide()
                }
            )
        )
    }

    private fun showDashboard() {
        stopSharingOrbitAnimation()
        val connected = sharingSession?.isConnected() == true ||
            hostSessions.any { it.isConnected() }
        val areaActive = isSharingAreaActive()
        stopReceiveQrAnimation()
        scannerPageOpen = false
        stopCameraScanner()
        val root = LinearLayout(this).apply {
            tag = "eshare-dashboard"
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            // One restrained base gradient; avoid multiple dark bands near the bottom nav.
            val base = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#0B1511"),
                    Color.parseColor("#09110E")
                )
            )
            val topGlow = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                setGradientCenter(0.5f, 0.02f)
                gradientRadius = eshareDp(235).toFloat()
                colors = intArrayOf(Color.parseColor("#2410D98A"), Color.TRANSPARENT)
            }
            setBackground(LayerDrawable(arrayOf(base, topGlow)))
            setPadding(eshareDp(20), eshareDp(24), eshareDp(20), 0)
            layoutParams = FrameLayout.LayoutParams(-1, -1)
            // Beranda memakai edge-to-edge juga: mulai header setelah status bar,
            // tanpa mengubah inset bawah yang sudah ditangani bottom navigation.
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
                view.setPadding(eshareDp(20), eshareDp(24) + topInset, eshareDp(20), 0)
                insets
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    ViewCompat.requestApplyInsets(view)
                    view.removeOnAttachStateChangeListener(this)
                }
                override fun onViewDetachedFromWindow(view: View) = Unit
            })
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            clipChildren = false
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(eshareDp(20), 0, eshareDp(20), eshareDp(12))
        }

        // Exact home composition from index.html: brand, two actions, device card, footnote.
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
            setPadding(0, eshareDp(32), 0, eshareDp(20))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_send)
            setColorFilter(Color.parseColor("#04150D"))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(eshareDp(18), eshareDp(18), eshareDp(18), eshareDp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#12E393"), Color.parseColor("#0D9488"))
            ).apply { cornerRadius = eshareDp(20).toFloat() }
            elevation = eshareDp(9).toFloat()
            layoutParams = LinearLayout.LayoutParams(eshareDp(68), eshareDp(68))
        }
        // Matches index.html .float-y: 0 → -6dp → 0, 3.4s ease-in-out forever.
        val logoFloat = ValueAnimator.ofFloat(0f, -eshareDp(6).toFloat()).apply {
            duration = 1700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { animation ->
                logo.translationY = animation.animatedValue as Float
            }
        }
        logo.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) { if (!logoFloat.isStarted) logoFloat.start() }
            override fun onViewDetachedFromWindow(view: View) { logoFloat.cancel(); logo.translationY = 0f }
        })
        hero.addView(logo)

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(14) }
        }
        brand.addView(TextView(this).apply {
            text = "e"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
            includeFontPadding = false
        })
        brand.addView(TextView(this).apply {
            text = "Share"
            textSize = 30f
            setTextColor(Color.parseColor("#10D98A"))
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
            includeFontPadding = false
        })
        hero.addView(brand)
        val connectionLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(8) }
        }
        connectionLine.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_wifi_off)
            setColorFilter(Color.parseColor("#10D98A"))
            layoutParams = LinearLayout.LayoutParams(eshareDp(13), eshareDp(13)).apply { marginEnd = eshareDp(6) }
        })
        connectionLine.addView(TextView(this).apply {
            text = "Transfer langsung • tanpa internet"
            textSize = 12f
            setTextColor(Color.parseColor("#93A89E"))
            typeface = plusJakartaTypeface
        })
        hero.addView(connectionLine)
        content.addView(hero)

        // Pilihan dari File Manager tetap tersimpan saat pengguna membuat / bergabung ke area.
        if (pendingManagerSendReturn && selectedUris.isNotEmpty()) {
            val pendingCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(13), eshareDp(11), eshareDp(13), eshareDp(11))
                background = eshareRounded(Color.parseColor("#101F18"), 14, Color.parseColor("#315B48"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(12) }
            }
            val pendingCopy = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            pendingCopy.addView(TextView(this).apply {
                text = "${selectedUris.size} item tersimpan"
                textSize = 13f
                setTextColor(Color.WHITE)
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
            })
            pendingCopy.addView(TextView(this).apply {
                text = "Pilihan tersimpan • lanjutkan setelah area siap"
                textSize = 10f
                setTextColor(Color.parseColor("#93A89E"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(3) }
            })
            pendingCard.addView(pendingCopy)
            val cancelPending = TextView(this).apply {
                text = "BATAL"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#FCA5A5"))
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                setPadding(eshareDp(13), eshareDp(9), eshareDp(13), eshareDp(9))
                background = eshareRounded(Color.parseColor("#20F87171"), 20, Color.parseColor("#55F87171"))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (!clearPendingSendQueueSafely()) {
                        setStatus("Antrean belum berhasil dibatalkan. Pilihan file tetap dipertahankan.")
                        return@setOnClickListener
                    }
                    pendingManagerSendReturn = false
                    sendSelectionMode = true
                    setStatus("Kembali ke pilihan file.")
                    showFileManager()
                }
            }
            pendingCard.addView(cancelPending)
            content.addView(pendingCard)
        }

// Home saat sesi aktif: komposisi mengikuti Mockup 08.
        if (areaActive) {
            val returnToSharing = LinearLayout(this).apply {
                tag = "eshare-return-to-sharing"
                orientation = LinearLayout.VERTICAL
                setPadding(eshareDp(13), eshareDp(13), eshareDp(13), eshareDp(12))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#16E68D"), Color.parseColor("#079A6A"))
                ).apply {
                    cornerRadius = eshareDp(20).toFloat()
                    setStroke(eshareDp(1), Color.parseColor("#5A6EF0B5"))
                }
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = eshareDp(12)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (isSharingAreaActive()) {
                        EShareDiagnosticLog.record("navigation", "Returned to active Sharing Area from dashboard")
                        showSharingAreaPage()
                    } else {
                        EShareDiagnosticLog.record("navigation", "Return-to-Sharing pressed after session ended")
                        showDashboard()
                        setStatus("Sesi Sharing Area sudah terputus. Hubungkan kembali untuk memulai sesi baru.")
                    }
                }
            }

            val actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val enterIcon = FrameLayout(this).apply {
                background = eshareRounded(Color.parseColor("#9FFFFFFF"), 15)
                layoutParams = LinearLayout.LayoutParams(eshareDp(54), eshareDp(54)).apply {
                    marginEnd = eshareDp(12)
                }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.eshare_ic_enter_area)
                    setColorFilter(Color.parseColor("#05251A"))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = FrameLayout.LayoutParams(
                        eshareDp(31), eshareDp(31), Gravity.CENTER
                    )
                    contentDescription = "Masuk ke Sharing Area"
                })
            }
            actionRow.addView(enterIcon)

            val returnCopy = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            returnCopy.addView(TextView(this).apply {
                text = "KEMBALI KE SHARING AREA"
                textSize = 14f
                setTextColor(Color.parseColor("#04251A"))
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                letterSpacing = 0.005f
                includeFontPadding = false
            })
            returnCopy.addView(TextView(this).apply {
                text = if (connected) "2 perangkat terhubung" else "1 perangkat • menunggu anggota"
                textSize = 11f
                setTextColor(Color.parseColor("#C804251A"))
                typeface = Typeface.create(plusJakartaTypeface, 500, false)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = eshareDp(4)
                }
            })
            actionRow.addView(returnCopy)
            actionRow.addView(ImageView(this).apply {
                setImageResource(R.drawable.eshare_ic_chevron_right)
                setColorFilter(Color.parseColor("#063B29"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(22), eshareDp(22))
                contentDescription = null
            })
            returnToSharing.addView(actionRow)

            val memberStrip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(9), eshareDp(8), eshareDp(9), eshareDp(8))
                background = eshareRounded(Color.parseColor("#38FFFFFF"), 15, Color.parseColor("#35FFFFFF"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = eshareDp(11)
                }
            }
            val connectionStatus = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(8), eshareDp(6), eshareDp(9), eshareDp(6))
                background = eshareRounded(
                    if (connected) Color.parseColor("#D9FBEA") else Color.parseColor("#FFF1CF"),
                    20,
                    if (connected) Color.parseColor("#55B98A") else Color.parseColor("#D9A441")
                )
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                    marginEnd = eshareDp(8)
                }
            }
            val connectionDot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (connected) Color.parseColor("#078A55") else Color.parseColor("#B7791F"))
                    setStroke(eshareDp(2), if (connected) Color.WHITE else Color.parseColor("#FFF9E9"))
                }
                layoutParams = LinearLayout.LayoutParams(eshareDp(9), eshareDp(9)).apply {
                    marginEnd = eshareDp(6)
                }
                alpha = 1f
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    private var pulse: ValueAnimator? = null
                    override fun onViewAttachedToWindow(view: View) {
                        if (pulse?.isRunning == true) return
                        pulse = ValueAnimator.ofFloat(0.88f, 1f).apply {
                            duration = 850L
                            repeatCount = ValueAnimator.INFINITE
                            repeatMode = ValueAnimator.REVERSE
                            addUpdateListener { value ->
                                val level = value.animatedValue as Float
                                view.alpha = level
                                view.scaleX = 0.94f + (level - 0.88f) * 0.5f
                                view.scaleY = view.scaleX
                            }
                            start()
                        }
                    }
                    override fun onViewDetachedFromWindow(view: View) {
                        pulse?.cancel()
                        pulse = null
                        view.alpha = 1f
                        view.scaleX = 1f
                        view.scaleY = 1f
                    }
                })
            }
            connectionStatus.addView(connectionDot)
            connectionStatus.addView(TextView(this).apply {
                text = if (connected) "Terhubung" else "Menunggu"
                textSize = 10f
                setTextColor(if (connected) Color.parseColor("#075B3A") else Color.parseColor("#80520D"))
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                includeFontPadding = false
            })
            memberStrip.addView(connectionStatus)

            memberStrip.addView(View(this).apply {
                setBackgroundColor(Color.parseColor("#3A05251A"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(1), eshareDp(31)).apply {
                    marginEnd = eshareDp(8)
                }
            })

            fun addMemberChip(title: String, subtitle: String, tint: Int, waiting: Boolean) {
                val chip = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                chip.addView(ImageView(this).apply {
                    setImageResource(
                        if (waiting) R.drawable.eshare_ic_add else R.drawable.eshare_ic_smartphone
                    )
                    setColorFilter(tint)
                    setPadding(eshareDp(4), eshareDp(4), eshareDp(4), eshareDp(4))
                    background = eshareRounded(Color.parseColor("#45FFFFFF"), 9)
                    layoutParams = LinearLayout.LayoutParams(eshareDp(31), eshareDp(31)).apply {
                        marginEnd = eshareDp(6)
                    }
                    contentDescription = "Perangkat"
                })
                val labels = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                labels.addView(TextView(this@MainActivity).apply {
                    text = title
                    textSize = 9.5f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(Color.parseColor("#05251A"))
                    typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                    includeFontPadding = false
                })
                labels.addView(TextView(this@MainActivity).apply {
                    text = subtitle
                    textSize = 8.5f
                    maxLines = 1
                    setTextColor(Color.parseColor("#B804251A"))
                    typeface = plusJakartaTypeface
                    includeFontPadding = false
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = eshareDp(2)
                    }
                })
                chip.addView(labels)
                memberStrip.addView(chip)
            }
            addMemberChip(
                localDeviceDisplayName(),
                if (isSharingAreaHost()) "Host" else "Anggota",
                Color.parseColor("#064A34"),
                false
            )
            memberStrip.addView(View(this).apply {
                setBackgroundColor(Color.parseColor("#3A05251A"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(1), eshareDp(31)).apply {
                    marginStart = eshareDp(6)
                    marginEnd = eshareDp(7)
                }
            })
            // Gunakan identitas peer aktual dari snapshot sesi, bukan label generik.
            // Pada host, peer yang dicari adalah anggota selain host; pada anggota,
            // peer host ditampilkan sebagai perangkat yang terhubung.
            val connectedPeer = if (!connected) null else {
                val snapshot = sharingMembers.toList()
                if (isSharingAreaHost()) {
                    snapshot.firstOrNull { it.id != "host" }
                } else {
                    snapshot.firstOrNull { it.id == "host" } ?: snapshot.firstOrNull()
                }
            }
            val remoteIdentity = connectedPeer?.name.orEmpty()
            val remoteName = if (remoteIdentity.isNotBlank()) {
                displaySharingDeviceName(remoteIdentity)
            } else {
                "Menunggu"
            }
            val remoteId = remoteIdentity.substringAfterLast("·", "").trim()
                .takeIf { it.isNotBlank() && it != remoteIdentity }
                ?.let { "ID: ${it.uppercase(Locale.US)}" }
                ?: if (connected) "Terhubung" else "Belum online"
            addMemberChip(
                remoteName,
                remoteId,
                Color.parseColor("#064A34"),
                !connected || connectedPeer == null
            )
            returnToSharing.addView(memberStrip)
            content.addView(returnToSharing)
        }

        fun actionCard(
            title: String,
            subtitle: String,
            iconRes: Int,
            primary: Boolean,
            onClick: () -> Unit
        ) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(16), eshareDp(16), eshareDp(16), eshareDp(16))
                background = if (primary) {
                    GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(Color.parseColor("#12E393"), Color.parseColor("#059669"))
                    ).apply { cornerRadius = eshareDp(18).toFloat() }
                } else {
                    eshareRounded(Color.parseColor("#0FFFFFFF"), 18, Color.parseColor("#24FFFFFF"))
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (primary) {
                        isEnabled = false
                        val decor = window.decorView as? ViewGroup
                        if (decor != null) {
                            EShareRadarLaunchOverlay.play(decor) {
                                isEnabled = true
                                onClick()
                            }
                        } else {
                            isEnabled = true
                            onClick()
                        }
                    } else {
                        onClick()
                    }
                }
                elevation = if (primary) eshareDp(7).toFloat() else 0f
            }
            val copy = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            val titleRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(
                when (iconRes) {
                    R.drawable.eshare_ic_add -> EShareRadarIconView(
                        this@MainActivity, if (primary) Color.parseColor("#04150D") else Color.parseColor("#5EEAD4")
                    )
                    R.drawable.eshare_ic_qr_scan -> EShareQrScanIconView(this@MainActivity)
                    else -> ImageView(this@MainActivity).apply {
                        setImageResource(iconRes)
                        setColorFilter(if (primary) Color.parseColor("#04150D") else Color.parseColor("#5EEAD4"))
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20)).apply {
                        marginEnd = eshareDp(8)
                    }
                    contentDescription = when (iconRes) {
                        R.drawable.eshare_ic_add -> "Radar buat area"
                        R.drawable.eshare_ic_qr_scan -> "Pemindai QR"
                        else -> null
                    }
                }
            )
            titleRow.addView(TextView(this@MainActivity).apply {
                text = title
                textSize = 19f
                setTextColor(if (primary) Color.parseColor("#04150D") else Color.WHITE)
                // index.html: text-[19px] font-extrabold tracking-wide.
                typeface = Typeface.create(plusJakartaTypeface, 800, false)
                tag = "eshare_weight_800"
                letterSpacing = 0.025f
                includeFontPadding = false
            })
            copy.addView(titleRow)
            copy.addView(TextView(this@MainActivity).apply {
                text = subtitle
                textSize = 12f
                setTextColor(
                    if (primary) Color.parseColor("#B304150D")
                    else Color.parseColor("#93A89E")
                )
                // index.html: Kirim font-semibold; Terima font-medium.
                typeface = Typeface.create(plusJakartaTypeface, if (primary) 600 else 500, false)
                tag = if (primary) "eshare_weight_600" else "eshare_weight_500"
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(3) }
            })
            card.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.eshare_ic_chevron_right)
                setColorFilter(if (primary) Color.parseColor("#9904150D") else Color.parseColor("#66FFFFFF"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(22), eshareDp(22))
            })
            content.addView(card)
        }

        if (!areaActive) {
            actionCard("BUAT AREA", "Buat ruang dan undang perangkat lain", R.drawable.eshare_ic_add, true) {
                startReceive()
            }
            (content.getChildAt(content.childCount - 1).layoutParams as LinearLayout.LayoutParams).bottomMargin = eshareDp(12)

            actionCard("GABUNG AREA", "Scan QR undangan dari Host", R.drawable.eshare_ic_qr_scan, false) {
                beginJoinArea()
            }
            (content.getChildAt(content.childCount - 1).layoutParams as LinearLayout.LayoutParams).bottomMargin = eshareDp(10)
        }

        // File Manager is a first-class home action, directly below Terima.
        actionCard("FILE MANAGER", "Jelajahi, cari, dan kelola file di perangkat", R.drawable.eshare_ic_folder, false) {
            managerOpenedFromProfile = false
            openFileManager()
        }
        (content.getChildAt(content.childCount - 1).layoutParams as LinearLayout.LayoutParams).apply {
            bottomMargin = eshareDp(12)
        }.also { content.getChildAt(content.childCount - 1).layoutParams = it }

        val deviceCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(eshareDp(14), eshareDp(12), eshareDp(14), eshareDp(12))
            background = eshareRounded(Color.parseColor("#0AFFFFFF"), 16, Color.parseColor("#17FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(16) }
        }
        deviceCard.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_smartphone)
            setColorFilter(Color.parseColor("#5EEAD4"))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(eshareDp(10), eshareDp(10), eshareDp(10), eshareDp(10))
            background = eshareRounded(Color.parseColor("#2614B8A6"), 12)
            layoutParams = LinearLayout.LayoutParams(eshareDp(40), eshareDp(40)).apply { marginEnd = eshareDp(12) }
        })
        val deviceInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        deviceInfo.addView(TextView(this).apply {
            text = localDeviceDisplayName()
            setTextSize(13f)
            setTextColor(Color.parseColor("#EEF7F2"))
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
        })
        deviceInfo.addView(TextView(this).apply {
            text = "Android ${Build.VERSION.RELEASE} • siap berbagi"
            textSize = 11f
            setTextColor(Color.parseColor("#93A89E"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(2) }
        })
        deviceCard.addView(deviceInfo, LinearLayout.LayoutParams(0, -2, 1f))
        val speedBadge = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(8), eshareDp(5), eshareDp(8), eshareDp(5))
            background = eshareRounded(Color.parseColor("#1F10D98A"), 30)
        }
        speedBadge.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_zap)
            setColorFilter(Color.parseColor("#6EE7B7"))
            layoutParams = LinearLayout.LayoutParams(eshareDp(11), eshareDp(11)).apply { marginEnd = eshareDp(3) }
        })
        speedBadge.addView(TextView(this).apply {
            text = "Kecepatan aktual"
            textSize = 10f
            setTextColor(Color.parseColor("#6EE7B7"))
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
        })
        deviceCard.addView(speedBadge)
        deviceCard.visibility = View.VISIBLE
        content.addView(deviceCard)

        val footnote = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(14) }
        }
        footnote.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_shield_check)
            setColorFilter(Color.parseColor("#10D98A"))
            layoutParams = LinearLayout.LayoutParams(eshareDp(13), eshareDp(13)).apply { marginEnd = eshareDp(6) }
        })
        footnote.addView(TextView(this).apply {
            text = "File berpindah langsung antar-HP, tanpa server"
            textSize = 11f
            setTextColor(Color.parseColor("#63776D"))
            gravity = Gravity.CENTER
        })
        content.addView(footnote)
        scroll.addView(content)
        root.addView(scroll)

        // Bottom navigation: Beranda / File Manager / Saya.
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(8), eshareDp(7), eshareDp(8), eshareDp(7))
            // Opaque glass-tinted surface prevents the page gradient from bleeding
            // through the navigation panel and creating a visibly layered/banded edge.
            background = eshareRounded(Color.parseColor("#0E1914"), 18, Color.parseColor("#1AFFFFFF"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(eshareDp(16), 0, eshareDp(16), eshareDp(12))
            }
        }
        fun navItem(iconRes: Int, title: String, selected: Boolean, click: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(eshareDp(16), eshareDp(6), eshareDp(16), eshareDp(6))
                background = if (selected) eshareRounded(Color.parseColor("#2610D98A"), 12) else null
                isClickable = true
                isFocusable = true
                setOnClickListener { click() }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            item.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(if (selected) Color.parseColor("#10D98A") else Color.parseColor("#93A89E"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(19), eshareDp(19))
            })
            item.addView(TextView(this).apply {
                text = title
                textSize = 10.5f
                gravity = Gravity.CENTER
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                setTextColor(if (selected) Color.parseColor("#10D98A") else Color.parseColor("#93A89E"))
            })
            nav.addView(item)
        }
        navItem(R.drawable.eshare_ic_home, "Beranda", true) { showDashboard() }
        navItem(R.drawable.eshare_ic_user, "Saya", false) { showProfileTab() }
        root.addView(nav)

        // Jaga bottom navigation tetap di atas tombol navigasi Android.
        applyBottomNavigationInsets(nav)

        replaceScreen(root)
    }

    private fun showHotspotBandDialog() {
        if (Build.VERSION.SDK_INT < 36) {
            AlertDialog.Builder(this)
                .setTitle("Pengaturan Band Wi-Fi")
                .setMessage("Pengaturan band hotspot eShare membutuhkan Android 16 atau lebih baru.")
                .setPositiveButton("Mengerti", null)
                .show()
            return
        }
        val prefs = getSharedPreferences("eshare_hotspot_settings", Context.MODE_PRIVATE)
        val current = prefs.getString("band", "5") ?: "5"
        val labels = arrayOf("5 GHz", "2.4 GHz")
        val values = arrayOf("5", "2.4")
        val selectedIndex = values.indexOf(current).takeIf { it >= 0 } ?: 0
        AlertDialog.Builder(this)
            .setTitle("Pengaturan Band Hotspot")
            .setSingleChoiceItems(labels, selectedIndex) { dialog, which ->
                prefs.edit().putString("band", values[which]).apply()
                dialog.dismiss()
                showProfileTab()
            }
            .setNegativeButton("Batal", null)
            .setMessage("Band ini digunakan setiap kali kamu membuat Sharing Area.")
            .show()
    }

    private fun showProfileTab() {
        val root = pageRoot(includeNavigationInset = false).apply { tag = "eshare-profile" }
        root.addView(eshareLabel("Saya", 22f, Color.WHITE, true))
        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, eshareDp(16), 0, eshareDp(18))
        }
        val identity = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(eshareDp(14), eshareDp(14), eshareDp(14), eshareDp(14))
            background = eshareRounded(Color.parseColor("#14251E"), 16, Color.parseColor("#315744"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(14) }
        }
        identity.addView(TextView(this).apply {
            text = localDeviceDisplayName().take(2).uppercase(Locale.getDefault())
            textSize = 19f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#04150D"))
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
            includeFontPadding = false
            letterSpacing = -0.035f
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#5EEAD4"), Color.parseColor("#059669"))).apply { shape = GradientDrawable.OVAL }
            layoutParams = LinearLayout.LayoutParams(eshareDp(46), eshareDp(46)).apply { marginEnd = eshareDp(12) }
        })
        identity.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(eshareLabel(localDeviceDisplayName(), 14f, Color.WHITE, true))
            addView(eshareLabel("Perangkat ini • eShare", 11f, Color.parseColor("#93A89E")))
        })
        content.addView(identity)
        fun menuRow(title: String, subtitle: String, iconRes: Int, compact: Boolean = false, action: () -> Unit) {
            val horizontalPadding = if (compact) 11 else 14
            val verticalPadding = if (compact) 9 else 14
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(horizontalPadding), eshareDp(verticalPadding), eshareDp(horizontalPadding), eshareDp(verticalPadding))
                background = eshareRounded(Color.parseColor("#101C17"), 14, Color.parseColor("#263B31"))
                isClickable = true; isFocusable = true; setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(if (compact) 7 else 9) }
            }
            row.addView(ImageView(this).apply {
                setImageResource(iconRes); setColorFilter(Color.parseColor("#6EE7B7"))
                scaleType = ImageView.ScaleType.CENTER_INSIDE; contentDescription = title
                layoutParams = LinearLayout.LayoutParams(eshareDp(if (compact) 30 else 38), eshareDp(if (compact) 20 else 24))
            })
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                addView(eshareLabel(title, if (compact) 12f else 13f, Color.WHITE, true))
                addView(eshareLabel(subtitle, if (compact) 10f else 10.5f, Color.parseColor("#93A89E")))
            })
            row.addView(ImageView(this).apply {
                setImageResource(R.drawable.eshare_ic_chevron_right); setColorFilter(Color.parseColor("#6EE7B7"))
                contentDescription = "Buka $title"
                layoutParams = LinearLayout.LayoutParams(eshareDp(if (compact) 18 else 22), eshareDp(if (compact) 18 else 22))
            })
            content.addView(row)
        }
        val selectedHotspotBand = getSharedPreferences("eshare_hotspot_settings", Context.MODE_PRIVATE).getString("band", "5") ?: "5"
        val selectedBandLabel = if (selectedHotspotBand == "2.4") "2.4 GHz" else "5 GHz"
        menuRow("Pilihan Band", selectedBandLabel, R.drawable.eshare_ic_wifi, compact = true) { showHotspotBandDialog() }
        menuRow("Panduan eShare", "Pelajari fitur dengan demo interaktif", R.drawable.eshare_ic_book_open) { showOnboarding() }
        menuRow("Invite", "Bagikan eShare ke perangkat lain", R.drawable.eshare_ic_send) { showInvitePage() }
        menuRow("Update", "Unduh versi terbaru eShare", R.drawable.eshare_ic_arrow_up_line) { openEshareWebsite("#updates") }
        menuRow("Tentang", "Informasi aplikasi dan kebijakan privasi", R.drawable.eshare_ic_smartphone) { showAboutPage() }
        menuRow("Panduan Izin", "Atur izin yang dibutuhkan eShare", R.drawable.eshare_ic_lock) { showPermissionGuide() }
        val diagnostics = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(14), eshareDp(14), eshareDp(14), eshareDp(14))
            background = eshareRounded(Color.parseColor("#0AFFFFFF"), 14, Color.parseColor("#17FFFFFF"))
        }
        diagnostics.addView(eshareLabel("Log Diagnostik", 13f, Color.WHITE, true))
        diagnostics.addView(eshareLabel("Catat proses koneksi dan transfer untuk membantu mencari kendala. Isi file, password Wi-Fi, dan QR tidak direkam.", 11f, Color.parseColor("#93A89E")))
        diagnostics.addView(eshareActionButton("KIRIM LOG DIAGNOSTIK", Color.parseColor("#10D98A"), Color.parseColor("#04150D")) { shareDiagnosticLog() })
        content.addView(diagnostics)
        scroll.addView(content); root.addView(scroll)
        addSimpleBottomNav(root, "me")
        replaceScreen(root)
    }

    private fun pageHeader(title: String, onBack: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(52)).apply {
                bottomMargin = eshareDp(14)
            }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.eshare_ic_arrow_left)
                setColorFilter(Color.WHITE)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                background = eshareRounded(Color.parseColor("#16211C"), 18, Color.parseColor("#2A3B33"))
                contentDescription = "Kembali"
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(eshareDp(40), eshareDp(40)).apply {
                    marginEnd = eshareDp(12)
                }
                setOnClickListener { onBack() }
            })
            addView(eshareLabel(title, 18f, Color.WHITE, true))
        }

    private fun showInvitePage() {
        val root = pageRoot().apply { tag = "eshare-invite-page" }
        root.addView(pageHeader("Invite") { showProfileTab() })
        root.addView(eshareLabel("Bagikan eShare dan ajak teman bergabung ke Sharing Area.", 12f, Color.parseColor("#93A89E")))
        root.addView(View(this), LinearLayout.LayoutParams(1, eshareDp(34)))
        root.addView(ImageView(this).apply { setImageResource(R.drawable.eshare_ic_send); setColorFilter(Color.parseColor("#10D98A")); contentDescription = "Bagikan undangan"; scaleType = ImageView.ScaleType.CENTER_INSIDE; layoutParams = LinearLayout.LayoutParams(eshareDp(64), eshareDp(64)).apply { gravity = Gravity.CENTER } })
        root.addView(eshareLabel(
            if (currentInvitePayload.isBlank()) "Bagikan eShare ke teman" else "Bagikan undangan eShare",
            16f, Color.WHITE, true
        ).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        root.addView(eshareLabel(
            if (currentInvitePayload.isBlank()) "Kirim tautan website atau file APK eShare. QR Code selalu siap dipindai." else "Pilih cara untuk mengirim tautan dan kode undangan Sharing Area.",
            11.5f, Color.parseColor("#93A89E")
        ).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        root.addView(View(this), LinearLayout.LayoutParams(1, eshareDp(18)))
        root.addView(eshareActionButton("Bluetooth", Color.parseColor("#17251E"), Color.WHITE) { startBluetoothInvite() })
        root.addView(eshareActionButton("WhatsApp", Color.parseColor("#123B2B"), Color.parseColor("#6EE7B7")) { shareInviteWhatsApp() })
        root.addView(eshareActionButton("Share Link", Color.parseColor("#17251E"), Color.WHITE) { shareInvite("Bagikan undangan eShare") })
        root.addView(eshareActionButton("QR Code", Color.parseColor("#17251E"), Color.WHITE) { showInviteQrPage() })
        replaceScreen(root)
    }

    private fun inviteText(): String = buildString {
        append("eShare — aplikasi transfer file langsung antarperangkat, tanpa internet.\n")
        append("Pelajari dan unduh eShare: https://20eii.github.io/eShare/")
        if (currentInvitePayload.isNotBlank()) {
            append("\n\nGabung ke Sharing Area saya melalui eShare:\n")
            append(currentInvitePayload)
        }
    }

    private fun shareInvite(title: String) {
        val message = inviteText()
        if (message.isBlank()) { setStatus("Buat Sharing Area terlebih dahulu untuk membuat undangan."); return }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "Undangan eShare"); putExtra(Intent.EXTRA_TEXT, message)
        }
        runCatching { startActivity(Intent.createChooser(send, title)) }
            .onFailure { setStatus("Menu berbagi tidak dapat dibuka: " + it.message) }
    }

    private fun shareInviteWhatsApp() {
        val message = inviteText()
        if (message.isBlank()) { setStatus("Buat Sharing Area terlebih dahulu untuk membuat undangan."); return }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, message); setPackage("com.whatsapp")
        }
        runCatching { startActivity(send) }.onFailure { shareInvite("WhatsApp tidak tersedia — bagikan undangan") }
    }

    private fun showInviteQrPage() {
        // QR pada menu Invite ditujukan untuk calon pengguna yang belum memasang eShare.
        // Isinya URL website, bukan payload koneksi Sharing Area.
        val websiteUrl = "https://20eii.github.io/eShare/"
        val root = pageRoot().apply { tag = "eshare-invite-qr" }
        root.addView(pageHeader("QR Code") { showInvitePage() })
        root.addView(eshareLabel(
            "Pindai kode ini dengan kamera HP untuk membuka website eShare di Chrome atau browser bawaan.\n\nPelajari eShare dan unduh aplikasinya di:",
            12f, Color.parseColor("#93A89E")
        ).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        root.addView(eshareLabel(websiteUrl, 12f, Color.parseColor("#6EE7B7"), true).apply {
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(eshareDp(12), eshareDp(10), eshareDp(12), 0)
        })
        val frame = FrameLayout(this).apply {
            background = eshareRounded(Color.WHITE, 18)
            setPadding(eshareDp(16), eshareDp(16), eshareDp(16), eshareDp(16))
            layoutParams = LinearLayout.LayoutParams(eshareDp(260), eshareDp(260)).apply {
                gravity = Gravity.CENTER
                topMargin = eshareDp(24)
            }
        }
        frame.addView(ImageView(this).apply {
            setImageBitmap(makeQrBitmap(websiteUrl))
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(-1, -1)
            contentDescription = "QR website eShare"
        })
        root.addView(frame)
        replaceScreen(root)
    }
    private fun showAboutPage() {
        val root = pageRoot().apply { tag = "eshare-about-page" }
        root.addView(pageHeader("Tentang") { showProfileTab() })
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setPadding(eshareDp(20), eshareDp(30), eshareDp(20), eshareDp(12))
        }
        // Izinkan logo mengambang tanpa terpotong oleh batas halaman induk.
        root.clipChildren = false
        root.clipToPadding = false

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_send)
            setColorFilter(Color.parseColor("#04150D"))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(eshareDp(21), eshareDp(21), eshareDp(21), eshareDp(21))
            contentDescription = "Ikon eShare"
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#12E393"), Color.parseColor("#0D9488"))
            ).apply { cornerRadius = eshareDp(24).toFloat() }
            elevation = eshareDp(8).toFloat()
            layoutParams = LinearLayout.LayoutParams(eshareDp(92), eshareDp(92))
        }
        // Samakan gerak logo Tentang dengan logo utama di Beranda.
        val logoFloat = ValueAnimator.ofFloat(0f, -eshareDp(6).toFloat()).apply {
            duration = 1700L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { animation -> logo.translationY = animation.animatedValue as Float }
        }
        logo.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                if (!logoFloat.isStarted) logoFloat.start()
            }
            override fun onViewDetachedFromWindow(view: View) {
                logoFloat.cancel()
                logo.translationY = 0f
            }
        })
        body.addView(logo)
        body.addView(eshareLabel("eShare", 22f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(8) }
        })
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: "—" }.getOrDefault("—")
        body.addView(eshareLabel("Versi $version", 11f, Color.parseColor("#93A89E")).apply {
            gravity = Gravity.CENTER
        })
        body.addView(eshareActionButton("Privacy Policy", Color.TRANSPARENT, Color.parseColor("#AFC4B8")) {
            openEshareWebsite("#privacy")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(44)).apply {
                topMargin = eshareDp(10)
                bottomMargin = eshareDp(10)
            }
        })

        val policyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(15), eshareDp(14), eshareDp(15), eshareDp(12))
            background = eshareRounded(Color.parseColor("#101C17"), 18, Color.parseColor("#263B31"))
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        policyCard.addView(eshareLabel("Kebijakan Privasi", 14f, Color.WHITE, true))
        policyCard.addView(eshareLabel(
            "Terakhir diperbarui: 25 Desember 2026",
            10f,
            Color.parseColor("#6EE7B7")
        ).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(4) }
        })

        val policyScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = eshareDp(10)
            }
        }
        val policyText = TextView(this).apply {
            text = """1. RINGKASAN
eShare adalah aplikasi Android untuk berbagi file antarperangkat melalui koneksi lokal. Transfer langsung dirancang agar file dikirim dari perangkat pengirim ke penerima melalui jaringan lokal, bukan diunggah ke server eShare.

2. DATA YANG DIPROSES
Untuk menjalankan fitur, aplikasi memproses informasi teknis seperti alamat IP lokal, port koneksi, identitas sesi/perangkat, nama file, ukuran file, dan progres transfer. Informasi koneksi yang diperlukan dapat dimasukkan ke kode QR Sharing Area agar perangkat lain dapat bergabung. Informasi ini digunakan untuk menjalankan sesi berbagi.

3. FILE DAN PENYIMPANAN
File yang kamu pilih dibaca untuk dikirim. File yang diterima disimpan secara lokal di folder Download/eShare. eShare tidak mengoperasikan penyimpanan cloud untuk file transfer pada alur lokal ini. Jangan bagikan file atau kode QR kepada orang yang tidak kamu percaya.

4. IZIN PERANGKAT
• Perangkat Wi-Fi terdekat / lokasi pada Android versi tertentu: membantu menemukan atau bergabung ke jaringan lokal dan menjalankan hotspot sesuai versi Android.
• Akses file: memilih, membaca, menyimpan, dan mengelola file melalui File Manager.
• Notifikasi: menampilkan status aktivitas dan transfer saat berjalan.
• Bluetooth: digunakan ketika pengguna memilih alur berbagi undangan melalui Bluetooth.
• Instal paket: hanya relevan jika pengguna memilih memasang file APK dari aplikasi.

5. LAYANAN PIHAK KETIGA
Fitur pemindaian kode dapat menggunakan Google Play services. Saat kamu memilih WhatsApp, Bluetooth, atau aplikasi berbagi Android lainnya, data yang kamu kirim akan diproses oleh aplikasi/layanan tujuan sesuai kebijakan privasinya masing-masing. Pembaruan aplikasi diarahkan ke GitHub Releases.

6. PENGUMPULAN DAN PEMBAGIAN DATA
eShare tidak meminta pembuatan akun. Pada alur transfer lokal, file tidak dikirim ke server eShare. Jika kamu secara sukarela membagikan log diagnostik, isi log yang ditampilkan pada layar berbagi akan dikirim melalui aplikasi pilihanmu. Periksa isinya sebelum mengirim.

7. KEAMANAN
Gunakan Sharing Area hanya dengan perangkat yang kamu kenal. Kode QR dapat memuat informasi koneksi lokal; siapa pun yang mendapatkannya mungkin dapat mencoba bergabung selama sesi masih aktif. Tutup sesi setelah selesai dan jangan membagikan kredensial jaringan secara terbuka.

8. ANAK-ANAK DAN PERUBAHAN KEBIJAKAN
eShare bukan layanan yang ditujukan khusus untuk anak-anak. Kebijakan ini dapat diperbarui saat fitur atau cara kerja aplikasi berubah. Versi terbaru akan dipublikasikan pada halaman resmi eShare.

9. KONTAK
Untuk pertanyaan atau laporan terkait privasi dan keamanan, gunakan halaman Issues pada repositori resmi GitHub eShare.

Kebijakan ini menjelaskan perilaku aplikasi sebagaimana dirancang saat ini. Perubahan fitur atau integrasi pihak ketiga dapat mengubah praktik pemrosesan data."""
            setTextColor(Color.parseColor("#B8C9C0"))
            textSize = 11f
            typeface = plusJakartaTypeface
            setLineSpacing(eshareDp(4).toFloat(), 1f)
            includeFontPadding = true
            setPadding(0, 0, eshareDp(3), eshareDp(8))
        }
        policyScroll.addView(policyText)
        policyCard.addView(policyScroll)
        body.addView(policyCard)
        root.addView(body)
        replaceScreen(root)
    }

    private fun showPermissionGuide() {
        val root = pageRoot().apply { tag = "eshare-permission-guide" }
        root.addView(pageHeader("Panduan Izin") { showProfileTab() })
        root.addView(eshareLabel("Tinjau izin berikut. eShare akan meminta akses Android yang tersedia, lalu membuka Pengaturan untuk akses khusus.", 12f, Color.parseColor("#93A89E")))
        val items = listOf(
            Triple("Perangkat Wi-Fi terdekat", "Diperlukan untuk membuat dan bergabung ke Sharing Area lokal.", R.drawable.eshare_ic_wifi),
            Triple("Bluetooth", "Untuk mengirim file instalasi eShare ke perangkat sekitar. Diminta pada Android 12 ke atas.", R.drawable.eshare_ic_smartphone),
            Triple("Akses Semua File", "Untuk menampilkan dan mengelola file serta folder di File Manager. Diaktifkan melalui Pengaturan.", R.drawable.eshare_ic_folder),
            Triple("Notifikasi", "Untuk menampilkan progres dan status transfer. Bisa ditolak; transfer tetap berjalan.", R.drawable.eshare_ic_send),
            Triple("Instal aplikasi", "Akses khusus ini baru diminta saat kamu memilih memasang file APK.", R.drawable.eshare_ic_shield_check)
        )
        items.forEach { (title, detail, iconRes) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(14), eshareDp(13), eshareDp(14), eshareDp(13))
                background = eshareRounded(Color.parseColor("#101C17"), 14, Color.parseColor("#263B31"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(9) }
            }
            row.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(Color.parseColor("#6EE7B7"))
                contentDescription = null
                layoutParams = LinearLayout.LayoutParams(eshareDp(25), eshareDp(25)).apply { marginEnd = eshareDp(13) }
            })
            val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            copy.addView(eshareLabel(title, 13f, Color.WHITE, true))
            copy.addView(eshareLabel(detail, 10.5f, Color.parseColor("#93A89E")))
            row.addView(copy)
            root.addView(row)
        }
        root.addView(eshareActionButton("IZINKAN & LANJUTKAN", Color.parseColor("#10D98A"), Color.parseColor("#04150D")) {
            startInitialPermissionRequests()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50)).apply {
            topMargin = eshareDp(18)
            bottomMargin = eshareDp(10)
        } })
        root.addView(eshareActionButton("Nanti", Color.parseColor("#17251E"), Color.WHITE) {
            getSharedPreferences("eshare_permission_setup", Context.MODE_PRIVATE).edit().putBoolean("initial_setup_requested", true).apply()
            showDashboard()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, eshareDp(46)).apply {
            topMargin = eshareDp(2)
            bottomMargin = eshareDp(8)
        } })
        replaceScreen(root)
    }

    private fun openEshareWebsite(section: String = "") {
        val url = "https://20eii.github.io/eShare/" + section
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            setStatus("Tidak bisa membuka website eShare: ${it.message}")
        }
    }

    private fun shareDiagnosticLog() {
        val report = EShareDiagnosticLog.buildReport(this)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "eShare diagnostic log")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        try {
            startActivity(Intent.createChooser(shareIntent, "Kirim log eShare"))
        } catch (e: Exception) {
            Log.e("eShare-Diagnostics", "Unable to open log share sheet", e)
            EShareDiagnosticLog.record("diagnostics", "Unable to open share sheet", e)
            setStatus("Tidak bisa membuka menu berbagi log: ${e.message}")
        }
    }

    private fun addSimpleBottomNav(root: LinearLayout, selected: String) {
        // File Manager selalu berada di bawah tab Beranda, meskipun dibuka dari
        // halaman lain atau halaman cache dipasang kembali.
        val effectiveSelected = if ((root.parent as? View)?.tag == "eshare-file-manager") {
            "home"
        } else selected
        val nav = LinearLayout(this).apply {
            tag = "eshare-bottom-nav"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(8), eshareDp(7), eshareDp(8), eshareDp(7))
            background = eshareRounded(Color.parseColor("#0E1914"), 18, Color.parseColor("#1AFFFFFF"))
            elevation = eshareDp(12).toFloat()
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(eshareDp(16), 0, eshareDp(16), eshareDp(12))
            }
        }
        fun item(iconRes: Int, title: String, key: String, click: () -> Unit) {
            val active = effectiveSelected == key
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(eshareDp(16), eshareDp(6), eshareDp(16), eshareDp(6))
                background = if (active) eshareRounded(Color.parseColor("#2610D98A"), 12) else null
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                setOnClickListener { click() }
            }
            tab.addView(ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(if (active) Color.parseColor("#10D98A") else Color.parseColor("#93A89E"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(19), eshareDp(19))
            })
            tab.addView(TextView(this).apply {
                text = title
                textSize = 10.5f
                gravity = Gravity.CENTER
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                setTextColor(if (active) Color.parseColor("#10D98A") else Color.parseColor("#93A89E"))
            })
            nav.addView(tab)
        }
        item(R.drawable.eshare_ic_home, "Beranda", "home") { showDashboard() }
        item(R.drawable.eshare_ic_user, "Saya", "me") { showProfileTab() }
        root.addView(nav)
        applyBottomNavigationInsets(nav)
    }

    /**
     * Edge-to-edge membuat konten bisa digambar di belakang system navigation bar.
     * Inset diterapkan sebagai bottom margin pada nav (bukan padding root) agar
     * konten halaman tidak ikut bergeser dan inset tidak terhitung dua kali.
     */
    private fun applyBottomNavigationInsets(nav: View) {
        ViewCompat.setOnApplyWindowInsetsListener(nav) { view, insets ->
            val bottomInset = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars()
            ).bottom
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams
            if (params != null) {
                val desiredMargin = eshareDp(12) + bottomInset
                if (params.bottomMargin != desiredMargin) {
                    params.bottomMargin = desiredMargin
                    view.layoutParams = params
                }
            }
            insets
        }
        nav.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                ViewCompat.requestApplyInsets(view)
                view.removeOnAttachStateChangeListener(this)
            }
            override fun onViewDetachedFromWindow(view: View) = Unit
        })
        if (ViewCompat.isAttachedToWindow(nav)) {
            ViewCompat.requestApplyInsets(nav)
        }
    }

    private fun showReceiveQrPage(message: String) {
        stopReceiveQrAnimation()
        receivePasswordVisible = false
        val root = pageRoot().apply {
            tag = "eshare-receive-qr"
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(eshareDp(20), eshareDp(22), eshareDp(20), eshareDp(18))
        }

        // Judul dan status persiapan terpisah dihilangkan; status hotspot tampil
        // pada baris status di bawah radar agar tidak ada teks ganda.

        val radar = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(eshareDp(300), eshareDp(300)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = eshareDp(8)
                bottomMargin = eshareDp(2)
            }
        }
        // Circular label from the reference radar: it remains around the scan area.
        val radarLabel = object : View(this) {
            private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#8FE8C2")
                textSize = this@MainActivity.eshareDp(8).toFloat()
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                textAlign = Paint.Align.LEFT
                alpha = 210
            }
            private val labelPath = Path()
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                val radius = minOf(width, height) * 0.475f
                labelPath.reset()
                labelPath.addCircle(cx, cy, radius, Path.Direction.CW)
                val circumference = (2f * Math.PI.toFloat() * radius)
                val phrase = "PENCARI PERANGKAT ESHARE"
                val separator = "  •  "
                val unitWidth = labelPaint.measureText(phrase + separator)
                val repeatCount = (circumference / unitWidth).toInt().coerceAtLeast(1)
                val label = List(repeatCount) { phrase }.joinToString(separator)
                val textWidth = labelPaint.measureText(label)
                labelPaint.textScaleX = if (textWidth > 0f) circumference / textWidth else 1f
                canvas.drawTextOnPath(label, labelPath, 0f, this@MainActivity.eshareDp(3).toFloat(), labelPaint)
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
            alpha = 0.88f
        }
        radar.addView(radarLabel)

        val sweep = object : View(this) {
            private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = SweepGradient(
                    150f * resources.displayMetrics.density,
                    150f * resources.displayMetrics.density,
                    intArrayOf(Color.argb(78, 16, 217, 138), Color.TRANSPARENT, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.22f, 1f)
                )
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val radius = minOf(width, height) / 2f
                canvas.drawCircle(width / 2f, height / 2f, radius, sweepPaint)
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
            alpha = 0.9f
        }
        receiveRadarSweep = sweep
        radar.addView(sweep)
        // Subtle horizontal/vertical axes match the reference radar.
        radar.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#14FFFFFF"))
            layoutParams = FrameLayout.LayoutParams(eshareDp(1), eshareDp(280), Gravity.CENTER)        })
        radar.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#14FFFFFF"))
            layoutParams = FrameLayout.LayoutParams(eshareDp(280), eshareDp(1), Gravity.CENTER)
        })

        listOf(280, 224, 168).forEach { diameter ->
            val ring = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(eshareDp(1), Color.parseColor("#526EE7B7"))
                }
                layoutParams = FrameLayout.LayoutParams(eshareDp(diameter), eshareDp(diameter), Gravity.CENTER)
                alpha = 0.38f
            }
            receiveRadarRings.add(ring)
            radar.addView(ring)
        }

        val qrFrame = FrameLayout(this).apply {
            background = eshareRounded(Color.WHITE, 18, Color.parseColor("#D1FAE5"))
            setPadding(eshareDp(10), eshareDp(10), eshareDp(10), eshareDp(10))
            elevation = eshareDp(12).toFloat()
            alpha = 0f
            scaleX = 0.86f
            scaleY = 0.86f
            visibility = View.INVISIBLE
            layoutParams = FrameLayout.LayoutParams(eshareDp(174), eshareDp(174), Gravity.CENTER)
        }
        qrImage = ImageView(this).apply {            setBackgroundColor(Color.WHITE)
            scaleType = ImageView.ScaleType.FIT_CENTER
            alpha = 0f
            scaleX = 0.82f
            scaleY = 0.82f
            visibility = View.INVISIBLE
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        receiveQrProgress = ProgressBar(this).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#10B981"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(eshareDp(38), eshareDp(38), Gravity.CENTER)
        }
        receiveQrHint = TextView(this).apply {
            text = "Membuat QR…"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#53665C"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = eshareDp(28)
            }
        }
        receiveQrFrame = qrFrame
        qrFrame.addView(qrImage)
        qrFrame.addView(receiveQrProgress)
        qrFrame.addView(receiveQrHint)
        radar.addView(qrFrame)

        val waitRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = eshareDp(8)
                bottomMargin = eshareDp(12)
            }
        }
        receiveWaitText = TextView(this).apply {
            text = "Menunggu perangkat bergabung"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6EE7B7"))
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
        }
        waitRow.addView(receiveWaitText)
        receiveWaitDots.clear()
        repeat(3) {
            val dot = TextView(this).apply {
                text = "•"
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#6EE7B7"))
                alpha = 0.45f
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = if (it == 0) eshareDp(3) else eshareDp(1)
                }
            }
            receiveWaitDots.add(dot)
            waitRow.addView(dot)
        }
        // Ruang fleksibel dibagi di atas dan bawah kelompok radar agar
        // pusat radar berada di tengah area layar yang benar-benar terlihat.
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(waitRow)
        root.addView(radar)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val cancelReceive = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(18), 0, eshareDp(18), 0)
            background = eshareRounded(
                Color.parseColor("#211719"),
                16,
                Color.parseColor("#704047")
            )
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50)).apply {
                topMargin = eshareDp(10)
            }
            isClickable = true
            isFocusable = true
            contentDescription = "Batalkan penerimaan"
            setOnClickListener {
                suppressDisconnectPopup = true
                startingReceive = false
                stopReceive(showStatus = false)
                showDashboard()
            }
        }
        cancelReceive.addView(ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(Color.parseColor("#FCA5A5"))
            layoutParams = LinearLayout.LayoutParams(eshareDp(18), eshareDp(18)).apply {
                marginEnd = eshareDp(9)
            }
        })
        cancelReceive.addView(TextView(this).apply {
            text = "BATALKAN"
            textSize = 12f
            letterSpacing = 0.08f
            setTextColor(Color.parseColor("#FCA5A5"))
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
            includeFontPadding = false
        })
        root.addView(cancelReceive)
        replaceScreen(root)
        startReceiveRadarAnimation()
    }

    private var currentReceivePassword: String = ""
    private var currentReceiveSsid: String = ""
    private var currentReceiveSecurityType: Int = -1

    private fun startReceiveRadarAnimation() {
        receiveRadarAnimators.forEach { it.cancel() }
        receiveRadarAnimators.clear()
        receiveRadarRings.forEachIndexed { index, ring ->
            val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2600L
                startDelay = index * 850L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val p = it.animatedValue as Float
                    val scale = 0.58f + p * 0.55f
                    ring.scaleX = scale
                    ring.scaleY = scale
                    ring.alpha = 0.5f * (1f - p)
                }
                start()
            }
            receiveRadarAnimators.add(animator)
        }
        receiveRadarSweep?.let { view ->
            view.rotation = 0f
            val animator = ValueAnimator.ofFloat(0f, 360f).apply {
                duration = 3200L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { view.rotation = it.animatedValue as Float }
                start()
            }
            receiveRadarAnimators.add(animator)
        }
        receiveWaitText?.alpha = 1f
        receiveWaitDots.forEachIndexed { index, dot ->
            val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520L
                startDelay = index * 145L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val progress = it.animatedValue as Float
                    dot.translationY = -eshareDp(4) * progress
                    dot.alpha = 0.4f + 0.6f * progress
                }
                start()
            }
            receiveRadarAnimators.add(animator)
        }
    }

    private fun showQrScannerPage(message: String = "Arahkan kamera ke QR Sharing Area penerima.") {
        scannerPageOpen = true
        val root = pageRoot().apply {
            tag = "eshare-qr-scanner"
            setPadding(eshareDp(22), eshareDp(28), eshareDp(22), eshareDp(22))
        }
        root.addView(eshareLabel("HUBUNGKAN PERANGKAT", 10f, Color.parseColor("#6EE7B7"), true).apply {
            letterSpacing = 0.16f
        })
        root.addView(eshareLabel("Pindai kode QR", 25f, Color.WHITE, true))
        root.addView(eshareLabel(
            "Arahkan kamera ke QR pada perangkat penerima untuk masuk ke Sharing Area.",
            14f, Color.parseColor("#8FA69B")
        ))
        val scanCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(20), eshareDp(26), eshareDp(20), eshareDp(26))
            background = eshareRounded(Color.parseColor("#16211D"), 22, Color.parseColor("#2A3B32"))
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = eshareDp(20); bottomMargin = eshareDp(18)
            }
        }
        scanCard.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_qr_scan)
            setColorFilter(Color.parseColor("#6EE7B7"))
            layoutParams = LinearLayout.LayoutParams(eshareDp(72), eshareDp(72)).apply {
                bottomMargin = eshareDp(8)
            }
            contentDescription = "Kode QR"
        })
        scanCard.addView(eshareLabel("QR Sharing Area", 17f, Color.WHITE, true).apply { gravity = Gravity.CENTER })
        scanCard.addView(eshareLabel("Koneksi langsung • Tanpa internet", 12f, Color.parseColor("#8FA69B")).apply {
            gravity = Gravity.CENTER
        })
        root.addView(scanCard)
        statusText = eshareLabel(message, 13f, Color.parseColor("#B7C9C0"))
        root.addView(statusText)
        root.addView(eshareActionButton("Buka Pemindai QR", Color.parseColor("#10D98A"), Color.parseColor("#04150D")) {
            scanQr()
        })
        root.addView(eshareActionButton("Kembali", Color.parseColor("#1A2420"), Color.WHITE) {
            scannerPageOpen = false
            autoSendAfterInitialJoin = false
            showDashboard()
        })
        replaceScreen(root)
    }

    private fun stopCameraScanner() {
        scannerPageOpen = false
    }

    // ---------- Orbit Transfer Center helpers ----------

    private var orbitProgressAnimator: ValueAnimator? = null

    private fun startSharingOrbitAnimationIfNeeded() {
        val backdrop = orbitHeroBackdropView ?: return
        if (!orbitAnimationRequested || isFinishing || isDestroyed || !orbitActivityStarted || !backdrop.isAttachedToWindow) return
        if (orbitBeamAnimator?.isRunning == true) return
        orbitBeamAnimator?.cancel()
        orbitBeamAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animation -> backdrop.beamProgress = animation.animatedValue as Float }
            start()
        }
    }

    private fun stopSharingOrbitAnimation(clearRequest: Boolean = true) {
        if (clearRequest) orbitAnimationRequested = false
        orbitProgressAnimator?.cancel()
        orbitProgressAnimator = null
        orbitBeamAnimator?.cancel()
        orbitBeamAnimator = null
    }


    private fun ensureFloatingTransferPill() {
        if (!::screenHost.isInitialized || floatingTransferPill != null) return
        floatingTransferPill = TextView(this).apply {
            tag = "eshare-floating-transfer-pill"
            textSize = 11f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(eshareDp(16), eshareDp(11), eshareDp(16), eshareDp(11))
            background = eshareRounded(Color.parseColor("#E8172922"), 28, Color.parseColor("#287A5B"))
            elevation = eshareDp(12).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { showSharingAreaPage() }
            visibility = View.GONE
        }
        screenHost.getChildAt(0)?.let { attachFloatingTransferPill(it, floatingTransferPill!!) }
        refreshFloatingTransferPill()
    }

    private fun attachFloatingTransferPill(root: View, pill: TextView) {
        val card = root.findViewWithTag<View>("eshare-return-to-sharing") ?: run {
            (pill.parent as? ViewGroup)?.removeView(pill)
            pill.visibility = View.GONE
            return
        }
        val parent = card.parent as? ViewGroup ?: return
        (pill.parent as? ViewGroup)?.removeView(pill)
        val index = parent.indexOfChild(card).coerceAtLeast(0)
        parent.addView(pill, index, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(9) })
    }

    private fun startTransferUiTicker() {
        if (transferUiTickerRunning) return
        transferUiTickerRunning = true
        transferUiHandler.postDelayed(transferUiTicker, 1000L)
    }

    private fun updateSharingEtaLabel() {
        val item = synchronized(receivedFiles) { receivedFiles.firstOrNull { it.status == "Mengirim" || it.status == "Menerima" } }
        val etaView = sharingEtaText ?: return
        if (item == null) {
            (etaView.parent as? View)?.visibility = View.GONE
            etaView.visibility = View.GONE
            return
        }
        (etaView.parent as? View)?.visibility = View.VISIBLE
        val transferred = item.receivedBytes.coerceIn(0L, item.size.coerceAtLeast(0L))
        val remaining = (item.size - transferred).coerceAtLeast(0L)
        val seconds = if (item.speed > 0.0) (remaining / item.speed).toLong().coerceAtLeast(0L) else -1L
        etaView.text = formatTransferEta(seconds)
        etaView.visibility = View.VISIBLE
    }

    private fun formatTransferEta(seconds: Long): String = when {
        seconds < 0L -> "menghitung..."
        seconds >= 3600L -> "~" + (seconds / 3600) + "j " + ((seconds % 3600) / 60) + "m tersisa"
        seconds >= 60L -> "~" + (seconds / 60) + " menit tersisa"
        else -> "~" + seconds + " detik tersisa"
    }

    private fun refreshFloatingTransferPill() {
        val active = synchronized(receivedFiles) {
            receivedFiles.filter { it.status == "Mengirim" || it.status == "Menerima" }
        }
        val item = active.firstOrNull()
        val label = item?.let {
            val transferred = it.receivedBytes.coerceIn(0L, it.size.coerceAtLeast(0L))
            val remaining = (it.size - transferred).coerceAtLeast(0L)
            val seconds = if (it.speed > 0.0) (remaining / it.speed).toLong() else -1L
            val eta = " • " + formatTransferEta(seconds)
            "${if (it.outgoing) "Mengirim" else "Menerima"} ${it.progress.coerceIn(0, 100)}% • ${eshareFormatSpeed(it.speed)}$eta"
        }
        floatingTransferLabel = label
        runOnUiThread {
            val pill = floatingTransferPill ?: return@runOnUiThread
            val pageTag = if (screenHost.childCount > 0) screenHost.getChildAt(0).tag as? String else null
            pill.text = label.orEmpty()
            pill.visibility = if (label != null && pageTag != "eshare-sharing-area" && pill.parent != null) View.VISIBLE else View.GONE
            if (label != null) startTransferUiTicker()
        }
    }

    private fun updateSessionTransferStats() {
        val totals = synchronized(receivedFiles) {
            val sessionItems = receivedFiles.filter {
                sharingSessionStartedAt > 0L && it.timestamp >= sharingSessionStartedAt
            }
            val sent = sessionItems.asSequence().filter { it.outgoing }.sumOf {
                if (it.status == "Selesai") it.size
                else it.receivedBytes.coerceIn(0L, it.size.coerceAtLeast(0L))
            }
            val received = sessionItems.asSequence().filter { !it.outgoing }.sumOf {
                if (it.status == "Selesai") it.size
                else it.receivedBytes.coerceIn(0L, it.size.coerceAtLeast(0L))
            }
            sent to received
        }
        sharingSentText?.text = eshareFormatBytes(totals.first)
        sharingReceivedText?.text = eshareFormatBytes(totals.second)
    }

    private fun updateTransferTile(item: EShareReceivedFile) {
        runOnUiThread {
            if (!::screenHost.isInitialized) return@runOnUiThread
            screenHost.findViewWithTag<ProgressBar>("transfer-progress-${item.id}")?.progress =
                item.progress.coerceIn(0, 100)
            screenHost.findViewWithTag<TextView>("transfer-status-${item.id}")?.text =
                eshareTransferStatusText(item)
            updateSessionTransferStats()
            if (item.speed > 0.0) {
                currentTransferSpeed = item.speed
                sharingSpeedText?.text = eshareFormatSpeed(item.speed)
                orbitSpeedText?.text = eshareFormatSpeed(item.speed)
            }
            refreshFloatingTransferPill()
            updateSharingEtaLabel()
        }
    }

            // Spacing dipadatkan agar progress + status transfer tetap muat di kartu 188dp.
private fun transferTile(item: EShareReceivedFile, wide: Boolean, compact: Boolean = false): LinearLayout {
        val accent = Color.parseColor(if (item.outgoing) "#1ED39A" else "#38BDF8")
        val accentSoft = Color.parseColor(if (item.outgoing) "#5FE3B8" else "#7DD3FC")
        val muted = Color.parseColor("#91A69B")
        val active = item.status == "Mengirim" || item.status == "Menerima"
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(if (compact) 6 else 12), eshareDp(if (compact) 7 else 10), eshareDp(if (compact) 6 else 12), eshareDp(if (compact) 7 else 10))
            background = eshareRounded(
                Color.parseColor("#101916"), 16,
                Color.parseColor(if (item.outgoing) "#27473A" else "#23404F")
            )
            minimumHeight = eshareDp(if (compact) 126 else 188)
            isClickable = true
            isFocusable = true
            contentDescription = "Detail file ${item.name}"
            setOnClickListener { showSharingFileDetails(item) }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = eshareRounded(
                Color.parseColor(if (item.outgoing) "#143327" else "#122E3D"), 11,
                Color.parseColor(if (item.outgoing) "#2B7554" else "#2C5A73")
            )
            layoutParams = LinearLayout.LayoutParams(eshareDp(if (compact) 28 else 52), eshareDp(if (compact) 28 else 52))
        }
        val previewExtension = item.name.substringAfterLast('.', "").lowercase(Locale.US)
        val normalizedMime = item.mime.substringBefore(';').trim().lowercase(Locale.US)
        val isImage = normalizedMime.startsWith("image/") ||
            previewExtension in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "tif", "tiff", "avif")
        val isVideo = normalizedMime.startsWith("video/") ||
            previewExtension in setOf("mp4", "mkv", "mov", "3gp", "webm", "avi", "m4v", "mpeg", "mpg")
        val isVisualMedia = isImage || isVideo
        val fileIconRes = when {
            isImage -> R.drawable.eshare_ic_image
            isVideo -> R.drawable.eshare_ic_video
            normalizedMime.startsWith("audio/") ||
                previewExtension in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "aiff") ->
                R.drawable.eshare_ic_audio
            normalizedMime == "application/vnd.android.package-archive" || previewExtension in setOf("apk", "aab", "xapk") ->
                R.drawable.eshare_ic_smartphone
            normalizedMime == "application/pdf" || previewExtension == "pdf" ->
                R.drawable.eshare_ic_file_paper
            normalizedMime.contains("zip") || normalizedMime.contains("rar") ||
                normalizedMime.contains("7z") || normalizedMime.contains("tar") ||
                previewExtension in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "cab", "arj") ->
                R.drawable.eshare_ic_archive
            normalizedMime.startsWith("text/") ||
                normalizedMime.contains("word") || normalizedMime.contains("excel") ||
                normalizedMime.contains("powerpoint") ||
                previewExtension in setOf("txt", "md", "rtf", "doc", "docx", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "csv") ->
                R.drawable.eshare_ic_file_paper
            else -> R.drawable.eshare_ic_file
        }
        val previewSize = if (compact) 20 else 30
        val filePreview = ImageView(this).apply {
            setImageResource(fileIconRes)
            setColorFilter(accentSoft)
            scaleType = if (isVisualMedia) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                if (isVisualMedia) -1 else eshareDp(previewSize),
                if (isVisualMedia) -1 else eshareDp(previewSize)
            )
            contentDescription = "Ikon ${eshareFileKindLabel(item.name)}: ${item.name}"
        }
        iconBox.addView(filePreview)
        if (isVisualMedia && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            item.uri?.let { previewUri ->
                Thread {
                    val bitmap = try {
                        contentResolver.loadThumbnail(previewUri, android.util.Size(144, 144), null)
                    } catch (_: Exception) { null }
                    if (bitmap != null) runOnUiThread {
                        filePreview.setColorFilter(null)
                        filePreview.setImageBitmap(bitmap)
                    }
                }.start()
            }
        } else if (!compact) {
            iconBox.addView(eshareUiLabel(eshareFileKindLabel(item.name), 6.5f, accentSoft, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            })
        }
        topRow.addView(iconBox)
        topRow.addView(View(this), LinearLayout.LayoutParams(0, eshareDp(1), 1f))
        val chipText = when (item.status) {
            "Mengirim" -> "MENGIRIM"
            "Menerima" -> "MENERIMA"
            "Gagal" -> "GAGAL"
            "Dibatalkan" -> "DIBATALKAN"
            "Perlu dicek" -> "CEK PENERIMA"
            "Terputus" -> "TERPUTUS"
            else -> if (item.outgoing) "TERKIRIM" else "DITERIMA"
        }
        topRow.addView(eshareUiLabel(
            chipText, if (compact) 5.8f else 8f,
            when (item.status) {
                "Gagal" -> Color.parseColor("#FCA5A5")
                "Dibatalkan" -> Color.parseColor("#F0B35A")
                "Perlu dicek" -> Color.parseColor("#F0B35A")
                "Terputus" -> Color.parseColor("#F0B35A")
                else -> accentSoft
            }, true
        ).apply {
            setPadding(eshareDp(if (compact) 3 else 7), eshareDp(if (compact) 3 else 4), eshareDp(if (compact) 3 else 7), eshareDp(if (compact) 3 else 4))
            background = eshareRounded(
                Color.parseColor(if (item.outgoing) "#1A1ED39A" else "#1A38BDF8"), 20
            )
        })
        tile.addView(topRow)
        val fileName = item.name
        val fileExtension = fileName.substringAfterLast('.', "").takeIf { it.isNotBlank() }?.let { ".$it" }.orEmpty()
        val compactName = if (fileName.length > 58 && fileExtension.isNotEmpty()) fileName.take(48) + "…" + fileExtension else fileName
        tile.addView(eshareUiLabel(compactName, if (compact) 8.5f else 12.5f, Color.WHITE, true).apply {
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE; includeFontPadding = false; gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(if (compact) 27 else 36)).apply { topMargin = eshareDp(if (compact) 4 else 7) }
        })
        tile.addView(eshareUiLabel(eshareFormatBytes(item.size), if (compact) 7.5f else 10f, muted).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(if (compact) 1 else 3) }
        })
        val transferTime = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(item.timestamp))
        val senderLabel = if (item.outgoing) "Anda" else displaySharingDeviceName(item.senderName)
        tile.addView(eshareUiLabel("$senderLabel • $transferTime", if (compact) 7f else 9.5f, accentSoft, true).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(if (compact) 2 else 5) }
        })
        if (active) {
            tile.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                tag = "transfer-progress-${item.id}"
                max = 100
                progress = item.progress.coerceIn(0, 100)
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                progressBackgroundTintList =
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#26352E"))
                layoutParams = LinearLayout.LayoutParams(-1, eshareDp(3)).apply { topMargin = eshareDp(7) }
            })
            tile.addView(eshareUiLabel(eshareTransferStatusText(item), 10f, accentSoft, true).apply {
                tag = "transfer-status-${item.id}"
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(4) }
            })
        }
        return tile
    }

    // ---------- File Manager helpers ----------

    private fun invalidateManagerIndexes() {
        EShareFileCatalog.invalidate()
        EShareFolderStats.invalidate()
        EShareDirectoryCache.invalidate()
        managerMediaUriCache.clear()
        managerMediaUriMisses.clear()
        managerVideoDurationCache.clear()
        synchronized(storageCategoryStatsLock) { storageCategoryStatsCache = null }
    }

    private fun requestFolderStats(file: File) {
        EShareFolderStats.request(file) { stats ->
            runOnUiThread {
                if (::screenHost.isInitialized) {
                    screenHost.findViewWithTag<TextView>("folder-stats-${file.absolutePath}")?.text =
                        EShareFolderStats.text(stats)
                    if (selectedPaths.contains(file.absolutePath)) {
                        refreshManagerSelectionSummary()
                    }
                }
            }
        }
    }

    private fun isManagerRoot(): Boolean {
        return managerDirectory.absolutePath ==
            Environment.getExternalStorageDirectory().absolutePath
    }

    private fun createSharingAreaPreparationRadar(): View {
        val inviteReady = currentInvitePayload.isNotBlank()
        // Host entry in sharingMembers is not a joined guest; only live peer sessions count.
        val membersJoined = hostSessions.any { it.isConnected() }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(eshareDp(12), eshareDp(10), eshareDp(14), eshareDp(10))
            background = eshareRounded(Color.parseColor("#0D1512"), 18, Color.parseColor("#294438"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
        }
        val radar = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(eshareDp(148), eshareDp(148)).apply {
                marginEnd = eshareDp(12)
            }
        }
        val sweep = object : View(this) {
            private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = SweepGradient(
                    74f * resources.displayMetrics.density,
                    74f * resources.displayMetrics.density,
                    intArrayOf(Color.argb(86, 16, 217, 138), Color.TRANSPARENT, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.22f, 1f)
                )
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                canvas.drawCircle(width / 2f, height / 2f, minOf(width, height) / 2f, sweepPaint)
            }
        }.apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
            alpha = 0.9f
        }
        receiveRadarSweep = sweep
        radar.addView(sweep)
        listOf(138, 104, 70).forEach { diameter ->
            val ring = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(eshareDp(1), Color.parseColor("#526EE7B7"))
                }
                layoutParams = FrameLayout.LayoutParams(eshareDp(diameter), eshareDp(diameter), Gravity.CENTER)
                alpha = 0.38f
            }
            receiveRadarRings.add(ring)
            radar.addView(ring)
        }
        if (inviteReady && (!membersJoined || inviteCardExpanded)) {
            // QR sits above the radar sweep/rings, while the radar keeps rotating
            // behind it just like the previous Receive screen.
            val qrFrame = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = eshareDp(9).toFloat()
                }
                elevation = eshareDp(5).toFloat()
                alpha = 0f
                scaleX = 0.78f
                scaleY = 0.78f
                layoutParams = FrameLayout.LayoutParams(eshareDp(88), eshareDp(88), Gravity.CENTER)
            }
            qrFrame.addView(ImageView(this).apply {
                setImageBitmap(makeQrBitmap(currentInvitePayload))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(eshareDp(4), eshareDp(4), eshareDp(4), eshareDp(4))
                contentDescription = "QR Undang Sharing Area"
                layoutParams = FrameLayout.LayoutParams(-1, -1)
            })
            radar.addView(qrFrame)
            qrFrame.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(620L).setInterpolator(DecelerateInterpolator()).start()
        } else {
            radar.addView(TextView(this).apply {
                text = "e"
                gravity = Gravity.CENTER
                textSize = 22f
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#6EE7B7"))
                layoutParams = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
            })
        }
        panel.addView(radar)

        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        copy.addView(eshareUiLabel(
            when {
                inviteReady && membersJoined -> "AREA AKTIF"
                inviteReady -> "QR UNDANGAN SIAP"
                else -> "MEMBUAT QR UNDANGAN"
            },
            10f, Color.parseColor("#6EE7B7"), true
        ))
        receiveWaitText = eshareUiLabel(
            when {
                inviteReady && membersJoined -> "Anggota sudah bergabung. QR tersedia lewat tombol Undang."
                inviteReady -> "Scan QR untuk bergabung ke area ini."
                else -> "Menyiapkan jaringan lokal..."
            },
            11f, Color.WHITE, true
        ).apply {
            maxLines = 3
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(5) }
        }
        copy.addView(receiveWaitText)

        if (inviteReady && (!membersJoined || inviteCardExpanded)) {
            fun networkPill(title: String, value: String, iconRes: Int): LinearLayout {
                val pill = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(eshareDp(8), eshareDp(5), eshareDp(7), eshareDp(5))
                    background = eshareRounded(Color.parseColor("#14231D"), 10, Color.parseColor("#426EE7B7"))
                    layoutParams = LinearLayout.LayoutParams(-1, eshareDp(34)).apply {
                        topMargin = eshareDp(6)
                    }
                }
                pill.addView(ImageView(this).apply {
                    setImageResource(iconRes)
                    imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#6EE7B7"))
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    layoutParams = LinearLayout.LayoutParams(eshareDp(17), eshareDp(17)).apply {
                        marginEnd = eshareDp(6)
                    }
                    contentDescription = title
                })
                pill.addView(eshareUiLabel(title, 9f, Color.parseColor("#AFC4B8"), true))
                val valueView = TextView(this).apply {
                    text = value
                    textSize = 10f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.create(jetBrainsMonoTypeface, Typeface.BOLD)
                    tag = "eshare_mono"
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                        marginStart = eshareDp(5)
                    }
                }
                pill.addView(valueView)
                if (title == "Wi-Fi") receiveSsidText = valueView
                if (title == "Password") {
                    receivePasswordText = valueView
                    valueView.text = if (receivePasswordVisible) currentReceivePassword else "••••••••"
                    pill.addView(ImageView(this).apply {
                        setImageResource(if (receivePasswordVisible) R.drawable.eshare_ic_eye_off else R.drawable.eshare_ic_eye)
                        setColorFilter(Color.parseColor("#6EE7B7"))
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20)).apply {
                            marginStart = eshareDp(4)
                        }
                        contentDescription = "Tampilkan atau sembunyikan password"
                        setOnClickListener {
                            receivePasswordVisible = !receivePasswordVisible
                            receivePasswordText?.text = if (receivePasswordVisible) currentReceivePassword else "••••••••"
                            setImageResource(if (receivePasswordVisible) R.drawable.eshare_ic_eye_off else R.drawable.eshare_ic_eye)
                            contentDescription = if (receivePasswordVisible) "Sembunyikan password" else "Tampilkan password"
                        }
                    })
                }
                return pill
            }
            copy.addView(networkPill("Wi-Fi", currentReceiveSsid, R.drawable.eshare_ic_wifi))
            copy.addView(networkPill("Password", "••••••••", R.drawable.eshare_ic_lock))
        }

        val dots = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            visibility = if (inviteReady) View.GONE else View.VISIBLE
            layoutParams = LinearLayout.LayoutParams(-2, eshareDp(22)).apply { topMargin = eshareDp(4) }
        }
        receiveWaitDots.clear()
        repeat(3) {
            val dot = TextView(this).apply {
                text = "•"
                textSize = 14f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(Color.parseColor("#6EE7B7"))
                alpha = 0.45f
                layoutParams = LinearLayout.LayoutParams(eshareDp(13), eshareDp(20))
            }
            receiveWaitDots.add(dot)
            dots.addView(dot)
        }
        copy.addView(dots)
        panel.addView(copy)
        startReceiveRadarAnimation()
        return panel
    }

    private fun animateSharingInviteCard(card: View, show: Boolean) {
        card.animate().cancel()
        if (show) {
            card.visibility = View.VISIBLE
            card.alpha = 0f
            card.scaleY = 0.94f
            card.translationY = -eshareDp(10).toFloat()
            card.animate()
                .alpha(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(300L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { card.visibility = View.VISIBLE }
                .start()
        } else {
            card.animate()
                .alpha(0f)
                .scaleY(0.96f)
                .translationY(-eshareDp(8).toFloat())
                .setDuration(220L)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction {
                    card.visibility = View.GONE
                    card.alpha = 1f
                    card.scaleY = 1f
                    card.translationY = 0f
                }
                .start()
        }
    }

    private fun showSharingAreaPage() {
        // This method is also reached from the socket reader after a file is
        // persisted. All animator and view operations must run on the main looper.
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            stopReceiveQrAnimation()
            stopSharingOrbitAnimation()
            val connected = sharingSession?.isConnected() == true
            val hostReady = isSharingAreaHost()
            val preparingArea = startingReceive ||
                (hotspotReservation != null && currentInvitePayload.isBlank()) ||
                (receiving && currentInvitePayload.isBlank())
            val areaActive = connected || hostReady
            // Host remains in sharingMembers even before any guest joins.
            // Use actual connected guest sessions for the QR/Undang handoff.
            val sharingMembersJoined = hostReady && hostSessions.any { it.isConnected() }
            val root = LinearLayout(this).apply {
                tag = "eshare-sharing-area"
                orientation = LinearLayout.VERTICAL
                clipChildren = false
                clipToPadding = false
                setPadding(eshareDp(14), eshareDp(14), eshareDp(14), eshareDp(12))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.parseColor("#0A100D"), Color.parseColor("#070B0A"), Color.parseColor("#070B0A"))
                )
                layoutParams = FrameLayout.LayoutParams(-1, -1)
            }
            // Edge-to-edge: lindungi header dari status bar dan sisakan ruang
            // di bawah konten untuk navigation/gesture bar Android.
            ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
                val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
                val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                view.setPadding(
                    eshareDp(14),
                    eshareDp(14) + topInset,
                    eshareDp(14),
                    eshareDp(12) + bottomInset
                )
                insets
            }
            val muted = Color.parseColor("#91A69B")
            val accent = Color.parseColor("#1ED39A")
            val sky = Color.parseColor("#38BDF8")
            pruneSharingHistory()
            val snapshot = synchronized(receivedFiles) { receivedFiles.toList() }
            val sessionSnapshot = if (areaActive && sharingSessionStartedAt > 0L) snapshot.filter { it.timestamp >= sharingSessionStartedAt } else emptyList()
            val historySnapshot = if (areaActive && sharingSessionStartedAt > 0L) snapshot.filter { it.timestamp < sharingSessionStartedAt } else snapshot
            val activeItems = sessionSnapshot.filter { it.status == "Mengirim" || it.status == "Menerima" }

            // Satu header dan satu strip anggota; identitas sama di kedua perangkat.
            val memberSnapshot = sharingMembers.toList()
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(eshareDp(2), eshareDp(3), eshareDp(2), eshareDp(12))
            }
            var inviteQrCard: View? = null
            var inviteToggleButton: View? = null
            val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val titleAndBand = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleAndBand.addView(eshareUiLabel("Sharing Area", 17f, Color.WHITE, true))
            val bandLabel = if (hostReady) hostRuntime.activeBandLabel else runCatching {
                @Suppress("DEPRECATION")
                val frequency = (getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo.frequency
                when (frequency) {
                    in 2400..2500 -> "2.4 GHz"
                    in 4900..5900 -> "5 GHz"
                    in 5925..7125 -> "6 GHz"
                    else -> "—"
                }
            }.getOrDefault("—")
            if (areaActive && bandLabel != "—") {
                val bandPill = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(eshareDp(8), eshareDp(4), eshareDp(9), eshareDp(4))
                    background = eshareRounded(Color.parseColor("#123126"), 20, Color.parseColor("#285642"))
                    layoutParams = LinearLayout.LayoutParams(-2, eshareDp(26)).apply {
                        marginStart = eshareDp(8)
                    }
                    contentDescription = "Frekuensi hotspot $bandLabel"
                }
                bandPill.addView(ImageView(this).apply {
                    val signalAnimation = android.graphics.drawable.AnimationDrawable().apply {
                        isOneShot = false
                        addFrame(ContextCompat.getDrawable(this@MainActivity, R.drawable.eshare_ic_wifi_signal_low)!!, 180)
                        addFrame(ContextCompat.getDrawable(this@MainActivity, R.drawable.eshare_ic_wifi_signal_mid)!!, 180)
                        addFrame(ContextCompat.getDrawable(this@MainActivity, R.drawable.eshare_ic_wifi)!!, 180)
                        addFrame(ContextCompat.getDrawable(this@MainActivity, R.drawable.eshare_ic_wifi_signal_mid)!!, 180)
                    }
                    imageTintList = ColorStateList.valueOf(Color.parseColor("#8DE8C5"))
                    setImageDrawable(signalAnimation)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(eshareDp(13), eshareDp(13)).apply {
                        marginEnd = eshareDp(5)
                    }
                    signalAnimation.start()
                })
                bandPill.addView(eshareUiLabel(bandLabel, 9f, Color.parseColor("#8DE8C5"), true))
                titleAndBand.addView(bandPill)
            }
            heading.addView(titleAndBand)
            heading.addView(eshareUiLabel(
                when {
                    connected -> "Terhubung • Lokal"
                    preparingArea -> "Menyiapkan QR undangan..."
                    hostReady -> "Menunggu anggota bergabung"
                    else -> "Koneksi terputus"
                }, 10f, if (areaActive || preparingArea) accent else Color.parseColor("#F0B35A"), true
            ).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(3) } })
            heading.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            titleRow.addView(heading)
            if (hostReady && sharingMembersJoined && currentInvitePayload.isNotBlank()) {
                inviteToggleButton = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(eshareDp(10), 0, eshareDp(10), 0)
                    background = eshareRounded(Color.parseColor("#123126"), 13, Color.parseColor("#285642"))
                    layoutParams = LinearLayout.LayoutParams(-2, eshareDp(36)).apply { marginEnd = eshareDp(6) }
                    contentDescription = if (inviteCardExpanded) "Tutup QR" else "Undang"
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(R.drawable.eshare_ic_qr_scan)
                        setColorFilter(Color.parseColor("#8DE8C5"))
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        layoutParams = LinearLayout.LayoutParams(eshareDp(15), eshareDp(15)).apply {
                            marginEnd = eshareDp(6)
                        }
                    })
                    addView(eshareUiLabel(if (inviteCardExpanded) "Tutup QR" else "Undang", 10f, Color.parseColor("#C9F8E4"), true))
                    setOnClickListener {
                        inviteCardExpanded = !inviteCardExpanded
                        showSharingAreaPage()
                    }
                }
                titleRow.addView(inviteToggleButton)
            }
            if (areaActive) {
                val exitLabel = if (receiving) "Putuskan" else "Keluar"
                val exitTitle = if (receiving) "Putuskan Sharing Area?" else "Keluar dari Sharing Area?"
                titleRow.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(eshareDp(10), 0, eshareDp(10), 0)
                    background = eshareRounded(Color.parseColor("#2A1719"), 13, Color.parseColor("#593033"))
                    layoutParams = LinearLayout.LayoutParams(-2, eshareDp(36))
                    contentDescription = exitLabel
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(R.drawable.eshare_ic_exit_door)
                        setColorFilter(Color.parseColor("#FF9D9D"))
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        layoutParams = LinearLayout.LayoutParams(eshareDp(15), eshareDp(15)).apply {
                            marginEnd = eshareDp(6)
                        }
                    })
                    addView(eshareUiLabel(exitLabel, 10f, Color.parseColor("#FFD0D0"), true))
                    setOnClickListener {
                        AlertDialog.Builder(this@MainActivity).setTitle(exitTitle)
                            .setMessage("Sesi akan diakhiri untuk perangkat ini. File yang sudah diterima tetap tersimpan.")
                            .setNegativeButton("Batal", null)
                            .setPositiveButton(exitLabel) { _, _ ->
                                suppressDisconnectPopup = true
                                val transferWorkerActive = activeSendSession != null
                                if (transferWorkerActive) requestActiveSendCancellation()
                                else sendCancelled = true
                                try {
                                    if (receiving) stopReceive(showStatus = false)
                                    else { sharingSession?.disconnect(); sharingSession = null; releaseSenderResources() }
                                } finally {
                                    if (!transferWorkerActive) {
                                        sending = false
                                        sendCancelled = false
                                    }
                                    showDashboard()
                                }
                            }.show()
                    }
                })
            } else if (!preparingArea) {
                val canReconnect = scannedSsid.isNotBlank() && scannedIp.isNotBlank()
                titleRow.addView(eshareActionButton(
                    if (canReconnect) "Sambung kembali" else "Gabung",
                    accent,
                    Color.parseColor("#04241A")
                ) {
                    if (canReconnect) connectToSharingArea() else beginJoinArea()
                }.apply {
                    textSize = 10.5f
                    setPadding(eshareDp(10), 0, eshareDp(10), 0)
                    background = eshareRounded(accent, 13)
                    layoutParams = LinearLayout.LayoutParams(-2, eshareDp(36))
                })
            }
            header.addView(titleRow)
            val memberEntries = ArrayList<SharingSession.PeerInfo>()
            if (hostReady) {
                memberEntries.add(SharingSession.PeerInfo("host", localDeviceLabel))
                memberSnapshot.filter { it.id != "host" }.forEach { memberEntries.add(it) }
            } else if (connected) {
                memberSnapshot.forEach { memberEntries.add(it) }
                memberEntries.add(SharingSession.PeerInfo("local", localDeviceLabel))
            } else memberEntries.add(SharingSession.PeerInfo("local", localDeviceLabel))
            val uniqueMembers = memberEntries.distinctBy { it.id }
            val memberScrollContent = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            uniqueMembers.forEach { peer ->
                val role = when { peer.id == "host" -> "HOST"; peer.id == "local" -> "ANDA"; else -> "ONLINE" }
                val chip = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(eshareDp(9), eshareDp(7), eshareDp(9), eshareDp(7))
                    background = eshareRounded(Color.parseColor("#101916"), 12, Color.parseColor("#294438"))
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = eshareDp(7) }
                }
                chip.addView(ImageView(this).apply {
                    setImageResource(R.drawable.eshare_ic_smartphone)
                    setColorFilter(Color.parseColor("#5FE3B8"))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "Perangkat"
                    layoutParams = LinearLayout.LayoutParams(eshareDp(16), eshareDp(16)).apply {
                        marginEnd = eshareDp(6)
                    }
                })
                chip.addView(eshareUiLabel(displaySharingDeviceName(peer.name), 10f, Color.WHITE, true))
                chip.addView(eshareUiLabel(" $role", 8f, Color.parseColor("#6EE7B7"), true).apply {
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = eshareDp(5) }
                })
                memberScrollContent.addView(chip)
            }
            header.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false; addView(memberScrollContent)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(9) }
            })
            root.addView(header)
            // QR tetap tampil sampai tamu pertama benar-benar terhubung.
            // Setelah itu QR disembunyikan dan tombol Undang tampil di header.
            if (hostReady || preparingArea) {
                val inviteCard = createSharingAreaPreparationRadar().apply {
                    visibility = if (!sharingMembersJoined || inviteCardExpanded) View.VISIBLE else View.GONE
                    alpha = 1f
                    scaleY = 1f
                    translationY = 0f
                }
                inviteQrCard = inviteCard
                root.addView(inviteCard)
            }



            // Hero orbit mengikuti komposisi index.html: perangkat kiri/kanan,
            // beam bergerak, ring di tengah, dan kecepatan tepat di bawah persentase.
            progressContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (activeItems.isNotEmpty()) View.VISIBLE else View.GONE
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
            }
            val orbitHero = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(-1, eshareDp(154))
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#0B161D"), Color.parseColor("#0D1210"), Color.parseColor("#091D18"))
                ).apply {
                    cornerRadius = eshareDp(24).toFloat()
                    setStroke(eshareDp(1), Color.parseColor("#263A35"))
                }
                clipToOutline = true
            }
            val orbitBackdrop = EShareOrbitHeroBackdropView(this)
            orbitBackdrop.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) { view.post { startSharingOrbitAnimationIfNeeded() } }
                override fun onViewDetachedFromWindow(view: View) { stopSharingOrbitAnimation(clearRequest = false) }
            })
            orbitHero.addView(orbitBackdrop, FrameLayout.LayoutParams(-1, -1))
            orbitHeroBackdropView = orbitBackdrop
            orbitAnimationRequested = activeItems.isNotEmpty()
            if (orbitAnimationRequested) orbitBackdrop.post { startSharingOrbitAnimationIfNeeded() }

            val transferChip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(eshareDp(9), eshareDp(5), eshareDp(9), eshareDp(5))
                background = eshareRounded(Color.argb(140, 5, 8, 7), 30, Color.parseColor("#263A35"))
            }
            transferChip.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#1ED39A"))
                    setSize(eshareDp(6), eshareDp(6))
                }
                elevation = eshareDp(4).toFloat()
                layoutParams = LinearLayout.LayoutParams(eshareDp(6), eshareDp(6)).apply { marginEnd = eshareDp(5) }
            })
            transferChip.addView(eshareUiLabel(
                "Terhubung • Lokal", 9.5f, Color.parseColor("#A7B5AE"), true
            ))
            orbitHero.addView(transferChip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = eshareDp(9)
            })

            fun orbitDeviceNode(deviceName: String, role: String, tint: Int): LinearLayout {
                val node = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                val iconBox = FrameLayout(this).apply {
                    background = eshareRounded(Color.parseColor("#18221F"), 15, Color.parseColor("#33433D"))
                    layoutParams = LinearLayout.LayoutParams(eshareDp(48), eshareDp(48))
                }
                iconBox.addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.eshare_ic_smartphone)
                    setColorFilter(tint)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(eshareDp(10), eshareDp(8), eshareDp(10), eshareDp(8))
                    contentDescription = "Perangkat"
                }, FrameLayout.LayoutParams(-1, -1))
                node.addView(iconBox)
                node.addView(eshareUiLabel(deviceName.take(11), 12f, Color.WHITE, true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(eshareDp(74), -2).apply { topMargin = eshareDp(7) }
                })
                node.addView(eshareUiLabel(role.uppercase(Locale.ROOT), 8.5f, tint, true).apply {
                    gravity = Gravity.CENTER
                    letterSpacing = .08f
                    setPadding(eshareDp(6), eshareDp(3), eshareDp(6), eshareDp(3))
                    background = eshareRounded(Color.argb(14, Color.red(tint), Color.green(tint), Color.blue(tint)), 30,
                        Color.argb(42, 255, 255, 255))
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(3) }
                })
                return node
            }
            val peerName = activeItems.firstOrNull()?.let {
                if (sending) it.recipientName else it.senderName
            }?.takeIf { it.isNotBlank() } ?: "Perangkat"
            val leftName = if (sending) "Anda" else peerName
            val rightName = if (sending) peerName else "Anda"
            orbitHero.addView(orbitDeviceNode(leftName, "Pengirim", Color.parseColor("#38BDF8")),
                FrameLayout.LayoutParams(eshareDp(74), -2, Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = eshareDp(12); topMargin = eshareDp(43)
                })
            orbitHero.addView(orbitDeviceNode(rightName, "Penerima", Color.parseColor("#1ED39A")),
                FrameLayout.LayoutParams(eshareDp(74), -2, Gravity.TOP or Gravity.RIGHT).apply {
                    rightMargin = eshareDp(12); topMargin = eshareDp(43)
                })

            val orbitCenter = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val orbitFrame = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(eshareDp(64), eshareDp(64))
            }
            orbitRingView = EShareOrbitRingView(this).apply {
                progressValue = currentTransferPercent.coerceIn(0, 100)
                ringColor = if (activeItems.firstOrNull()?.outgoing == true) Color.parseColor("#1ED39A") else Color.parseColor("#38BDF8")
                strokeWidthDp = 4.5f
                centerFillColor = Color.parseColor("#0B100E")
                contentDescription = "Progres transfer"
            }
            orbitFrame.addView(orbitRingView, FrameLayout.LayoutParams(-1, -1))
            orbitPercentText = eshareUiLabel(
                "${currentTransferPercent.coerceIn(0, 100)}%", 15f, Color.WHITE, true
            ).apply {
                gravity = Gravity.CENTER
                tag = "eshare_mono"
                typeface = Typeface.create(jetBrainsMonoTypeface, Typeface.BOLD)
            }
            orbitFrame.addView(orbitPercentText, FrameLayout.LayoutParams(-1, -1))
            orbitCenter.addView(orbitFrame)
            orbitSpeedText = eshareUiLabel(
                if (currentTransferSpeed > 0.0) String.format(Locale.US, "%.2f MB/s", currentTransferSpeed / (1024.0 * 1024.0)).replace('.', ',') else "0,00 MB/s",
                9.5f, Color.parseColor("#AAB8B0"), true
            ).apply {
                tag = "eshare_mono"
                typeface = Typeface.create(jetBrainsMonoTypeface, Typeface.NORMAL)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(5) }
            }
            orbitCenter.addView(orbitSpeedText)
            orbitHero.addView(orbitCenter, FrameLayout.LayoutParams(eshareDp(88), -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = eshareDp(43)
            })
            if (sending) {
                orbitHero.addView(eshareActionButton("Batal", Color.parseColor("#3A2026"), Color.parseColor("#FDA4AF")) {
                    cancelActiveSend()
                }.apply {
                    textSize = 8.5f
                    setPadding(eshareDp(7), 0, eshareDp(7), 0)
                    background = eshareRounded(Color.parseColor("#3A2026"), 30, Color.parseColor("#70414A"))
                }, FrameLayout.LayoutParams(-2, eshareDp(25), Gravity.TOP or Gravity.RIGHT).apply {
                    topMargin = eshareDp(9); rightMargin = eshareDp(9)
                })
            }
            progressContainer.addView(orbitHero)

            progressText = eshareUiLabel(
                if (activeItems.isNotEmpty()) "${activeItems.first().status} • ${activeItems.first().name}" else "",
                10.5f, muted, true
            ).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, eshareDp(24), 1f)
                gravity = Gravity.CENTER_VERTICAL
            }
            val transferCaptionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(4), eshareDp(3), eshareDp(4), 0)
            }
            transferCaptionRow.addView(progressText)
            transferCaptionRow.addView(eshareUiLabel(
                if (activeItems.firstOrNull()?.outgoing == true) "TERKIRIM" else "MENERIMA",
                8.5f, if (activeItems.firstOrNull()?.outgoing == true) Color.parseColor("#1ED39A") else Color.parseColor("#38BDF8"), true
            ))
            progressContainer.addView(transferCaptionRow)

            // Referensi progress horizontal lama tetap ada untuk kompatibilitas jalur transfer.
            progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = currentTransferPercent.coerceIn(0, 100)
                visibility = View.GONE
            }
            root.addView(progressContainer)

            // Stats: total terkirim, diterima, kecepatan.
            val totalSent = sessionSnapshot.filter { it.outgoing }.sumOf {
                if (it.status == "Selesai") it.size else it.receivedBytes.coerceIn(0L, it.size.coerceAtLeast(0L))
            }
            val totalReceived = sessionSnapshot.filter { !it.outgoing }.sumOf {
                if (it.status == "Selesai") it.size else it.receivedBytes.coerceIn(0L, it.size.coerceAtLeast(0L))
            }
            val statsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(eshareDp(6), eshareDp(10), eshareDp(6), eshareDp(10))
                background = eshareRounded(Color.parseColor("#0D1512"), 18, Color.parseColor("#22332B"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
            }
            fun statCell(caption: String, value: String, valueColor: Int): LinearLayout {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                }
                val valueView = eshareUiLabel(value, 13f, valueColor, true).apply {
                    tag = "eshare_mono"
                    gravity = Gravity.CENTER
                    typeface = Typeface.create(jetBrainsMonoTypeface, Typeface.BOLD)
                }
                if (caption == "KECEPATAN") sharingSpeedText = valueView
                if (caption == "TERKIRIM • SESI INI") sharingSentText = valueView
                if (caption == "DITERIMA • SESI INI") sharingReceivedText = valueView
                cell.addView(valueView)
                cell.addView(eshareUiLabel(caption, 8.5f, muted, true).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(4) }
                })
                return cell
            }
            statsRow.addView(statCell("TERKIRIM • SESI INI", eshareFormatBytes(totalSent), Color.parseColor("#5FE3B8")))
            statsRow.addView(statCell("DITERIMA • SESI INI", eshareFormatBytes(totalReceived), Color.parseColor("#7DD3FC")))
            statsRow.addView(statCell(
                "KECEPATAN",
                if (activeItems.isNotEmpty() && currentTransferSpeed > 0.0)
                    String.format(Locale.US, "%.1f MB/s", currentTransferSpeed / (1024.0 * 1024.0)).replace('.', ',')
                else "0,0 MB/s",
                Color.WHITE
            ))
            root.addView(statsRow)
            val fileSectionHeading = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = eshareDp(7)
                }
            }
            fileSectionHeading.addView(eshareUiLabel("FILE DI RUANG INI", 9f, muted, true).apply {
                letterSpacing = 0.08f
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            val etaGroup = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(8), eshareDp(5), eshareDp(9), eshareDp(5))
                background = eshareRounded(Color.parseColor("#111F19"), 18, Color.parseColor("#294438"))
            }
            etaGroup.addView(ImageView(this).apply {
                setImageResource(R.drawable.eshare_ic_clock)
                setColorFilter(Color.parseColor("#8FA69B"))
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(eshareDp(12), eshareDp(12)).apply {
                    marginEnd = eshareDp(5)
                }
            })
            sharingEtaText = eshareUiLabel("—", 9f, Color.parseColor("#B6C9BE"), true).apply {
                gravity = Gravity.CENTER_VERTICAL
                visibility = if (activeItems.isNotEmpty()) View.VISIBLE else View.GONE
            }
            etaGroup.addView(sharingEtaText)
            fileSectionHeading.addView(etaGroup)
            root.addView(fileSectionHeading)
            updateSharingEtaLabel()

            // Filter hanya memperbarui daftar riwayat; QR dan radar tidak disentuh.
            var historyGrid: LinearLayout? = null
            val filterChips = mutableListOf<TextView>()
            val filterRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(eshareDp(3), eshareDp(3), eshareDp(3), eshareDp(3))
                background = eshareRounded(Color.parseColor("#0D1512"), 20, Color.parseColor("#22332B"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
            }
            for (filterName in listOf("Semua", "Terkirim", "Diterima")) {
                val selected = sharingFilter == filterName
                filterRow.addView(TextView(this).apply {
                    text = filterName
                    gravity = Gravity.CENTER
                    textSize = 11.5f
                    setTextColor(if (selected) Color.parseColor("#04241A") else muted)
                    typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                    setPadding(0, eshareDp(8), 0, eshareDp(8))
                    background = if (selected) eshareRounded(accent, 17) else null
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    setOnClickListener {
                        if (sharingFilter != filterName) {
                            sharingFilter = filterName
                            filterChips.forEach { chip ->
                                val selectedChip = chip.text.toString() == sharingFilter
                                chip.setTextColor(if (selectedChip) Color.parseColor("#04241A") else muted)
                                chip.background = if (selectedChip) eshareRounded(accent, 17) else null
                            }
                            historyGrid?.let { targetGrid ->
                                val latest = synchronized(receivedFiles) { receivedFiles.toList() }
                                val currentSession = if (sharingSessionStartedAt > 0L && isSharingAreaActive()) latest.filter { it.timestamp >= sharingSessionStartedAt } else emptyList()
                                populateSharingHistoryGrid(targetGrid, currentSession, sharingFilter, muted)
                            }
                        }
                    }
                }.also { filterChips.add(it) })
            }
            root.addView(filterRow)

            // Grid riwayat dipertahankan saat filter berubah.
            val grid = LinearLayout(this).apply {
                tag = "eshare-sharing-history-grid"
                orientation = LinearLayout.VERTICAL
                setPadding(eshareDp(1), eshareDp(1), eshareDp(1), eshareDp(12))
            }
            historyGrid = grid
            populateSharingHistoryGrid(grid, sessionSnapshot, sharingFilter, muted)
            val scrollContent = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(grid)
                if (historySnapshot.isNotEmpty()) {
                    addView(eshareUiLabel("RIWAYAT 30 HARI", 9f, muted, true).apply {
                        letterSpacing = 0.08f
                        setPadding(eshareDp(3), eshareDp(10), eshareDp(3), eshareDp(7))
                    })
                    val historyGrid = LinearLayout(this@MainActivity).apply {
                        tag = "eshare-sharing-30day-history"
                        orientation = LinearLayout.VERTICAL
                        setPadding(eshareDp(1), eshareDp(1), eshareDp(1), eshareDp(12))
                    }
                    populateSharingHistoryGrid(historyGrid, historySnapshot, "Semua", muted, columns = 4, compact = true)
                    addView(historyGrid)
                }
            }
            val gridScroll = ScrollView(this).apply {
                isFillViewport = true
                clipToPadding = false
                overScrollMode = View.OVER_SCROLL_NEVER
                setBackgroundColor(Color.TRANSPARENT)
                addView(scrollContent)
                layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            }
            root.addView(gridScroll)

            // Antrean gagal tetap terlihat dan dapat dicoba ulang tanpa memilih ulang file.
            val hasRetryQueue = selectedUris.isNotEmpty() && !sending
            val chooseFileButton = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#2BD8A6"), Color.parseColor("#17B985"))
                ).apply { cornerRadius = eshareDp(16).toFloat() }
                layoutParams = LinearLayout.LayoutParams(-1, eshareDp(54)).apply {
                    topMargin = eshareDp(8)
                }
                setOnClickListener {
                    if (hasRetryQueue) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Periksa file sebelum mengirim ulang")
                            .setMessage("Pengiriman sebelumnya tidak mendapat konfirmasi lengkap. Sebagian atau seluruh file mungkin sudah tersimpan di perangkat tujuan. Periksa riwayat penerima terlebih dahulu agar tidak membuat salinan duplikat.")
                            .setNegativeButton("Batal", null)
                            .setPositiveButton("Saya sudah periksa") { _, _ ->
                                val priorDirect = retrySendDirectSession
                                if (priorDirect != null && !priorDirect.isConnected()) {
                                    retrySendDirectSession = null
                                    chooseTransferRecipient()
                                } else if (retrySendTargetPeerId == null && priorDirect == null) {
                                    chooseTransferRecipient()
                                } else {
                                    doSendOnSession(targetPeerId = retrySendTargetPeerId, directSession = priorDirect)
                                }
                            }
                            .show()
                    } else {
                        startSendFileSelection()
                    }
                }
            }
            chooseFileButton.addView(ImageView(this).apply {
                setImageResource(if (hasRetryQueue) R.drawable.eshare_ic_send else R.drawable.eshare_ic_add)
                setColorFilter(Color.parseColor("#04241A"))
                layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20)).apply {
                    marginEnd = eshareDp(8)
                }
                contentDescription = if (hasRetryQueue) "Coba kirim ulang" else "Tambah file"
            })
            chooseFileButton.addView(TextView(this).apply {
                text = if (hasRetryQueue) "Coba Kirim Ulang (${selectedUris.size})" else "Pilih File"
                textSize = 14f
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#04241A"))
                gravity = Gravity.CENTER
                includeFontPadding = false
            })
            root.addView(chooseFileButton)
            if (hasRetryQueue) {
                root.addView(TextView(this).apply {
                    text = "Pilih file lain"
                    textSize = 12f
                    typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                    setTextColor(Color.parseColor("#B8F3DC"))
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    background = eshareRounded(Color.parseColor("#14251D"), 13, Color.parseColor("#3A1ED39A"))
                    layoutParams = LinearLayout.LayoutParams(-1, eshareDp(44)).apply {
                        topMargin = eshareDp(7)
                    }
                    setOnClickListener { startSendFileSelection() }
                })
            }

            replaceScreen(root)
            root.post { if (root.isAttachedToWindow) ViewCompat.requestApplyInsets(root) }
        }
    }

    private fun populateSharingHistoryGrid(
        grid: LinearLayout,
        snapshot: List<EShareReceivedFile>,
        filter: String,
        muted: Int,
        columns: Int = 2,
        compact: Boolean = false
    ) {
        grid.removeAllViews()
        val filtered = snapshot.filter {
            when (filter) {
                "Terkirim" -> it.outgoing
                "Diterima" -> !it.outgoing
                else -> true
            }
        }.asReversed()
        if (filtered.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(eshareDp(18), eshareDp(38), eshareDp(18), eshareDp(38))
            }
            empty.addView(ImageView(this).apply {
                    setImageResource(R.drawable.eshare_ic_file)
                    setColorFilter(Color.parseColor("#527D67"))
                    layoutParams = LinearLayout.LayoutParams(eshareDp(34), eshareDp(34))
                    contentDescription = "File"
                })
                empty.addView(eshareUiLabel("Belum ada file di ruang ini", 13f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(10) }
            })
            empty.addView(eshareUiLabel("Pilih file untuk mulai berbagi.", 11f, muted).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(4) }
            })
            grid.addView(empty)
            return
        }
        val wideItems = if (compact) emptyList() else filtered.filter {
            it.status == "Mengirim" || it.status == "Menerima"
        }
        val tileItems = if (compact) filtered else filtered.filter {
            it.status != "Mengirim" && it.status != "Menerima"
        }
        for (item in wideItems) {
            grid.addView(transferTile(item, wide = true).apply {
                layoutParams = LinearLayout.LayoutParams(-1, eshareDp(188)).apply { bottomMargin = eshareDp(10) }
            })
        }
        val columnCount = columns.coerceIn(1, 4)
        for (group in tileItems.chunked(columnCount)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(if (compact) 7 else 10) }
            }
            group.forEachIndexed { index, item ->
                row.addView(transferTile(item, wide = false, compact = compact).apply {
                    layoutParams = LinearLayout.LayoutParams(0, eshareDp(if (compact) 126 else 188), 1f).apply {
                        if (index < group.lastIndex) marginEnd = eshareDp(if (compact) 5 else 10)
                    }
                })
            }
            repeat(columnCount - group.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, eshareDp(1), 1f))
            }
            grid.addView(row)
        }
    }

    // Internal browser: all extensions are treated as files; no MIME whitelist.
    private fun openFileManager() {
        pendingSendFileSelection = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingFileManagerPermission = true
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 4102)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            pendingFileManagerPermission = true
            AlertDialog.Builder(this)
                .setTitle("Izin akses file")
                .setMessage("Untuk menampilkan seluruh file dan folder di penyimpanan perangkat, izinkan eShare mengelola semua file.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Buka Pengaturan") { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName")))
                    } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }.show()
            return
        }
        // Jika halaman normal masih tersedia, pasang kembali instance yang sama.
        // Posisi scroll, folder aktif, filter, dan state view tetap terjaga.
        val cachedPage = cachedFileManagerRoot
        if (!sendSelectionMode && cachedPage != null &&
            cachedFileManagerDirectoryPath == managerDirectory.absolutePath &&
            cachedPage.parent == null
        ) {
            screenHost.removeAllViews()
            screenHost.addView(cachedPage)
            return
        }

        sendSelectionMode = false
        managerDirectory = Environment.getExternalStorageDirectory()
        managerSearchQuery = ""
        managerSearchVisible = false
        managerQuickFilter = null
        selectedManagerFiles.clear()
        showFileManager()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val currentPageTag = if (::screenHost.isInitialized && screenHost.childCount > 0) screenHost.getChildAt(0).tag as? String else null
        if (currentPageTag == "eshare-file-manager") {
            if (isManagerSelectionMode()) {
                selectedManagerFiles.clear(); sendSelectionMode = false; managerRangeAnchorIndex = -1; showFileManager(); return
            }
            val parent = managerDirectory.parentFile
            if (!isManagerRoot() && parent != null && parent.canRead()) {
                managerDirectory = parent; managerRangeAnchorIndex = -1; managerSearchQuery = ""; managerSearchVisible = false
                managerQuickFilter = null; selectedManagerFiles.clear(); showFileManager()
            } else {
                sendSelectionMode = false; selectedManagerFiles.clear(); managerSearchQuery = ""; managerSearchVisible = false
                managerQuickFilter = null
                if (isSharingAreaActive()) showSharingAreaPage() else showDashboard()
            }
            return
        }
        when (currentPageTag) {
            "eshare-invite-qr" -> showInvitePage()
            "eshare-invite-page", "eshare-about-page", "eshare-permission-guide" -> showProfileTab()
            "eshare-sharing-area" -> showDashboard()
            "eshare-sharing-history-grid", "eshare-sharing-30day-history" -> if (isSharingAreaActive()) showSharingAreaPage() else showDashboard()
            "eshare-qr-scanner", "eshare-receive-qr" -> {
                scannerPageOpen = false; autoSendAfterInitialJoin = false; showDashboard()
            }
            else -> {
                if (currentPageTag == "eshare-dashboard") moveTaskToBack(true) else showDashboard()
            }
        }
    }

    private fun calculateStorageCategoryStats(root: File): Map<String, Long> {
        synchronized(storageCategoryStatsLock) {
            val key = root.absolutePath
            storageCategoryStatsCache?.takeIf { it.first == key }?.let { return it.second }
            val calculated = calculateStorageCategoryStatsUncached(root)
            storageCategoryStatsCache = key to calculated
            return calculated
        }
    }

    private fun calculateStorageCategoryStatsUncached(root: File): Map<String, Long> {
        val totals = mutableMapOf(
            "ARCHIVE" to 0L, "APK" to 0L, "PHOTO" to 0L, "VIDEO" to 0L,
            "AUDIO" to 0L, "DOCS" to 0L, "OTHER" to 0L
        )
        val stack = ArrayDeque<File>()
        val visited = HashSet<String>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val canonical = try { dir.canonicalPath } catch (_: Exception) { dir.absolutePath }
            if (!visited.add(canonical)) continue
            val children = try { dir.listFiles() } catch (_: Exception) { null } ?: continue
            for (child in children) {
                try {
                    if (child.isDirectory) {
                        if (!(dir.absolutePath == File(root, "Android").absolutePath &&
                                (child.name.equals("data", true) || child.name.equals("obb", true)))) {
                            stack.addLast(child)
                        }
                    } else if (child.isFile) {
                        val category = EShareFileCatalog.categoryOf(child)
                        if (category != null && totals.containsKey(category)) {
                            totals[category] = (totals[category] ?: 0L) + child.length()
                        }
                    }
                } catch (_: Exception) {}
            }
        }
        // Tanpa Usage Access, hitung ukuran APK yang bisa dibaca dari metadata
        // aplikasi. Data dan cache aplikasi lain memang tidak tersedia untuk app biasa.
        var appsBytes = 0L
        val countedApkPaths = HashSet<String>()
        try {
            for (app in packageManager.getInstalledApplications(0)) {
                val apkPaths = buildList {
                    app.sourceDir?.let { add(it) }
                    app.splitSourceDirs?.forEach { add(it) }
                }
                for (path in apkPaths) {
                    try {
                        val apk = File(path)
                        val canonical = apk.canonicalPath
                        if (countedApkPaths.add(canonical) && apk.isFile && apk.canRead()) {
                            appsBytes += apk.length()
                        }
                    } catch (_: Exception) {
                        // Lewati APK yang tidak dapat diakses; hasil tetap berguna sebagai estimasi.
                    }
                }
            }
        } catch (_: Exception) {
            // Jika daftar aplikasi tidak tersedia, tampilkan 0 daripada meminta izin khusus.
        }
        totals["APPS"] = appsBytes
        return totals
    }

    private fun formatStorageCategorySize(bytes: Long): String =
        if (bytes <= 0L) "0 B" else eshareFormatBytes(bytes)

    private fun showManagerSortDialog() {
        val options = listOf(
            Triple("Nama", "A–Z", 0),
            Triple("Berdasarkan ukuran", "Terbesar dahulu", 2),
            Triple("Tanggal", "Terbaru dahulu", 1),
            Triple("Menurut jenis", "Kelompok ekstensi", 3)
        )
        lateinit var sortDialog: AlertDialog
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(18), eshareDp(18), eshareDp(18), eshareDp(18))
            background = eshareRounded(Color.parseColor("#101A15"), 22, Color.parseColor("#2B4036"))
        }
        panel.addView(eshareUiLabel("Menyortir", 16f, Color.WHITE, true).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(13) }
        })
        options.chunked(2).forEach { rowOptions ->
            val optionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(8) }
            }
            rowOptions.forEachIndexed { index, option ->
                val selected = managerSortMode == option.third
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(eshareDp(12), eshareDp(12), eshareDp(10), eshareDp(12))
                    background = eshareRounded(
                        Color.parseColor(if (selected) "#1A2D24" else "#141D18"),
                        15,
                        Color.parseColor(if (selected) "#398365" else "#2A3A32")
                    )
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(0, eshareDp(76), 1f).apply {
                        if (index == 1) marginStart = eshareDp(8)
                    }
                    addView(eshareUiLabel(option.first, 11.5f, Color.WHITE, true))
                    addView(eshareUiLabel(option.second, 9f, Color.parseColor("#9AADA2")).apply {
                        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(5) }
                    })
                    setOnClickListener {
                        sortDialog.dismiss()
                        managerSortMode = option.third
                        showFileManager()
                    }
                }
                optionRow.addView(tile)
            }
            panel.addView(optionRow)
        }
        sortDialog = AlertDialog.Builder(this).setView(panel).create()
        sortDialog.show()
        sortDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        sortDialog.window?.setLayout(resources.displayMetrics.widthPixels - eshareDp(36), -2)
    }

    private fun showFileManager(preserveScroll: Boolean = true) {
        if (preserveScroll) {
            // Read the live chip viewport before the old page is detached.
            // A detached HorizontalScrollView can emit a final scroll-to-zero callback.
            val oldRoot = if (::screenHost.isInitialized) screenHost.getChildAt(0) as? ViewGroup else null
            oldRoot?.findViewWithTag<HorizontalScrollView>("eshare-manager-category-chips-scroll")?.let {
                managerChipScrollX = it.scrollX
            }
            captureManagerScrollState()
        }
        stopSharingOrbitAnimation()
        val muted = Color.parseColor("#8FA69B")
        val accent = Color.parseColor("#1ED39A")
        val storageRoot = Environment.getExternalStorageDirectory()

        fun navigateTo(directory: File) {
            managerDirectory = directory
            managerScrollPosition = 0
            managerScrollOffset = 0
            managerRangeAnchorIndex = -1
            managerSearchQuery = ""
            managerSearchVisible = false
            managerQuickFilter = null
            if (!sendSelectionMode) selectedManagerFiles.clear()
            // Jangan biarkan posisi scroll direktori lama menimpa reset posisi folder baru.
            // Jadwalkan pergantian halaman setelah dispatch tap selesai.
            screenHost.post {
                if (::screenHost.isInitialized && screenHost.getChildAt(0)?.tag == "eshare-file-manager") {
                    showFileManager(preserveScroll = false)
                }
            }
        }

        fun exitToParentOrSharing() {
            val returnToSharing = sendSelectionMode && isSharingAreaActive()
            sendSelectionMode = false
            selectedManagerFiles.clear()
            managerRangeAnchorIndex = -1
            managerSearchQuery = ""
            managerSearchVisible = false
            managerQuickFilter = null
            managerContextSheetVisible = false
            if (returnToSharing) showSharingAreaPage() else showDashboard()
        }

        var fmStatusInsetPx = 0
        var fmNavigationInsetPx = 0
        var fmImeInsetPx = 0
        var fmRootInsetCallback = false
        var fmListInsetCallback = false
        var fmRootHeightPx = 0
        var fmListHeightPx = 0
        var fmListBottomPx = 0
        var fmRootTopPaddingPx = 0
        var fmRootBottomInsetPx = 0
        var fmListBottomPaddingPx = 0
        var fmInsetDebugView: TextView? = null
        fun updateFmInsetDebugView() {
            fmInsetDebugView?.text =
                "DIAG INSET root=" + (if (fmRootInsetCallback) "OK" else "BELUM") +
                " status=$fmStatusInsetPx px  list=" +
                (if (fmListInsetCallback) "OK" else "BELUM") +
                " nav=$fmNavigationInsetPx px ime=$fmImeInsetPx px\n" +
                "rootH=$fmRootHeightPx topPad=$fmRootTopPaddingPx " +
                "rootBottomInset=$fmRootBottomInsetPx listH=$fmListHeightPx " +
                "bottom=$fmListBottomPx listPadB=$fmListBottomPaddingPx"
        }

        var pillHeaderForTouch: View? = null
        var pendingSelectionRender = false
        var pendingSelectionActions = false
        val root = object : LinearLayout(this) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                val handled = super.dispatchTouchEvent(event)
                // Native long-press may be followed by ACTION_CANCEL when a parent,
                // RecyclerView, or window takes over the pointer. Flush the queued
                // selection on either terminal event so it cannot leak into the next tap.
                if ((event.actionMasked == MotionEvent.ACTION_UP ||
                        event.actionMasked == MotionEvent.ACTION_CANCEL) &&
                    pendingSelectionRender
                ) {
                    val showActions = pendingSelectionActions
                    pendingSelectionRender = false
                    pendingSelectionActions = false
                    post {
                        if (::screenHost.isInitialized &&
                            screenHost.getChildAt(0)?.tag == "eshare-file-manager"
                        ) {
                            managerContextSheetVisible = showActions
                            // Update visible holders in place; do not rebuild RecyclerView
                            // during touch dispatch or after a cancelled pointer sequence.
                            refreshManagerSelectionViews()
                            if (showActions) showManagerSelectionActions()
                        }
                    }
                }
                if (event.actionMasked == MotionEvent.ACTION_DOWN && managerExpandedPill != null) {
                    val headerView = pillHeaderForTouch
                    if (headerView != null && headerView.width > 0 && headerView.height > 0) {
                        val location = IntArray(2)
                        headerView.getLocationOnScreen(location)
                        val insideHeader = event.rawX >= location[0] &&
                            event.rawX <= location[0] + headerView.width &&
                            event.rawY >= location[1] &&
                            event.rawY <= location[1] + headerView.height
                        if (!insideHeader) {
                            postDelayed({
                                if (managerExpandedPill != null && this.parent != null) {
                                    managerExpandedPill = null
                                    showFileManager()
                                }
                            }, 70L)
                        }
                    }
                }
                return handled
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            tag = "eshare-file-manager"
            clipToPadding = false
            setPadding(eshareDp(16), eshareDp(10), eshareDp(16), eshareDp(4))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0A100D"), Color.parseColor("#070B0A"))
            )
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }

        // Edge-to-edge: lindungi seluruh header File Manager dari status bar.
        // Padding dasar 10dp dipertahankan dan inset selalu dihitung absolut (anti akumulasi).
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val statusBarTop = insets.getInsets(
                WindowInsetsCompat.Type.statusBars()
            ).top
            val navigationBottom = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars()
            ).bottom
            val imeBottom = insets.getInsets(
                WindowInsetsCompat.Type.ime()
            ).bottom
            val systemBottom = maxOf(navigationBottom, imeBottom)
            fmRootInsetCallback = true
            fmStatusInsetPx = statusBarTop
            fmRootBottomInsetPx = systemBottom
            updateFmInsetDebugView()
            // Footer adalah anak langsung root, bukan bagian RecyclerView.
            // Beri ruang inset di root agar tombol Kirim tidak tertutup gesture bar/keyboard.
            view.setPadding(
                view.paddingLeft,
                eshareDp(10) + statusBarTop,
                view.paddingRight,
                eshareDp(4) + systemBottom
            )
            insets
        }

        // Header: back kapsul, judul, ikon cari dan urutkan.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_arrow_left)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = eshareRounded(Color.parseColor("#16211C"), 19, Color.parseColor("#2A3B33"))
            isClickable = true
            isFocusable = true
            contentDescription = "Kembali"
            layoutParams = LinearLayout.LayoutParams(eshareDp(38), eshareDp(38)).apply { marginEnd = eshareDp(10) }
            setOnClickListener { exitToParentOrSharing() }
        })
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(eshareUiLabel(
            if (sendSelectionMode) "Pilih File" else "File Manager", 18f, Color.WHITE, true
        ))
        heading.addView(eshareUiLabel(
            if (sendSelectionMode) "Pilih file untuk dikirim" else "Penyimpanan internal",
            10.5f, muted, true
        ).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(3) }
        })
        heading.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        header.addView(heading)
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_search)
            setColorFilter(if (managerSearchVisible || managerSearchQuery.isNotBlank()) accent else Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = eshareRounded(Color.parseColor("#16211C"), 19, Color.parseColor("#2A3B33"))
            isClickable = true
            isFocusable = true
            contentDescription = "Cari file atau folder"
            layoutParams = LinearLayout.LayoutParams(eshareDp(38), eshareDp(38)).apply { marginEnd = eshareDp(8) }
            setOnClickListener {
                managerSearchVisible = !managerSearchVisible
                if (!managerSearchVisible) managerSearchQuery = ""
                showFileManager()
            }
        })
        root.addView(header)
        val normalHeaderCollapseViews = mutableListOf<View>(header)

        // Breadcrumb: Penyimpanan / Download / ...
        val breadcrumbScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
        }
        val breadcrumb = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val relativePath = managerDirectory.absolutePath
            .removePrefix(storageRoot.absolutePath)
            .trim('/')
        val pathParts = if (relativePath.isBlank()) emptyList() else relativePath.split('/')
        val crumbLabels = listOf("Penyimpanan") + pathParts
        crumbLabels.forEachIndexed { index, crumb ->            if (index > 0) {
                breadcrumb.addView(ImageView(this).apply {
                    setImageResource(R.drawable.eshare_ic_chevron_right)
                    setColorFilter(muted)
                    layoutParams = LinearLayout.LayoutParams(eshareDp(16), eshareDp(16)).apply {
                        setMargins(eshareDp(3), 0, eshareDp(3), 0)
                    }
                    contentDescription = null
                })
            }
            val isLast = index == crumbLabels.lastIndex
            breadcrumb.addView(eshareUiLabel(
                crumb, 11f,
                if (isLast) Color.parseColor("#5FE3B8") else muted, true
            ).apply {
                setPadding(eshareDp(10), eshareDp(6), eshareDp(10), eshareDp(6))
                background = eshareRounded(
                    Color.parseColor(if (isLast) "#1A1ED39A" else "#121A16"), 20,
                    Color.parseColor(if (isLast) "#2B7554" else "#22332B")
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    var target = storageRoot
                    for (partIndex in 0 until index) {
                        target = File(target, pathParts[partIndex])
                    }
                    if (target.absolutePath != managerDirectory.absolutePath) navigateTo(target)
                }
            })
        }
        breadcrumbScroll.addView(breadcrumb)
        root.addView(breadcrumbScroll)

        // Quick access chips.
        fun makeChipScroll(): HorizontalScrollView = HorizontalScrollView(this).apply {
            tag = "eshare-manager-category-chips-scroll"
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isHorizontalFadingEdgeEnabled = false
            clipChildren = false
            clipToPadding = false
            setPadding(eshareDp(2), eshareDp(2), eshareDp(22), eshareDp(2))
            setOnScrollChangeListener { view, scrollX, _, _, _ ->
                val currentRoot = if (::screenHost.isInitialized) screenHost.getChildAt(0) as? ViewGroup else null
                if (currentRoot?.findViewWithTag<View>("eshare-manager-category-chips-scroll") === view) {
                    managerChipScrollX = scrollX
                }
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(6) }
        }
        var rerenderManagerContent: (() -> Unit)? = null
        var switchManagerLayout: ((Int) -> Unit)? = null
        val quickAccessChipViews = linkedMapOf<String?, TextView>()
        fun addChip(container: LinearLayout, label: String, active: Boolean, onClick: () -> Unit): TextView {
            val chip = eshareUiLabel(
                label, 11.5f,
                if (active) Color.parseColor("#5FE3B8") else muted, true
            ).apply {
                setPadding(eshareDp(13), eshareDp(8), eshareDp(13), eshareDp(8))
                minimumHeight = eshareDp(34)
                background = eshareRounded(
                    Color.parseColor(if (active) "#1A1ED39A" else "#121A16"), 20,
                    Color.parseColor(if (active) "#2B7554" else "#22332B")
                )
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = eshareDp(2)
                    marginEnd = eshareDp(7)
                }
                setOnClickListener { onClick() }
            }
            container.addView(chip)
            if (active) container.tag = chip
            return chip
        }
        fun revealActiveChip(scrollView: HorizontalScrollView, container: LinearLayout) {
            container.post {
                val chip = container.tag as? View ?: return@post
                val left = chip.left
                val right = chip.right
                val visibleLeft = scrollView.scrollX
                val visibleRight = visibleLeft + scrollView.width - scrollView.paddingRight
                when {
                    left < visibleLeft -> scrollView.scrollTo((left - scrollView.paddingLeft).coerceAtLeast(0), 0)
                    right > visibleRight -> scrollView.scrollTo(
                        (right - scrollView.width + scrollView.paddingRight).coerceAtLeast(0), 0
                    )
                }
            }
        }

        val selectionHiddenViews = mutableListOf<View>()
        if (isManagerRoot()) {
            val quickAccessLabel = eshareUiLabel("Akses cepat", 10f, muted, true).apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(3) }
            }
            root.addView(quickAccessLabel)
            selectionHiddenViews.add(quickAccessLabel)
            normalHeaderCollapseViews.add(quickAccessLabel)
            val categoryChipsScroll = makeChipScroll()
            val categoryChips = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
            }
            val categories = listOf(
                "Umum" to null,
                "Audio" to "AUDIO",
                "Photo" to "PHOTO",
                "Video" to "VIDEO",
                "APK" to "APK",
                "Arsip" to "ARCHIVE",
                "Dokumen" to "DOCS",
                "File" to "FILE"
            )
            categories.forEach { (label, category) ->
                quickAccessChipViews[category] = addChip(categoryChips, label, managerQuickFilter == category) {
                    managerChipScrollX = categoryChipsScroll.scrollX
                    managerQuickFilter = category
                    managerDirectory = storageRoot
                    managerSearchQuery = ""
                    managerSearchVisible = false
                    managerRangeAnchorIndex = -1
                    managerScrollPosition = 0
                    managerScrollOffset = 0
                    managerScrollAnchorKey = null
                    if (!sendSelectionMode) selectedManagerFiles.clear()
                    quickAccessChipViews.forEach { (key, chip) ->
                        val active = key == category
                        chip.setTextColor(if (active) Color.parseColor("#5FE3B8") else muted)
                        chip.background = eshareRounded(
                            Color.parseColor(if (active) "#1A1ED39A" else "#121A16"), 20,
                            Color.parseColor(if (active) "#2B7554" else "#22332B")
                        )
                    }
                    rerenderManagerContent?.invoke() ?: showFileManager()
                }
            }
            categoryChipsScroll.addView(categoryChips)
            root.addView(categoryChipsScroll)
            selectionHiddenViews.add(categoryChipsScroll)
            normalHeaderCollapseViews.add(categoryChipsScroll)
            categoryChipsScroll.post {
                val maxScroll = (categoryChips.width - categoryChipsScroll.width +
                    categoryChipsScroll.paddingLeft + categoryChipsScroll.paddingRight).coerceAtLeast(0)
                categoryChipsScroll.scrollTo(managerChipScrollX.coerceIn(0, maxScroll), 0)
                revealActiveChip(categoryChipsScroll, categoryChips)
            }

            // Ringkasan kapasitas penyimpanan internal, selalu dihitung dari volume perangkat.
            val storageStats = runCatching { StatFs(storageRoot.absolutePath) }.getOrNull()
            val totalStorageBytes = storageStats?.totalBytes?.coerceAtLeast(0L) ?: 0L
            val availableStorageBytes = storageStats?.availableBytes?.coerceIn(0L, totalStorageBytes) ?: 0L
            val usedStorageBytes = (totalStorageBytes - availableStorageBytes).coerceAtLeast(0L)
            val usedStoragePercent = if (totalStorageBytes > 0L) {
                ((usedStorageBytes * 100.0) / totalStorageBytes).toInt().coerceIn(0, 100)
            } else 0
            fun storageGb(bytes: Long): String =
                String.format(Locale("id", "ID"), "%.1f GB", bytes / 1_000_000_000.0)

            val storageInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(eshareDp(12), eshareDp(9), eshareDp(12), eshareDp(10))
                background = eshareRounded(Color.parseColor("#101A15"), 16, Color.parseColor("#294238"))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = eshareDp(1)
                    bottomMargin = eshareDp(12)
                }
            }
            val storageInfoHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = eshareDp(8)
                }
            }
            val storagePercent = eshareUiLabel("$usedStoragePercent%", 16f, Color.parseColor("#E9FFF5"), true)
            storageInfoHeader.addView(storagePercent)
            storageInfoHeader.addView(eshareUiLabel(
                "digunakan", 12f, Color.parseColor("#91A99C")
            ).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = eshareDp(5)
                }
            })
            storageInfoHeader.addView(eshareUiLabel(
                if (totalStorageBytes > 0L) "${storageGb(usedStorageBytes)} / ${storageGb(totalStorageBytes)}"
                else "Kapasitas tidak tersedia",
                10.5f, Color.parseColor("#B8C9C0"), true
            ))
            storageInfo.addView(storageInfoHeader)

            val storageBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = eshareRounded(Color.parseColor("#26352E"), 20)
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(-1, eshareDp(8))
            }
            val usedSegment = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#1ED39A"), Color.parseColor("#55E6C1"))
                )
                layoutParams = LinearLayout.LayoutParams(0, -1, usedStoragePercent.coerceAtLeast(1).toFloat())
            }
            val freeSegment = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#34483D"), Color.parseColor("#26352E"))
                )
                layoutParams = LinearLayout.LayoutParams(0, -1, (100 - usedStoragePercent).coerceAtLeast(1).toFloat())
            }
            storageBar.addView(usedSegment)
            storageBar.addView(freeSegment)
            storageInfo.addView(storageBar)
            storageInfo.isClickable = true
            storageInfo.isFocusable = true
            storageInfo.contentDescription = "Lihat rincian penggunaan penyimpanan"

            storageInfo.setOnClickListener {
                val loadingDialog = AlertDialog.Builder(this@MainActivity)
                    .setMessage("Menghitung penggunaan penyimpanan internal…")
                    .setCancelable(false)
                    .create()
                loadingDialog.show()
                Thread {
                    val totals = calculateStorageCategoryStats(storageRoot)
                    runOnUiThread {
                        loadingDialog.dismiss()
                        val categoryRows = listOf(
                            Triple("File kompresi", "ARCHIVE", Color.parseColor("#F5B84B")),
                            Triple("File instalasi", "APK", Color.parseColor("#60A5FA")),
                            Triple("Gambar", "PHOTO", Color.parseColor("#C084FC")),
                            Triple("Video", "VIDEO", Color.parseColor("#FB7185")),
                            Triple("Audio", "AUDIO", Color.parseColor("#38BDF8")),
                            Triple("Dokumen", "DOCS", Color.parseColor("#5FE3B8")),
                            Triple("Aplikasi", "APPS", Color.parseColor("#34D399")),
                            Triple("File lain", "OTHER", Color.parseColor("#A1A1AA"))
                        )
                        val panel = LinearLayout(this@MainActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(eshareDp(16), eshareDp(17), eshareDp(16), eshareDp(14))
                            background = eshareRounded(Color.parseColor("#101A15"), 22, Color.parseColor("#2B4036"))
                        }
                        panel.addView(eshareUiLabel("Rincian penyimpanan internal", 15f, Color.WHITE, true).apply {
                            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(4) }
                        })
                        lateinit var categoryDialog: AlertDialog
                        categoryRows.chunked(2).forEach { rowItems ->
                            val gridRow = LinearLayout(this@MainActivity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(8) }
                            }
                            rowItems.forEachIndexed { index, item ->
                                val filter = item.second
                                val tile = LinearLayout(this@MainActivity).apply {
                                    orientation = LinearLayout.VERTICAL
                                    gravity = Gravity.CENTER_VERTICAL
                                    setPadding(eshareDp(11), eshareDp(11), eshareDp(9), eshareDp(10))
                                    background = eshareRounded(Color.parseColor("#151F19"), 14, Color.parseColor("#2A3B32"))
                                    isClickable = true
                                    isFocusable = true
                                    layoutParams = LinearLayout.LayoutParams(0, eshareDp(72), 1f).apply {
                                        if (index == 1) marginStart = eshareDp(8)
                                    }
                                }
                                val titleRow = LinearLayout(this@MainActivity).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    gravity = Gravity.CENTER_VERTICAL
                                }
                                titleRow.addView(View(this@MainActivity).apply {
                                    background = eshareRounded(item.third, 20)
                                    layoutParams = LinearLayout.LayoutParams(eshareDp(8), eshareDp(8)).apply {
                                        marginEnd = eshareDp(7)
                                    }
                                })
                                titleRow.addView(eshareUiLabel(item.first, 10.5f, Color.WHITE, true).apply {
                                    maxLines = 1
                                    ellipsize = android.text.TextUtils.TruncateAt.END
                                })
                                tile.addView(titleRow)
                                tile.addView(eshareUiLabel(
                                    formatStorageCategorySize(totals[filter] ?: 0L), 13f, Color.WHITE, true
                                ).apply {
                                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(8) }
                                })
                                tile.setOnClickListener {
                                    categoryDialog.dismiss()
                                    if (filter == "APPS") {
                                        try {
                                            startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
                                        } catch (_: Exception) {
                                            startActivity(Intent(Settings.ACTION_SETTINGS))
                                        }
                                    } else {
                                        managerQuickFilter = filter
                                        managerDirectory = storageRoot
                                        managerSearchQuery = ""
                                        managerSearchVisible = false
                                        managerRangeAnchorIndex = -1
                                        selectedManagerFiles.clear()
                                        showFileManager()
                                    }
                                }
                                gridRow.addView(tile)
                            }
                            panel.addView(gridRow)
                        }
                        val close = eshareUiLabel("TUTUP", 10.5f, Color.parseColor("#5FE3B8"), true).apply {
                            gravity = Gravity.CENTER
                            setPadding(eshareDp(12), eshareDp(9), eshareDp(12), eshareDp(5))
                            isClickable = true
                            isFocusable = true
                        }
                        panel.addView(close)
                        categoryDialog = AlertDialog.Builder(this@MainActivity).setView(panel).create()
                        close.setOnClickListener { categoryDialog.dismiss() }
                        categoryDialog.show()
                        categoryDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
                        categoryDialog.window?.setLayout(resources.displayMetrics.widthPixels - eshareDp(30), -2)
                    }
                }.start()
            }
            root.addView(storageInfo)
            selectionHiddenViews.add(storageInfo)
            normalHeaderCollapseViews.add(storageInfo)
        }

        // Search bar, diisi setelah renderList terdefinisi.
        val searchWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (managerSearchVisible || managerSearchQuery.isNotBlank()) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
        }
        root.addView(searchWrap)

        // Header khusus mode pilih mengikuti mockup folder terpilih.
        val selectionHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "eshare-manager-selection-header"
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = eshareDp(10)
            }
        }
        val closeSelection = FrameLayout(this).apply {
            background = eshareRounded(Color.parseColor("#080D0B"), 28, Color.parseColor("#17231D"))
            layoutParams = LinearLayout.LayoutParams(eshareDp(40), eshareDp(40)).apply { marginEnd = eshareDp(10) }
            contentDescription = "Kembali ke beranda"
            isClickable = true
            isFocusable = true
            addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.eshare_ic_arrow_left); setColorFilter(Color.WHITE); scaleType = ImageView.ScaleType.CENTER_INSIDE }, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener {
                exitToParentOrSharing()
            }
        }
        selectionHeader.addView(closeSelection)
        val selectionTitleWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val selectionTitle = eshareUiLabel("0 dipilih", 17f, Color.WHITE, true).apply {
            tag = "eshare-manager-selection-title"
        }
        val selectionSubtitle = eshareUiLabel("Pilih file atau folder", 9.5f, Color.parseColor("#1ED39A")).apply {
            tag = "eshare-manager-selection-subtitle"
        }
        selectionTitleWrap.addView(selectionTitle)
        selectionTitleWrap.addView(selectionSubtitle)
        selectionHeader.addView(selectionTitleWrap)
        val selectAllButton = eshareUiLabel("Pilih semua", 10.5f, Color.parseColor("#1ED39A"), true).apply {
            gravity = Gravity.CENTER
            setPadding(eshareDp(11), eshareDp(9), eshareDp(11), eshareDp(9))
            background = eshareRounded(Color.parseColor("#14251D"), 20, Color.parseColor("#3A1ED39A"))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val current = managerVisibleEntries
                if (current.isNotEmpty() && current.all { selectedManagerFiles.contains(it) }) {
                    // Batalkan hanya item yang sedang terlihat. Pilihan dari folder
                    // atau filter lain tetap dipertahankan.
                    current.forEach { selectedManagerFiles.remove(it) }
                    // Mode kirim tetap aktif agar footer Kirim tidak menghilang.
                    managerRangeAnchorIndex = -1
                } else {
                    current.forEach { selectedManagerFiles.add(it) }
                }
                showFileManager()
            }
        }
        selectionHeader.addView(selectAllButton)
        root.addView(selectionHeader)
        // Letakkan header seleksi di posisi paling atas, menggantikan header normal.
        root.removeView(selectionHeader)
        root.addView(selectionHeader, 0)

        val selectionHint = eshareUiLabel(
            if (sendSelectionMode) "Ketuk file untuk memilih. Ketuk lagi untuk batal pilih." else "Ketuk tile buat pilih / batal • keluar mode pilih buat buka folder",
            10f, Color.parseColor("#91A198")
        ).apply {
            visibility = if (sendSelectionMode) View.VISIBLE else View.GONE
            setPadding(eshareDp(2), eshareDp(2), eshareDp(2), eshareDp(2))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = eshareDp(9)
            }
        }
        // Hint dipasang setelah segmented control agar posisinya tepat di bawahnya.

        // Toolbar ringkas mengikuti acuan File Manager: jumlah item, sortir, dan buat.
        managerExpandedPill = null
        val sectionHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = eshareDp(9)
            }
        }
        val sectionCountText = eshareUiLabel("", 10.5f, muted, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        sectionHeader.addView(sectionCountText)

        fun makeToolbarButton(label: String, tint: Int = Color.WHITE): TextView =
            eshareUiLabel(label, 11f, tint, true).apply {
                gravity = Gravity.CENTER
                setPadding(eshareDp(12), eshareDp(8), eshareDp(12), eshareDp(8))
                background = eshareRounded(
                    Color.parseColor("#121A16"), 20,
                    Color.parseColor("#2A3B33")
                )
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = eshareDp(6)
                }
            }

        sectionHeader.addView(makeToolbarButton("Sortir").apply {
            setOnClickListener { showManagerSortDialog() }
        })
        val createToolbarButton = makeToolbarButton("+ Buat", Color.parseColor("#5FE3B8")).apply {
            background = eshareRounded(
                Color.parseColor("#101D17"), 20,
                Color.parseColor("#397A5F")
            )
            setOnClickListener { showCreateMenu() }
        }
        sectionHeader.addView(createToolbarButton)
        pillHeaderForTouch = null
        root.addView(sectionHeader)
        normalHeaderCollapseViews.add(sectionHeader)

        // Segmented control selalu terlihat; pergantian mode hanya mengubah presentasi.
        val viewSegment = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(3), eshareDp(3), eshareDp(3), eshareDp(3))
            background = eshareRounded(Color.parseColor("#101713"), 14, Color.parseColor("#202D26"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = eshareDp(10)
            }
        }
        val displayModeChoices = mutableListOf<Triple<Int, LinearLayout, ImageView>>()
        listOf(
            Triple("List", 0, R.drawable.eshare_ic_list_view),
            Triple("Grid 2", 2, R.drawable.eshare_ic_grid_2),
            Triple("Grid 4", 1, R.drawable.eshare_ic_grid_4)
        ).forEach { option ->
            val selectedMode = managerDisplayMode == option.second
            val choice = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(eshareDp(5), eshareDp(8), eshareDp(5), eshareDp(8))
                background = if (selectedMode) {
                    GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        intArrayOf(Color.parseColor("#27E2A8"), Color.parseColor("#12B98A"))
                    ).apply { cornerRadius = eshareDp(10).toFloat() }
                } else {
                    eshareRounded(Color.TRANSPARENT, 10)
                }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = eshareDp(2)
                    marginEnd = eshareDp(2)
                }
                isClickable = true
                isFocusable = true
            }
            val modeIcon = ImageView(this).apply {
                setImageResource(option.third)
                imageTintList = ColorStateList.valueOf(
                    if (selectedMode) Color.parseColor("#041A11") else muted
                )
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                layoutParams = LinearLayout.LayoutParams(eshareDp(15), eshareDp(15)).apply {
                    marginEnd = eshareDp(5)
                }
            }
            choice.addView(modeIcon)
            displayModeChoices.add(Triple(option.second, choice, modeIcon))
            val modeLabel = eshareUiLabel(
                option.first, 11f,
                if (selectedMode) Color.parseColor("#041A11") else muted, true
            )
            choice.addView(modeLabel)
            choice.tag = modeLabel
            choice.setOnClickListener {
                if (managerDisplayMode != option.second) {
                    managerDisplayMode = option.second
                    displayModeChoices.forEach { (mode, item, icon) ->
                        val active = mode == option.second
                        item.background = if (active) {
                            GradientDrawable(
                                GradientDrawable.Orientation.LEFT_RIGHT,
                                intArrayOf(Color.parseColor("#27E2A8"), Color.parseColor("#12B98A"))
                            ).apply { cornerRadius = eshareDp(10).toFloat() }
                        } else eshareRounded(Color.TRANSPARENT, 10)
                        icon.imageTintList = ColorStateList.valueOf(
                            if (active) Color.parseColor("#041A11") else muted
                        )
                        (item.tag as? TextView)?.setTextColor(
                            if (active) Color.parseColor("#041A11") else muted
                        )
                    }
                    getSharedPreferences("eshare_file_manager", Context.MODE_PRIVATE)
                        .edit().putInt("display_mode", option.second).apply()
                    root.post {
                        if (screenHost.getChildAt(0) === root) {
                            switchManagerLayout?.invoke(option.second)
                            rerenderManagerContent?.invoke() ?: showFileManager()
                        }
                    }
                }
            }
            viewSegment.addView(choice)
        }
        root.addView(viewSegment)
        root.addView(selectionHint)

        if (managerClipboard.isNotEmpty()) {
            val clipboardRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(8) }
            }
            clipboardRow.addView(eshareUiLabel(
                "Tempel",
                11.5f, Color.parseColor("#04241A"), true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(eshareDp(14), eshareDp(9), eshareDp(14), eshareDp(9))
                background = eshareRounded(accent, 13)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                setOnClickListener { pasteManagerClipboard() }
            })
            clipboardRow.addView(eshareUiLabel("Batal", 11.5f, Color.parseColor("#FCA5A5"), true).apply {
                gravity = Gravity.CENTER
                setPadding(eshareDp(14), eshareDp(9), eshareDp(14), eshareDp(9))
                background = eshareRounded(Color.parseColor("#2A1719"), 13, Color.parseColor("#593033"))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = eshareDp(8) }
                setOnClickListener { cancelManagerClipboard() }
            })
            root.addView(clipboardRow)
        }

        val renderItems = mutableListOf<FileManagerRenderItem>()
        val list = androidx.recyclerview.widget.RecyclerView(this).apply {
            tag = "eshare-manager-list"
            isVerticalScrollBarEnabled = false
            isNestedScrollingEnabled = false
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            layoutManager = if (managerDisplayMode == 0) {
                androidx.recyclerview.widget.LinearLayoutManager(this@MainActivity)
            } else {
                androidx.recyclerview.widget.GridLayoutManager(
                    this@MainActivity, if (managerDisplayMode == 2) 2 else 4
                ).apply {
                    spanSizeLookup = object : androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int): Int =
                            if (renderItems.getOrNull(position)?.fullSpan == true) spanCount else 1
                    }
                }
            }
            itemAnimator = null
            setHasFixedSize(false)
            overScrollMode = View.OVER_SCROLL_NEVER
            // Item terakhir boleh bergulir melewati area padding bawah.
            // Ini penting agar konten tidak berhenti tepat di belakang gesture bar.
            clipToPadding = false
            setPadding(0, eshareDp(6), 0, eshareDp(16))
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val navigationBottom = insets.getInsets(
                    WindowInsetsCompat.Type.navigationBars()
                ).bottom
                val imeBottom = insets.getInsets(
                    WindowInsetsCompat.Type.ime()
                ).bottom
                // IME sudah mencakup area bawah saat keyboard tampil pada perangkat
                // modern; gunakan nilai terbesar agar navigation bar tidak dihitung dua kali.
                val systemBottom = maxOf(navigationBottom, imeBottom)
                fmListInsetCallback = true
                fmNavigationInsetPx = navigationBottom
                fmImeInsetPx = imeBottom
                updateFmInsetDebugView()
                if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                    Log.d(
                        "FM_INSET",
                        "nav=$navigationBottom ime=$imeBottom max=$systemBottom decorFits=false"
                    )
                }
                view.setPadding(
                    view.paddingLeft,
                    view.paddingTop,
                    view.paddingRight,
                    eshareDp(120)
                )
                insets
            }
            setBackgroundColor(Color.parseColor("#0D1512"))
            // Gunakan cache dan recycled pool default RecyclerView agar scroll grid
            // tidak terus-menerus membuat holder baru; ukuran span tetap diatur LayoutManager.
            adapter = FileManagerAdapter { view ->
                disableManagerItemTransitions(view)
            }
            addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                    val manager = layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
                    managerScrollPosition = manager?.findFirstVisibleItemPosition()?.coerceAtLeast(0) ?: 0
                    managerScrollOffset = manager?.findViewByPosition(managerScrollPosition)?.top ?: 0
                    managerScrollAnchorKey = renderItems.getOrNull(managerScrollPosition)?.key?.toString()
                    ?: managerScrollAnchorKey
                    // DIAGNOSTIC: keep header layout stable while scrolling.
                    // The previous VISIBLE/GONE toggles resized the parent LinearLayout
                    // during active RecyclerView gestures and could invalidate touch geometry.
                    // Auto-collapse is temporarily disabled to isolate the ghost-touch source.
                }
            })
        }
        val scroll = list
        switchManagerLayout = { mode ->
            list.layoutManager = if (mode == 0) {
                androidx.recyclerview.widget.LinearLayoutManager(this@MainActivity)
            } else {
                androidx.recyclerview.widget.GridLayoutManager(
                    this@MainActivity, if (mode == 2) 2 else 4
                ).apply {
                    spanSizeLookup = object : androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int): Int =
                            if (renderItems.getOrNull(position)?.fullSpan == true) spanCount else 1
                    }
                }
            }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            marginStart = eshareDp(-6)
            marginEnd = eshareDp(-6)
        })
        val sendSelectionFooter = LinearLayout(this).apply {
            tag = "eshare-manager-send-footer"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(eshareDp(14), eshareDp(11), eshareDp(14), eshareDp(11))
            background = eshareRounded(Color.parseColor("#1ED39A"), 15)
            visibility = if (sendSelectionMode) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(52)).apply {
                topMargin = eshareDp(8)
                bottomMargin = eshareDp(6)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (selectedManagerFiles.none { it.exists() && it.canRead() }) {
                    setStatus("Pilih minimal satu file atau folder terlebih dahulu.")
                } else {
                    handleManagerSelectionAction("Kirim")
                }
            }
            addView(TextView(this@MainActivity).apply {
                tag = "eshare-manager-send-footer-label"
                text = "Kirim (0)"
                textSize = 13f
                gravity = Gravity.CENTER
                typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#04241A"))
            }, LinearLayout.LayoutParams(-1, -1))
        }
        root.addView(sendSelectionFooter)

        if (
            applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            getSharedPreferences("eshare_diagnostics", Context.MODE_PRIVATE)
                .getBoolean("show_fm_inset_overlay", false)
        ) {
            fmInsetDebugView = TextView(this).apply {
                text = "DIAG INSET  menunggu WindowInsets..."
                setTextColor(Color.parseColor("#FFD166"))
                textSize = 10f
                setPadding(eshareDp(8), eshareDp(5), eshareDp(8), eshareDp(5))
                setBackgroundColor(Color.parseColor("#332A2100"))
                isClickable = false
                isFocusable = false
            }
            root.addView(
                fmInsetDebugView,
                root.indexOfChild(list),
                LinearLayout.LayoutParams(-1, -2)
            )
            updateFmInsetDebugView()
        }

                // File Manager menggunakan ruang penuh; seluruh aksi tersedia lewat menu kontekstual.

        fun renderList() {
            // Ambil anchor langsung dari LayoutManager sebelum dataset disentuh.
            // Ini mencegah posisi lama/stale mengirim pengguna kembali ke item pertama.
            (list.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)?.let { manager ->
                val firstVisible = manager.findFirstVisibleItemPosition()
                if (firstVisible != androidx.recyclerview.widget.RecyclerView.NO_POSITION) {
                    managerScrollPosition = firstVisible.coerceAtLeast(0)
                    managerScrollOffset = manager.findViewByPosition(firstVisible)?.top ?: managerScrollOffset
                    managerScrollAnchorKey = manager.findViewByPosition(firstVisible)?.tag as? String
                        ?: renderItems.getOrNull(firstVisible)?.key?.toString()
                        ?: managerScrollAnchorKey
                }
            }
            // Rebuild satu-satunya container daftar secara sinkron; jangan biarkan
            // child lama atau transition tertinggal saat filter/pencarian berubah.
            renderItems.clear()
            list.setBackgroundColor(Color.parseColor("#0D1512"))
            fun appendRenderItem(key: String, fullSpan: Boolean = false, create: () -> View) {
                val stableKey = key.removePrefix("list:").removePrefix("grid:")
                var stableId = 1125899906842597L
                stableKey.forEach { stableId = stableId * 31L + it.code.toLong() }
                renderItems.add(FileManagerRenderItem(stableId, fullSpan, create))
            }
            val categoryFilter = managerQuickFilter
            val isGlobalCategory = isManagerRoot() && categoryFilter in
                setOf("AUDIO", "PHOTO", "VIDEO", "APK", "ARCHIVE", "DOCS", "FILE", "OTHER")
            val catalogEntries = if (isGlobalCategory) {
                EShareFileCatalog.cached(storageRoot, categoryFilter!!)
            } else null
            val categoryScanPending = isGlobalCategory && catalogEntries == null
            if (categoryScanPending) {
                val requestedCategory = categoryFilter!!
                EShareFileCatalog.request(storageRoot, requestedCategory, contentResolver) {
                    runOnUiThread {
                        if (managerQuickFilter == requestedCategory && isManagerRoot() &&
                            ::screenHost.isInitialized &&
                            screenHost.getChildAt(0)?.tag == "eshare-file-manager"
                        ) (rerenderManagerContent ?: { showFileManager() }).invoke()
                    }
                }
            }
            val allEntries = if (isGlobalCategory) {
                catalogEntries ?: emptyList()
            } else {
                EShareDirectoryCache.list(managerDirectory)
            }
            val filtered = allEntries.filter { file ->
                val matchesQuick = when (managerQuickFilter) {
                    "AUDIO", "PHOTO", "VIDEO", "APK", "ARCHIVE", "DOCS", "FILE", "OTHER" -> true
                    else -> true
                }
                val matchesSearch = managerSearchQuery.isBlank() ||
                    file.name.contains(managerSearchQuery, ignoreCase = true)
                matchesQuick && matchesSearch
            }.let { matches ->
                // Prioritas jenis dokumen/arsip ditetapkan katalog; jangan ditimpa
                // sortir umum agar urutan PDF → Word → Excel → PowerPoint tetap.
                if (categoryFilter == "DOCS" || categoryFilter == "ARCHIVE") matches
                else matches.sortedWith(eshareManagerSortComparator(managerSortMode))
            }
            val normalEntries = filtered.filter { !eshareIsHiddenEntry(it) }
            val hiddenEntries = filtered.filter { eshareIsHiddenEntry(it) }
            val visibleEntries = normalEntries +
                if (managerHiddenExpanded) hiddenEntries else emptyList()
            managerVisibleEntries = visibleEntries
            val selectionMode = isManagerSelectionMode()
            // Saat action sheet terbuka, sembunyikan header seleksi agar tidak
            // bertumpuk dengan panel tindakan di bagian bawah.
            selectionHeader.visibility =
                if (selectionMode && !managerContextSheetVisible) View.VISIBLE else View.GONE
            header.visibility = if (selectionMode) View.GONE else View.VISIBLE
            selectionHiddenViews.forEach { it.visibility = if (selectionMode) View.GONE else View.VISIBLE }
            searchWrap.visibility = if (selectionMode) View.GONE
                else if (managerSearchVisible || managerSearchQuery.isNotBlank()) View.VISIBLE else View.GONE
            selectionHint.visibility = if (sendSelectionMode || (selectionMode && managerDisplayMode != 0)) View.VISIBLE else View.GONE
            sectionHeader.visibility = View.VISIBLE
            sectionCountText.visibility = if (selectionMode) View.INVISIBLE else View.VISIBLE
            createToolbarButton.visibility = if (selectionMode) View.GONE else View.VISIBLE
            viewSegment.visibility = View.VISIBLE
            val selectedItems = selectedManagerFiles.filter { it.exists() }
            val selectedBytes = selectedItems.sumOf {
                if (it.isDirectory) EShareFolderStats.cachedSize(it.absolutePath)
                else it.length().coerceAtLeast(0L)
            }
            val selectedEntries = selectedItems.sumOf {
                if (it.isDirectory) (EShareFolderStats.cached(it.absolutePath)?.first ?: 0)
                else 1
            }
            selectionTitle.text = "${selectedItems.size} dipilih"
            selectionSubtitle.text = if (selectedItems.isEmpty()) "Pilih file atau folder"
                else "${String.format(Locale.US, "%,d", selectedEntries).replace(',', '.')} item • ${eshareFormatBytes(selectedBytes)}"
            selectAllButton.text = if (visibleEntries.isNotEmpty() && visibleEntries.all { selectedManagerFiles.contains(it) })
                "Batal semua" else "Pilih semua"
            val activeCategoryLabel = when (managerQuickFilter) {
                "AUDIO" -> "Audio"
                "PHOTO" -> "Photo"
                "VIDEO" -> "Video"
                "APK" -> "APK"
                "ARCHIVE" -> "Arsip"
                "DOCS" -> "Dokumen"
                "FILE" -> "File"
                "OTHER" -> "File lain"
                else -> ""
            }
            val folderCount = filtered.count { it.isDirectory }
            val fileCount = filtered.count { it.isFile }
            sectionCountText.visibility = if (managerExpandedPill == null) View.VISIBLE else View.GONE
            sectionCountText.text = when {
                categoryScanPending -> "Memindai seluruh penyimpanan…"
                else -> buildString {
                    if (folderCount > 0) append("$folderCount folder")
                    if (fileCount > 0) {
                        if (isNotEmpty()) append(" • ")
                        append("$fileCount file")
                    }
                    if (isEmpty()) append("Kosong")
                    if (activeCategoryLabel.isNotBlank()) append(" • $activeCategoryLabel")
                    append(" • Menyortir: ${eshareManagerSortName(managerSortMode)}")
                }
            }

            fun createRow(file: File, index: Int, dimmed: Boolean): View {
                val isSelected = selectedManagerFiles.contains(file)
                val rowBackground = android.graphics.drawable.StateListDrawable().apply {
                    addState(
                        intArrayOf(android.R.attr.state_selected, android.R.attr.state_pressed),
                        eshareRounded(Color.parseColor("#315B48"), 12, accent)
                    )
                    addState(
                        intArrayOf(android.R.attr.state_selected),
                        eshareRounded(Color.parseColor("#1C2E25"), 12, accent)
                    )
                    addState(
                        intArrayOf(android.R.attr.state_pressed),
                        eshareRounded(Color.parseColor("#20382D"), 12, accent)
                    )
                    addState(intArrayOf(), eshareRounded(Color.TRANSPARENT, 12))
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(eshareDp(8), eshareDp(7), eshareDp(6), eshareDp(7))
                    minimumHeight = eshareDp(58)
                    alpha = if (dimmed) 0.55f else 1f
                    background = rowBackground
                    this.isSelected = isSelected
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                        setMargins(0, eshareDp(1), 0, eshareDp(1))
                    }
                }
                row.setOnClickListener {
                    if (file.isDirectory) {
                        // Di mode kirim, tap folder tetap membuka isinya.
                        // Folder masih bisa dipilih lewat long-press untuk dikirim sebagai ZIP.
                        if (isManagerSelectionMode()) {
                            selectedManagerFiles.remove(file)
                            sendSelectionMode = true
                        }
                        navigateTo(file)
                    } else if (sendSelectionMode || isManagerSelectionMode()) {
                        toggleManagerFileSelection(file)
                        // Jangan rebind holder saat RecyclerView masih menyelesaikan tap.
                        row.post { refreshManagerSelectionViews() }
                    } else {
                        openManagerFile(file)
                    }
                }
                // Long press ditentukan dari durasi sentuh dan baru diproses saat jari dilepas.
                FileManagerSwipeGesture.attach(
                    row = row,
                    accent = accent,
                    rowBackground = rowBackground,
                    touchSlop = android.view.ViewConfiguration.get(this).scaledTouchSlop,
                    swipeCommitDistance = eshareDp(52).toFloat(),
                    swipeVisualLimit = eshareDp(76).toFloat(),
                    isFileSelected = { selectedManagerFiles.contains(file) },
                    onSelectRange = { selectManagerRange(index, visibleEntries) },
                    onSelectionChanged = {
                        // Swipe memilih rentang; tunda rebind sampai gesture selesai.
                        list.post {
                            (list.adapter as? FileManagerAdapter)?.refreshVisibleItems(list)
                        }
                    },
                    onLongPress = {
                        row.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        managerRangeAnchorIndex = -1
                        // Long-press pertama memulai seleksi; berikutnya menambahkan item.
                        if (!isManagerSelectionMode()) selectedManagerFiles.clear()
                        selectedManagerFiles.add(file)
                        pendingSelectionActions = true
                        pendingSelectionRender = true
                    }
                )


                val selectionIndicator = FrameLayout(this).apply {
                    background = selectionIndicatorBackground(isSelected)
                    visibility = if (isManagerSelectionMode()) View.VISIBLE else View.GONE
                    // Indicator hanya visual. Seluruh kartu memakai satu touch target
                    // agar long-press dan swipe tidak terpotong oleh child clickable.
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    contentDescription = if (isSelected) "Terpilih" else "Belum dipilih"
                    layoutParams = LinearLayout.LayoutParams(eshareDp(21), eshareDp(21)).apply {
                        marginEnd = eshareDp(10)
                    }
                    if (isSelected) addView(createSelectionIcon("check", Color.WHITE, 16), FrameLayout.LayoutParams(-1, -1))
                }.also { row.addView(it) }
                row.tag = FileManagerSelectionBinder {
                    val selectedNow = selectedManagerFiles.contains(file)
                    row.isSelected = selectedNow
                    selectionIndicator.visibility = if (isManagerSelectionMode()) View.VISIBLE else View.GONE
                    selectionIndicator.background = selectionIndicatorBackground(selectedNow)
                    selectionIndicator.contentDescription = if (selectedNow) "Batalkan pilihan ${file.name}" else "Pilih ${file.name}"
                    if (selectedNow && selectionIndicator.childCount == 0) {
                        selectionIndicator.addView(createSelectionIcon("check", Color.WHITE, 16), FrameLayout.LayoutParams(-1, -1))
                    } else if (!selectedNow && selectionIndicator.childCount > 0) {
                        selectionIndicator.removeAllViews()
                    }
                }
                if (isManagerMediaFile(file)) {
                    val mediaVisual = FrameLayout(this).apply {
                        background = eshareRounded(Color.parseColor("#17251E"), 9)
                        clipToOutline = true
                    }
                    val mediaThumbnail = ImageView(this).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        contentDescription = "Pratinjau ${file.name}"
                        setBackgroundColor(Color.parseColor("#17251E"))
                    }
                    mediaVisual.addView(mediaThumbnail, FrameLayout.LayoutParams(-1, -1))
                    loadManagerMediaThumbnail(file, mediaThumbnail, eshareDp(96))
                    if (isManagerVideoFile(file)) {
                        val play = ImageView(this).apply { setImageResource(android.R.drawable.ic_media_play); setColorFilter(Color.WHITE); contentDescription = "Video"; background = eshareRounded(Color.parseColor("#99000000"), 20); setPadding(eshareDp(5), eshareDp(5), eshareDp(5), eshareDp(5)) }
                        mediaVisual.addView(play, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                        val duration = eshareUiLabel("", 8f, Color.WHITE, true).apply {
                            gravity = Gravity.CENTER
                            visibility = View.GONE
                            setPadding(eshareDp(4), eshareDp(1), eshareDp(4), eshareDp(1))
                            background = eshareRounded(Color.parseColor("#CC000000"), 5)
                        }
                        mediaVisual.addView(duration, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
                            setMargins(0, 0, eshareDp(3), eshareDp(3))
                        })
                        loadManagerVideoDuration(file, duration)
                    }
                    row.addView(mediaVisual, LinearLayout.LayoutParams(eshareDp(48), eshareDp(48)).apply {
                        marginEnd = eshareDp(10)
                    })
                } else {
                    val fileIconView = if (file.isDirectory) createManagerFolderIcon(40)
                        else createManagerFileIcon(file, 40)
                    row.addView(fileIconView, LinearLayout.LayoutParams(eshareDp(40), eshareDp(40)).apply {
                        marginEnd = eshareDp(10)
                    })
                }
                val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                info.addView(eshareUiLabel(file.name, 12.5f, Color.WHITE, true).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                val subLabel = if (file.isDirectory) {
                    val stats = EShareFolderStats.cached(file.absolutePath)
                    if (stats == null) requestFolderStats(file)
                    eshareUiLabel(
                        if (stats != null) EShareFolderStats.text(stats) else "Menghitung…",
                        10.5f, muted
                    ).apply {
                        tag = "folder-stats-${file.absolutePath}"
                        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(3) }
                    }
                } else {
                    val ext = file.extension.uppercase(Locale.US)
                    eshareUiLabel(
                        eshareFormatBytes(file.length()) + if (ext.isNotBlank()) " • $ext" else "",
                        10.5f, muted
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(3) }
                    }
                }
                info.addView(subLabel)
                info.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                row.addView(info)
                if (file.isDirectory) {
                    row.addView(ImageView(this).apply {
                        setImageResource(R.drawable.eshare_ic_chevron_right)
                        setColorFilter(muted)
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        layoutParams = LinearLayout.LayoutParams(eshareDp(28), eshareDp(34))
                        contentDescription = "Buka folder ${file.name}"
                        // The row owns click and long-press handling. A separate
                        // clickable chevron creates a second touch target that can
                        // bypass the row's native long-press / swipe gesture lifecycle.
                        isClickable = false
                        isFocusable = false
                    })
                }
                val rowContainer = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(row)
                    addView(View(this@MainActivity).apply {
                        setBackgroundColor(Color.parseColor("#1E2B25"))
                    }, LinearLayout.LayoutParams(-1, eshareDp(1)).apply {
                        marginStart = eshareDp(72)
                        marginEnd = eshareDp(8)
                    })
                }
                return rowContainer
            }

            if (filtered.isEmpty()) {
                val filterTitle = when (managerQuickFilter) {
                    "AUDIO" -> "Audio"
                    "PHOTO" -> "Photo"
                    "VIDEO" -> "Video"
                    "APK" -> "APK"
                    "ARCHIVE" -> "Arsip"
                    "DOCS" -> "Dokumen"
                    "FILE" -> "File"
                    "OTHER" -> "File lain"
                    else -> null
                }
                val message = when {
                    categoryScanPending -> "Sedang mencari file di seluruh penyimpanan perangkat."
                    managerSearchQuery.isNotBlank() -> "Tidak ada file atau folder yang cocok."
                    filterTitle != null -> "Tidak ada file $filterTitle di penyimpanan yang dapat diakses."
                    allEntries.isEmpty() -> "Folder kosong atau tidak dapat dibaca."
                    else -> "Tidak ada hasil."
                }
                val emptyIcon = when (managerQuickFilter) {
                    "AUDIO" -> "AUDIO"
                    "PHOTO" -> "FOTO"
                    "VIDEO" -> "VIDEO"
                    "APK" -> "APK"
                    "ARCHIVE" -> "ZIP"
                    "DOCS" -> "DOC"
                    "OTHER" -> "LAIN"
                    else -> "FILE"
                }
                val emptyTitle = when {
                    categoryScanPending -> "Memindai file…"
                    managerQuickFilter == "AUDIO" -> "Audio tidak ditemukan"
                    managerQuickFilter == "PHOTO" -> "Photo tidak ditemukan"
                    managerQuickFilter == "VIDEO" -> "Video tidak ditemukan"
                    managerQuickFilter == "APK" -> "APK tidak ditemukan"
                    managerQuickFilter == "ARCHIVE" -> "Arsip tidak ditemukan"
                    managerQuickFilter == "DOCS" -> "Dokumen tidak ditemukan"
                    managerQuickFilter == "FILE" -> "File tidak ditemukan"
                    managerQuickFilter == "OTHER" -> "File lain tidak ditemukan"
                    else -> "Tidak ada file"
                }
                val emptyState = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(eshareDp(20), eshareDp(24), eshareDp(20), eshareDp(24))
                    layoutParams = LinearLayout.LayoutParams(-1, eshareDp(260))
                }
                emptyState.addView(eshareUiLabel(emptyIcon, 19f, Color.parseColor("#5FE3B8"), true).apply {
                    gravity = Gravity.CENTER
                    setPadding(eshareDp(13), eshareDp(9), eshareDp(13), eshareDp(9))
                    background = eshareRounded(Color.parseColor("#17251E"), 13, Color.parseColor("#315044"))
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = eshareDp(12) }
                    contentDescription = "Jenis file: " + (filterTitle ?: "semua")
                })
                emptyState.addView(eshareUiLabel(emptyTitle, 15f, Color.WHITE, true).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(7) }
                })
                emptyState.addView(eshareUiLabel(message, 11.5f, muted).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(14) }
                })
                if (!categoryScanPending && (managerQuickFilter != null || managerSearchQuery.isNotBlank())) {
                    emptyState.addView(eshareUiLabel("Reset filter", 11.5f, Color.parseColor("#04241A"), true).apply {
                        gravity = Gravity.CENTER
                        setPadding(eshareDp(18), eshareDp(10), eshareDp(18), eshareDp(10))
                        background = eshareRounded(accent, 14)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            managerQuickFilter = null
                            managerSearchQuery = ""
                            if (isManagerRoot() || managerDirectory.name == "Documents" || managerDirectory.name == "Download") {
                                managerDirectory = storageRoot
                            }
                            managerRangeAnchorIndex = -1
                            if (!sendSelectionMode) selectedManagerFiles.clear()
                            list.post { renderList() }
                        }
                    })
                }
                appendRenderItem("empty-state:${managerQuickFilter.orEmpty()}:${managerSearchQuery}", true) { emptyState }
            } else if (managerDisplayMode == 0) {
                normalEntries.forEachIndexed { index, file ->
                    appendRenderItem("list:${file.absolutePath}") { createRow(file, index, dimmed = false) }
                }
                if (hiddenEntries.isNotEmpty()) {
                    val hiddenHeader = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(eshareDp(8), eshareDp(12), eshareDp(8), eshareDp(8))
                        isClickable = true
                        isFocusable = true
                        layoutParams = LinearLayout.LayoutParams(-1, -2)
                        setOnClickListener {
                            managerHiddenExpanded = !managerHiddenExpanded
                            list.post { renderList() }
                        }
                    }
                    hiddenHeader.addView(eshareUiLabel(
                        "TERSEMBUNYI (${hiddenEntries.size})", 10f, muted, true
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    })
                    hiddenHeader.addView(ImageView(this@MainActivity).apply {
                        setImageResource(R.drawable.eshare_ic_chevron_right)
                        setColorFilter(muted)
                        rotation = if (managerHiddenExpanded) 270f else 90f
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20))
                        contentDescription = if (managerHiddenExpanded) "Ciutkan file tersembunyi" else "Tampilkan file tersembunyi"
                    })
                    appendRenderItem("hidden-header", true) { hiddenHeader }
                    if (managerHiddenExpanded) {
                        hiddenEntries.forEachIndexed { hiddenIndex, file ->
                            appendRenderItem("hidden-list:${file.absolutePath}") {
                                createRow(file, normalEntries.size + hiddenIndex, dimmed = true)
                            }
                        }
                    }
                }
            } else {
                val columns = if (managerDisplayMode == 2) 2 else 4
                val requestedThumbnailPx = eshareDp(if (columns == 2) 320 else 46).coerceIn(46, 512)
                val imageHeightDp = if (columns == 2) 48 else 46
                // Grid 2 media tiles need room for thumbnail, filename and metadata.
                // Keep a little spare height so the last text line is never clipped.
                fun createGridTile(file: File, index: Int, dimmed: Boolean): View {
                    val selected = selectedManagerFiles.contains(file)
                    val tileMargin = if (columns == 2) 6 else 5
                    val tileFrame = FrameLayout(this@MainActivity).apply {
                        clipChildren = false
                        background = eshareRounded(Color.TRANSPARENT, 13)
                        clipToPadding = false
                        // tileFrame adalah child langsung FrameLayout itemView holder,
                        // jadi FrameLayout.LayoutParams memang tepat di level ini.
                        // Tinggi cell mengikuti isi kartu; jangan paksa tinggi tetap.
                        layoutParams = FrameLayout.LayoutParams(-1, -2)
                        isClickable = true
                        // Listener klik dan long-press dipasang pada tileFrame di bawah,
                        // sehingga seluruh area cell termasuk margin punya aksi yang sama.
                    }
                    val tile = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = if (columns == 2) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
                        setPadding(eshareDp(5), eshareDp(if (columns == 2) 7 else 5), eshareDp(5), eshareDp(5))
                        alpha = if (dimmed) 0.55f else 1f
                        background = eshareRounded(
                            if (selected) Color.parseColor("#20382D") else Color.parseColor("#111C16"),
                            13, if (selected) accent else Color.parseColor("#26382F")
                        )
                        // Hit testing ditangani satu kali oleh tileFrame (parent).
                        isClickable = false
                        isFocusable = false
                        layoutParams = FrameLayout.LayoutParams(-1, -2).apply {
                            setMargins(eshareDp(tileMargin), eshareDp(tileMargin), eshareDp(tileMargin), eshareDp(tileMargin))
                        }
                    }
                    val visual = FrameLayout(this@MainActivity).apply {
                        background = eshareRounded(Color.parseColor("#17251E"), 11)
                        clipToOutline = true
                        layoutParams = if (columns == 2 && isManagerMediaFile(file)) {
                            LinearLayout.LayoutParams(-1, eshareDp(76)).apply { bottomMargin = eshareDp(4) }
                        } else {
                            LinearLayout.LayoutParams(eshareDp(imageHeightDp), eshareDp(imageHeightDp)).apply {
                                gravity = Gravity.CENTER_HORIZONTAL
                                bottomMargin = eshareDp(4)
                            }
                        }
                    }
                    if (isManagerMediaFile(file)) {
                        val thumbnail = ImageView(this@MainActivity).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            contentDescription = "Pratinjau ${file.name}"
                            tag = null
                            setBackgroundColor(Color.parseColor("#17251E"))
                        }
                        visual.addView(thumbnail, FrameLayout.LayoutParams(-1, -1))
                        loadManagerMediaThumbnail(file, thumbnail, requestedThumbnailPx)
                        if (isManagerVideoFile(file)) {
                            val play = ImageView(this@MainActivity).apply { setImageResource(android.R.drawable.ic_media_play); setColorFilter(Color.WHITE); contentDescription = "Video"; background = eshareRounded(Color.parseColor("#99000000"), 30); setPadding(eshareDp(5), eshareDp(5), eshareDp(5), eshareDp(5)) }
                            visual.addView(play, FrameLayout.LayoutParams(
                                eshareDp(if (columns == 2) 28 else 24),
                                eshareDp(if (columns == 2) 28 else 24),
                                Gravity.CENTER
                            ))
                            val durationLabel = eshareUiLabel("", 8.5f, Color.WHITE, true).apply {
                                gravity = Gravity.CENTER
                                visibility = View.GONE
                                setPadding(eshareDp(5), eshareDp(2), eshareDp(5), eshareDp(2))
                                background = eshareRounded(Color.parseColor("#CC000000"), 6)
                            }
                            visual.addView(durationLabel, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
                                setMargins(0, 0, eshareDp(5), eshareDp(5))
                            })
                            loadManagerVideoDuration(file, durationLabel)
                        }
                    } else {
                        val iconSize = if (columns == 2) 30 else 26
                        val iconView = if (file.isDirectory) {
                            createManagerFolderIcon(imageHeightDp)
                        } else {
                            createManagerFileIcon(file, iconSize)
                        }
                        val iconViewSize = if (file.isDirectory) imageHeightDp else iconSize
                        visual.addView(iconView, FrameLayout.LayoutParams(
                            eshareDp(iconViewSize), eshareDp(iconViewSize), Gravity.CENTER
                        ))
                    }
                    tile.addView(visual)
                    tile.addView(eshareUiLabel(file.name, if (columns == 2) 10.5f else 9f, Color.WHITE, true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        maxWidth = if (columns == 2) eshareDp(150) else eshareDp(90)
                        includeFontPadding = false
                        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                            topMargin = eshareDp(if (columns == 2) 4 else 0)
                        }
                    })
                    if (file.isDirectory) {
                        val stats = EShareFolderStats.cached(file.absolutePath)
                        if (stats == null) requestFolderStats(file)
                        val metaText = when {
                            stats == null -> "Menghitung…"
                            columns == 2 -> "${stats.first} item • ${eshareFormatBytes(stats.second)}"
                            else -> "${stats.first} item\n${eshareFormatBytes(stats.second)}"
                        }
                        tile.addView(eshareUiLabel(metaText, if (columns == 2) 8.2f else 8f, muted).apply {
                            gravity = Gravity.CENTER
                            maxLines = if (columns == 2) 1 else 2
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            tag = "folder-stats-${file.absolutePath}"
                            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                                topMargin = eshareDp(2)
                            }
                        })
                    } else {
                        tile.addView(eshareUiLabel(eshareFormatBytes(file.length()), 8f, muted).apply {
                            gravity = Gravity.CENTER
                            maxLines = 1
                        })
                    }
                    tileFrame.addView(tile)
                    val selectionBadge = FrameLayout(this@MainActivity).apply {
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(accent)
                        }
                        contentDescription = "Dipilih"
                        visibility = if (isManagerSelectionMode() && selected) View.VISIBLE else View.GONE
                        isClickable = false
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        elevation = eshareDp(3).toFloat()
                        addView(createSelectionIcon("check", Color.WHITE, 16), FrameLayout.LayoutParams(-1, -1))
                    }.also { badge ->
                        tileFrame.addView(badge, FrameLayout.LayoutParams(
                            eshareDp(23), eshareDp(23), Gravity.TOP or Gravity.END
                        ))
                    }
                    tileFrame.tag = FileManagerSelectionBinder {
                        val selectedNow = selectedManagerFiles.contains(file)
                        tileFrame.isSelected = selectedNow
                        tile.background = eshareRounded(
                            if (selectedNow) Color.parseColor("#20382D") else Color.parseColor("#111C16"),
                            13, if (selectedNow) accent else Color.parseColor("#26382F")
                        )
                        selectionBadge.visibility = if (isManagerSelectionMode() && selectedNow) View.VISIBLE else View.GONE
                    }
                    tileFrame.setOnClickListener {
                        if (file.isDirectory) {
                            // Samakan perilaku List: tap tetap membuka folder, tetapi
                            // folder yang sebelumnya dipilih dilepas agar tidak terkirim
                            // diam-diam saat pengguna berpindah direktori.
                            if (isManagerSelectionMode()) {
                                selectedManagerFiles.remove(file)
                                sendSelectionMode = true
                            }
                            navigateTo(file)
                        } else if (isManagerSelectionMode()) {
                            toggleManagerFileSelection(file)
                            // Jangan rebuild/rebind RecyclerView di tengah dispatch tap.
                            tileFrame.post { refreshManagerSelectionViews() }
                        } else {
                            openManagerFile(file)
                        }
                    }
                    // Samakan gesture List dan Grid: long-press native + swipe rentang.
                    FileManagerSwipeGesture.attach(
                        row = tileFrame,
                        accent = accent,
                        rowBackground = tileFrame.background,
                        touchSlop = android.view.ViewConfiguration.get(this@MainActivity).scaledTouchSlop,
                        swipeCommitDistance = eshareDp(52).toFloat(),
                        swipeVisualLimit = eshareDp(76).toFloat(),
                        isFileSelected = { selectedManagerFiles.contains(file) },
                        onSelectRange = { selectManagerRange(index, visibleEntries) },
                        onSelectionChanged = {
                            list.post {
                                (list.adapter as? FileManagerAdapter)?.refreshVisibleItems(list)
                            }
                        },
                        onLongPress = {
                            tileFrame.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                            managerRangeAnchorIndex = -1
                            // Long-press pertama memulai seleksi; berikutnya menambahkan item.
                            if (!isManagerSelectionMode()) selectedManagerFiles.clear()
                            selectedManagerFiles.add(file)
                            pendingSelectionActions = true
                            pendingSelectionRender = true
                        }
                    )
                    return tileFrame
                }

                normalEntries.forEachIndexed { index, file ->
                    appendRenderItem("grid:${file.absolutePath}") { createGridTile(file, index, dimmed = false) }
                }
                if (hiddenEntries.isNotEmpty()) {
                    val hiddenHeader = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(eshareDp(8), eshareDp(12), eshareDp(8), eshareDp(8))
                        isClickable = true
                        isFocusable = true
                        layoutParams = LinearLayout.LayoutParams(-1, -2)
                        setOnClickListener {
                            managerHiddenExpanded = !managerHiddenExpanded
                            list.post { renderList() }
                        }
                    }
                    hiddenHeader.addView(eshareUiLabel("TERSEMBUNYI (${hiddenEntries.size})", 10f, muted, true).apply {
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    })
                    hiddenHeader.addView(ImageView(this@MainActivity).apply {
                        setImageResource(R.drawable.eshare_ic_chevron_right)
                        setColorFilter(muted)
                        rotation = if (managerHiddenExpanded) 270f else 90f
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                        layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20))
                        contentDescription = if (managerHiddenExpanded) "Ciutkan file tersembunyi" else "Tampilkan file tersembunyi"
                    })
                    appendRenderItem("hidden-grid-header", true) { hiddenHeader }
                    if (managerHiddenExpanded) {
                        hiddenEntries.forEachIndexed { hiddenIndex, file ->
                            appendRenderItem("hidden-grid:${file.absolutePath}") {
                                createGridTile(file, normalEntries.size + hiddenIndex, dimmed = true)
                            }
                        }
                    }
                }
            }
            // Spacer nyata di akhir dataset: memastikan item terakhir dapat
            // digulir melewati batas viewport, termasuk pada Grid 2/4.
            // Full-span agar tidak hanya mengisi satu kolom pada mode grid.
            appendRenderItem("scroll-end-spacer", fullSpan = true) {
                View(this@MainActivity).apply {
                    layoutParams = FrameLayout.LayoutParams(-1, eshareDp(48))
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            }

            list.stopScroll()
            list.itemAnimator = null
            // Pertahankan recycled pool antar-refresh agar holder dapat dipakai ulang.
            (list.adapter as? FileManagerAdapter)?.submitItems(renderItems)
            list.requestLayout()
            if (managerScrollPosition > 0 || managerScrollAnchorKey != null) {
                // Apply the saved anchor once after the new adapter snapshot is laid out.
                // A second delayed restore can override a fresh user swipe/tap and make
                // the list appear to jump back to an earlier position.
                list.post {
                    if (!list.isAttachedToWindow) return@post
                    val anchorIndex = managerScrollAnchorKey?.toLongOrNull()?.let { id ->
                        renderItems.indexOfFirst { it.key == id }.takeIf { it >= 0 }
                    } ?: managerScrollPosition
                    if (anchorIndex in renderItems.indices) {
                        (list.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)
                            ?.scrollToPositionWithOffset(anchorIndex, managerScrollOffset)
                    }
                }
            }
        }

        // Mode dan filter kategori memperbarui dataset di RecyclerView yang sama,
        // tanpa melepas root, chip, dan daftar setiap kali pengguna berpindah tampilan.
        rerenderManagerContent = { renderList() }

        // Search bar memfilter list langsung saat mengetik, tanpa rebuild halaman.
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(eshareDp(12), eshareDp(2), eshareDp(6), eshareDp(2))
            background = eshareRounded(Color.parseColor("#0D1512"), 14, Color.parseColor("#2A3B33"))
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(46))
        }
        val searchInput = EditText(this).apply {
            hint = "Cari file atau folder"
            setHintTextColor(Color.parseColor("#63776D"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
        }
        if (managerSearchQuery.isNotBlank()) {
            searchInput.setText(managerSearchQuery)
            searchInput.setSelection(searchInput.text.length)
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim().orEmpty()
                if (query != managerSearchQuery) {
                    managerSearchQuery = query
                    renderList()
                }
            }
        })
        searchRow.addView(searchInput)
        searchRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_close)
            setColorFilter(muted)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            isClickable = true
            isFocusable = true
            contentDescription = "Hapus pencarian"
            layoutParams = LinearLayout.LayoutParams(eshareDp(36), eshareDp(36))
            setOnClickListener { searchInput.setText("") }
        })
        searchWrap.addView(searchRow)

        // File Manager harus tampil sebagai satu frame utuh. Jangan crossfade/slide
        // seluruh halaman saat render ulang: itu membuat row lama dan baru tampak
        // bersamaan ketika mode, kategori, atau status seleksi berubah.
        screenHost.animate().cancel()
        screenHost.clearAnimation()
        screenHost.layoutTransition = null
        fun disableTransitions(view: View) {
            view.animate().cancel()
            view.clearAnimation()
            view.alpha = 1f
            view.translationX = 0f
            view.translationY = 0f
            if (view is ViewGroup) {
                view.layoutTransition = null
                for (index in 0 until view.childCount) disableTransitions(view.getChildAt(index))
            }
        }
        disableTransitions(root)
        list.itemAnimator = null
        replaceScreen(root)
        // Minta ulang inset setelah root dan RecyclerView benar-benar terpasang
        // pada window; diagnostik juga membedakan callback belum terpanggil.
        root.post {
            if (root.isAttachedToWindow) {
                ViewCompat.requestApplyInsets(root)
                ViewCompat.requestApplyInsets(list)
                list.post {
                    fmRootHeightPx = root.height
                    fmListHeightPx = list.height
                    fmListBottomPx = list.bottom
                    fmRootTopPaddingPx = root.paddingTop
                    fmListBottomPaddingPx = list.paddingBottom
                    updateFmInsetDebugView()
                }
            }
        }
        if (!sendSelectionMode) {
            cachedFileManagerRoot = root
            cachedFileManagerDirectoryPath = managerDirectory.absolutePath
        }
        renderList()
        applyAppTypography(root)
        applyFileManagerTypography(root)
        if (managerSearchVisible && managerSearchQuery.isBlank()) {
            searchInput.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(
                searchInput,
                android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT
            )
        }
    }

    private fun selectManagerRange(index: Int, entries: List<File>) {
        if (managerRangeAnchorIndex < 0) {
            managerRangeAnchorIndex = index
            selectedManagerFiles.clear()
            selectedManagerFiles.add(entries[index])
        } else {
            val first = minOf(managerRangeAnchorIndex, index)
            val last = maxOf(managerRangeAnchorIndex, index)
            selectedManagerFiles.clear()
            for (position in first..last) selectedManagerFiles.add(entries[position])
            managerRangeAnchorIndex = -1
        }
    }

    private fun isManagerSelectionMode(): Boolean =
        sendSelectionMode || selectedPaths.isNotEmpty() || selectedManagerFiles.isNotEmpty()

    private fun disableManagerItemTransitions(view: View) {
        view.animate().cancel()
        view.clearAnimation()
        view.alpha = 1f
        view.translationX = 0f
        view.translationY = 0f
        view.setHasTransientState(false)
        if (view is ViewGroup) {
            view.layoutTransition = null
            for (index in 0 until view.childCount) {
                disableManagerItemTransitions(view.getChildAt(index))
            }
        }
    }

    private fun captureManagerScrollState() {
        if (!::screenHost.isInitialized) return
        val currentRoot = screenHost.getChildAt(0) as? ViewGroup ?: return
        val currentList = currentRoot.findViewWithTag<androidx.recyclerview.widget.RecyclerView>(
            "eshare-manager-list"
        ) ?: return
        val manager = currentList.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager ?: return
        val position = manager.findFirstVisibleItemPosition()
        if (position == androidx.recyclerview.widget.RecyclerView.NO_POSITION) return
        managerScrollPosition = position.coerceAtLeast(0)
        managerScrollOffset = manager.findViewByPosition(position)?.top ?: managerScrollOffset
        managerScrollAnchorKey = manager.findViewByPosition(position)?.tag as? String
            ?: managerScrollAnchorKey
    }

    /** Refresh selection visuals in-place without rebuilding the page or resetting scroll. */
    private fun refreshManagerSelectionViews() {
        if (!::screenHost.isInitialized) return
        val root = screenHost.getChildAt(0) as? ViewGroup ?: return
        root.findViewWithTag<View>("eshare-manager-selection-header")?.visibility =
            if (isManagerSelectionMode() && !managerContextSheetVisible) View.VISIBLE else View.GONE
        refreshManagerSelectionSummary()
        val list = root.findViewWithTag<androidx.recyclerview.widget.RecyclerView>("eshare-manager-list") ?: return
        (list.adapter as? FileManagerAdapter)?.refreshVisibleItems(list)
    }

    private fun refreshManagerSelectionSummary() {
        if (!::screenHost.isInitialized) return
        val selectedItems = selectedManagerFiles.filter { it.exists() }
        val selectedBytes = selectedItems.sumOf {
            if (it.isDirectory) EShareFolderStats.cachedSize(it.absolutePath)
            else it.length().coerceAtLeast(0L)
        }
        val selectedEntries = selectedItems.sumOf {
            if (it.isDirectory) (EShareFolderStats.cached(it.absolutePath)?.first ?: 0)
            else 1
        }
        screenHost.findViewWithTag<TextView>("eshare-manager-selection-title")?.text =
            "${selectedItems.size} dipilih"
        screenHost.findViewWithTag<TextView>("eshare-manager-selection-subtitle")?.text =
            if (selectedItems.isEmpty()) "Pilih file atau folder"
            else "${String.format(Locale.US, "%,d", selectedEntries).replace(',', '.')} item • ${eshareFormatBytes(selectedBytes)}"
        screenHost.findViewWithTag<TextView>("eshare-manager-send-footer-label")?.text =
            "Kirim (${selectedItems.size})"
        screenHost.findViewWithTag<View>("eshare-manager-send-footer")?.visibility =
            if (sendSelectionMode) View.VISIBLE else View.GONE
    }

    private fun toggleManagerFileSelection(file: File) {
        if (selectedManagerFiles.contains(file)) selectedManagerFiles.remove(file)
        else selectedManagerFiles.add(file)
    }

    private fun managerExtensionVisual(file: File): Pair<Int, String> {
        val ext = file.extension.lowercase(Locale.US)
        return when (ext) {
            "pdf" -> Color.parseColor("#F16D75") to "PDF"
            "doc", "docx", "odt", "rtf", "epub" -> Color.parseColor("#5B9CFF") to "W"
            "xls", "xlsx", "csv", "ods" -> Color.parseColor("#43C98B") to "X"
            "ppt", "pptx", "odp" -> Color.parseColor("#F39A53") to "P"
            "zip", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz", "lzma",
            "lz4", "cab", "img", "dmg", "war", "ear", "cpio", "iso" ->
                Color.parseColor("#F0CF63") to if (ext == "iso") "ISO" else "ZIP"
            "rar" -> Color.parseColor("#B99BFF") to "RAR"
            "apk", "aab", "apks", "xapk" -> Color.parseColor("#5FE3B8") to "APK"
            "mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "amr",
            "aiff", "aif", "mid", "midi", "wma", "3ga" -> Color.parseColor("#5FE3B8") to "AUDIO"
            "mp4", "m4v", "mkv", "mov", "3gp", "3g2", "webm", "avi", "wmv",
            "flv", "mpg", "mpeg", "m2v", "ts", "mts", "m2ts", "vob", "ogv", "asf" ->
                Color.parseColor("#E6A86B") to "VIDEO"
            "jpg", "jpeg", "jpe", "png", "webp", "gif", "bmp", "heic", "heif",
            "avif", "tif", "tiff", "dng", "raw", "cr2", "nef", "arw", "rw2",
            "orf", "pef", "srw", "jxl" -> Color.parseColor("#75B7E8") to "IMAGE"
            "kt", "xml", "html", "java", "jar", "json", "txt", "css", "js",
            "py", "c", "cpp", "h", "sh", "gradle", "properties", "md", "yaml",
            "yml", "sql" -> Color.parseColor("#5FE3B8") to when (ext) {
                "kt" -> "KT"
                "xml" -> "XML"
                "html" -> "HTML"
                "java" -> "JAVA"
                "jar" -> "JAR"
                "json" -> "{}"
                "txt" -> "TXT"
                else -> "</>"
            }
            else -> Color.parseColor("#A9C8B7") to ext.uppercase(Locale.US).take(4).ifBlank { "FILE" }
        }
    }

    private fun loadManagerApkIcon(file: File): android.graphics.drawable.Drawable? {
        if (!file.extension.equals("apk", true)) return null
        return try {
            val packageInfo = packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
            val appInfo = packageInfo.applicationInfo ?: return null
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
            packageManager.getApplicationIcon(appInfo)
        } catch (_: Exception) {
            null
        }
    }


    private fun selectionIndicatorBackground(selected: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (selected) setColor(Color.parseColor("#315B48"))
            else {
                setColor(Color.TRANSPARENT)
                setStroke(eshareDp(1), Color.parseColor("#3D5247"))
            }
        }

    // Ikon outline khusus mode seleksi, digambar dari path agar konsisten di semua versi Android.
    private fun createSelectionIcon(name: String, tint: Int, sizeDp: Int): ImageView {
        val icon = ImageView(this)
        icon.setImageDrawable(object : android.graphics.drawable.Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tint
                style = Paint.Style.STROKE
                strokeWidth = 2.1f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            override fun draw(canvas: Canvas) {
                val save = canvas.save()
                val b = bounds
                val scale = minOf(b.width(), b.height()) / 24f
                canvas.translate(b.left + (b.width() - 24f * scale) / 2f, b.top + (b.height() - 24f * scale) / 2f)
                canvas.scale(scale, scale)
                val p = Path()
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) { canvas.drawLine(x1, y1, x2, y2, paint) }
                fun circle(x: Float, y: Float, r: Float) { canvas.drawCircle(x, y, r, paint) }
                when (name) {
                    "close" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
                    "send" -> {
                        p.moveTo(21f, 3f); p.lineTo(3f, 10.5f); p.lineTo(10f, 13.5f)
                        p.lineTo(13f, 21f); p.close(); canvas.drawPath(p, paint); line(10f, 13.5f, 21f, 3f)
                    }
                    "share" -> { line(7f, 12f, 17f, 6f); line(7f, 12f, 17f, 18f); circle(5f, 12f, 2.3f); circle(19f, 5f, 2.3f); circle(19f, 19f, 2.3f) }
                    "copy" -> { canvas.drawRoundRect(android.graphics.RectF(8f, 4f, 20f, 17f), 1.5f, 1.5f, paint); canvas.drawRoundRect(android.graphics.RectF(4f, 8f, 16f, 21f), 1.5f, 1.5f, paint) }
                    "move" -> {
                        line(12f, 3f, 12f, 21f); line(3f, 12f, 21f, 12f)
                        line(12f, 3f, 9f, 6f); line(12f, 3f, 15f, 6f); line(12f, 21f, 9f, 18f); line(12f, 21f, 15f, 18f)
                        line(3f, 12f, 6f, 9f); line(3f, 12f, 6f, 15f); line(21f, 12f, 18f, 9f); line(21f, 12f, 18f, 15f)
                    }
                    "info" -> { circle(12f, 12f, 9.5f); circle(12f, 7.5f, 0.7f); line(12f, 11f, 12f, 17f) }
                    "archive" -> {
                        canvas.drawRoundRect(android.graphics.RectF(3f, 6f, 21f, 20f), 2f, 2f, paint)
                        line(3f, 10f, 21f, 10f); line(9f, 6f, 9f, 10f); line(15f, 6f, 15f, 10f)
                        line(10f, 14f, 14f, 14f)
                    }
                    "delete" -> {
                        line(4f, 6f, 20f, 6f); line(9f, 3.5f, 15f, 3.5f)
                        p.moveTo(6f, 7f); p.lineTo(7.2f, 21f); p.lineTo(16.8f, 21f); p.lineTo(18f, 7f); canvas.drawPath(p, paint)
                        line(10f, 10f, 10.5f, 18f); line(14f, 10f, 13.5f, 18f)
                    }
                    "check" -> { line(5f, 12.5f, 10f, 17f); line(10f, 17f, 20f, 6.5f) }
                }
                canvas.restoreToCount(save)
            }
            override fun setAlpha(alpha: Int) { paint.alpha = alpha }
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        })
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
        icon.layoutParams = LinearLayout.LayoutParams(eshareDp(sizeDp), eshareDp(sizeDp))
        icon.contentDescription = name
        return icon
    }

    // Folder icon matches the supplied HTML: amber filled tab/body with a soft amber tile.
    private fun createManagerFolderIcon(sizeDp: Int): FrameLayout {
        // Ukuran kanvas mengikuti grid: 54dp (Grid 2), 46dp (Grid 4),
        // dan 40dp untuk tampilan List.
        val tileSize = sizeDp
        val iconSize = when {
            sizeDp >= 52 -> 30
            sizeDp >= 46 -> 26
            else -> 23
        }
        val radius = if (sizeDp >= 46) 13 else 12
        val tile = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = eshareDp(radius).toFloat()
                setColor(Color.argb(26, 232, 180, 90))
                setStroke(eshareDp(1), Color.argb(41, 232, 180, 90))
            }
            contentDescription = "Ikon folder"
        }
        tile.addView(ImageView(this).apply {
            setImageResource(R.drawable.eshare_ic_folder_manager)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = null
        }, FrameLayout.LayoutParams(eshareDp(iconSize), eshareDp(iconSize), Gravity.CENTER))
        tile.layoutParams = LinearLayout.LayoutParams(eshareDp(tileSize), eshareDp(tileSize))
        return tile
    }

    private fun createManagerFileIcon(file: File, sizeDp: Int): FrameLayout {
        if (file.isDirectory) return createManagerFolderIcon(sizeDp)
        val (tint, glyph) = managerExtensionVisual(file)
        val alphaBackground = Color.argb(38, Color.red(tint), Color.green(tint), Color.blue(tint))
        return FrameLayout(this).apply {
            background = eshareRounded(alphaBackground, 11)
            val apkIcon = loadManagerApkIcon(file)
            val paper = ImageView(this@MainActivity).apply {
                if (apkIcon != null) {
                    setImageDrawable(apkIcon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(eshareDp(5), eshareDp(5), eshareDp(5), eshareDp(5))
                } else {
                    setImageResource(R.drawable.eshare_ic_file_paper)
                    imageTintList = ColorStateList.valueOf(tint)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(eshareDp(2), eshareDp(2), eshareDp(2), eshareDp(2))
                }
            }
            addView(paper, FrameLayout.LayoutParams(-1, -1))
            if (apkIcon == null) {
                addView(eshareUiLabel(glyph, if (glyph.length > 3) 7.5f else 9.5f, tint, true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    includeFontPadding = false
                    setShadowLayer(2f, 0f, 1f, Color.parseColor("#66000000"))
                }, FrameLayout.LayoutParams(-1, -1))
            }
            contentDescription = "Ikon ${file.extension.uppercase(Locale.US)}"
        }
    }

    private fun isManagerVideoFile(file: File): Boolean = file.extension.lowercase(Locale.US) in setOf(
        "mp4", "m4v", "mkv", "mov", "3gp", "3g2", "webm", "avi", "wmv", "flv",
        "mpg", "mpeg", "m2v", "ts", "mts", "m2ts", "vob", "ogv", "asf"
    )

    private fun isManagerImageFile(file: File): Boolean = file.extension.lowercase(Locale.US) in setOf(
        "jpg", "jpeg", "jpe", "png", "webp", "gif", "bmp", "heic", "heif", "avif",
        "tif", "tiff", "dng", "raw", "cr2", "nef", "arw", "rw2", "orf", "pef", "srw", "jxl"
    )

    private fun isManagerMediaFile(file: File): Boolean =
        isManagerVideoFile(file) || isManagerImageFile(file)

    private fun managerMediaStoreUri(file: File, video: Boolean): Uri? {
        val cacheKey = "${if (video) "video" else "image"}:${file.absolutePath}:${file.lastModified()}"
        managerMediaUriCache[cacheKey]?.let { return it }
        if (managerMediaUriMisses.contains(cacheKey)) return null
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = try {
            contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DATA}=?",
                arrayOf(file.absolutePath),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    android.content.ContentUris.withAppendedId(collection, cursor.getLong(0))
                } else null
            }
        } catch (_: Exception) {
            null
        }
        if (uri != null) managerMediaUriCache[cacheKey] = uri
        else managerMediaUriMisses.add(cacheKey)
        return uri
    }

    private fun loadManagerMediaThumbnail(file: File, target: ImageView, requestedSizePx: Int) {
        val cacheKey = "${file.absolutePath}:${file.length()}:${file.lastModified()}:$requestedSizePx"
        target.tag = cacheKey
        val cached = synchronized(managerThumbnailCache) { managerThumbnailCache[cacheKey] }
        if (cached != null) {
            managerImageLoader.enqueue(
                ImageRequest.Builder(this).data(cached).memoryCacheKey(cacheKey)
                    .allowHardware(false).target(target).build()
            )
            return
        }
        managerThumbnailExecutor.execute {
            val bitmap = try {
                val uri = managerMediaStoreUri(file, isManagerVideoFile(file))
                if (uri != null) contentResolver.loadThumbnail(
                    uri, android.util.Size(requestedSizePx, requestedSizePx), null
                ) else null
            } catch (_: Exception) {
                null
            }
            if (bitmap != null) {
                synchronized(managerThumbnailCache) { managerThumbnailCache[cacheKey] = bitmap }
                runOnUiThread {
                    if (target.tag == cacheKey && !isFinishing) {
                        managerImageLoader.enqueue(
                            ImageRequest.Builder(this).data(bitmap).memoryCacheKey(cacheKey)
                                .allowHardware(false).target(target).build()
                        )
                    }
                }
            }
        }    }

    private fun managerVideoDuration(file: File): String {
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        managerVideoDurationCache[cacheKey]?.let { return it }
        val uri = managerMediaStoreUri(file, true) ?: run {
            managerVideoDurationCache[cacheKey] = ""
            return ""
        }
        val duration = try {
            contentResolver.query(uri, arrayOf(MediaStore.Video.Media.DURATION), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) ""
                else {
                    val seconds = (cursor.getLong(0) / 1000L).coerceAtLeast(0L)
                    String.format(Locale.US, "%d:%02d", seconds / 60L, seconds % 60L)
                }
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
        managerVideoDurationCache[cacheKey] = duration
        return duration
    }

    private fun loadManagerVideoDuration(file: File, target: TextView) {
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        target.tag = cacheKey
        val cached = managerVideoDurationCache[cacheKey]
        if (cached != null) {
            if (cached.isNotBlank()) {
                target.text = cached
                target.visibility = View.VISIBLE
            }
            return
        }
        managerThumbnailExecutor.execute {
            val duration = managerVideoDuration(file)
            runOnUiThread {
                if (target.tag == cacheKey && !isFinishing && duration.isNotBlank()) {
                    target.text = duration
                    target.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun showExtendedTextViewer(file: File, content: String) {
        val text = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(eshareDp(16), eshareDp(14), eshareDp(16), eshareDp(14))
            setText(content)
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply { addView(text); setBackgroundColor(Color.parseColor("#0D1713")) }
        AlertDialog.Builder(this).setTitle(file.name).setView(scroll).setPositiveButton("TUTUP", null).show()
    }

    private fun showOfficeViewer(file: File) {
        try { showExtendedTextViewer(file, EShareExtendedFormats.readOffice(file)) }
        catch (error: Exception) { setStatus("Dokumen Office tidak dapat dibaca: ${error.message}"); openManagerFileExternally(file) }
    }

    private fun showEpubViewer(file: File) {
        try { showExtendedTextViewer(file, EShareExtendedFormats.readEpub(file)) }
        catch (error: Exception) { setStatus("Buku EPUB tidak dapat dibaca: ${error.message}"); openManagerFileExternally(file) }
    }

    private fun showPackageInspector(file: File) {
        try {
            val details = EShareExtendedFormats.inspectPackage(file)
            AlertDialog.Builder(this).setTitle("Paket aplikasi").setMessage(details)
                .setPositiveButton("BUKA INSTALLER") { _, _ -> openManagerFileExternally(file) }
                .setNegativeButton("TUTUP", null).show()
        } catch (error: Exception) { setStatus("Paket aplikasi tidak dapat diperiksa: ${error.message}"); openManagerFileExternally(file) }
    }

    private fun showTarContents(file: File) {
        try {
            val listing = EShareExtendedFormats.readTarListing(file)
            val content = TextView(this).apply {
                text = listing
                textSize = 12f
                setTextColor(Color.parseColor("#DCEAE1"))
                setPadding(eshareDp(12), eshareDp(10), eshareDp(12), eshareDp(10))
                typeface = Typeface.create("monospace", Typeface.NORMAL)
                setTextIsSelectable(true)
            }
            val scroll = ScrollView(this).apply {
                addView(content, ViewGroup.LayoutParams(-1, -2))
                setBackgroundColor(Color.parseColor("#0A120E"))
            }
            val dialog = AlertDialog.Builder(this)
                .setTitle("Isi arsip • " + file.name)
                .setView(scroll)
                .setPositiveButton("Tutup", null)
                .create()
            dialog.show()
            val metrics = resources.displayMetrics
            val dialogWidth = minOf((metrics.widthPixels * 0.88f).toInt(), eshareDp(420))
            val dialogHeight = minOf((metrics.heightPixels * 0.62f).toInt(), eshareDp(560))
            dialog.window?.setLayout(dialogWidth, dialogHeight)
        } catch (error: Exception) {
            setStatus("Arsip TAR tidak dapat dibaca: " + error.message)
        }
    }

    private fun showArchiveCompatibility(file: File) {
        AlertDialog.Builder(this).setTitle("Arsip ${file.extension.uppercase(Locale.US)}")
            .setMessage("Arsip terdeteksi. Pembacaan RAR/7Z belum tersedia di viewer internal agar ukuran APK tetap ringan. Buka dengan aplikasi arsip yang terpasang.")
            .setPositiveButton("BUKA DENGAN") { _, _ -> openManagerFileExternally(file) }
            .setNegativeButton("TUTUP", null).show()
    }

    private fun showModernImageViewer(file: File) {
        if (Build.VERSION.SDK_INT < 28) { openManagerFileExternally(file); return }
        try {
            val bitmap = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(file)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val scale = minOf(1f, 1800f / maxOf(width, height).coerceAtLeast(1))
                if (scale < 1f) decoder.setTargetSize((width * scale).toInt(), (height * scale).toInt())
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val image = ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK) }
            val dialog = AlertDialog.Builder(this).setTitle(file.name).setView(image).setPositiveButton("TUTUP", null).create()
            dialog.setOnDismissListener { image.setImageDrawable(null); bitmap.recycle() }
            dialog.show()
            dialog.window?.setLayout(-1, eshareDp(440))
        } catch (error: Exception) { setStatus("Format gambar belum didukung perangkat. Membuka aplikasi lain…"); openManagerFileExternally(file) }
    }

    private fun openManagerFile(file: File) {
        if (!file.isFile || !file.canRead()) {
            setStatus("File tidak dapat dibuka.")
            return
        }
        val lowerName = file.name.lowercase(Locale.US)
        if (lowerName.endsWith(".tar") || lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz")) {
            showTarContents(file)
            return
        }
        when (file.extension.lowercase(Locale.US)) {
            "apk" -> {
                // Menu APK tampil sendiri; jangan gandakan dengan selection action bar.
                selectedManagerFiles.clear()
                selectedManagerFiles.add(file)
                managerRangeAnchorIndex = -1
                managerContextSheetVisible = true
                showFileManager()
                showManagerSelectionActions()
            }
            "zip" -> showZipContents(file)
            "rar", "7z" -> showArchiveCompatibility(file)
            "pdf" -> showPdfViewer(file)
            "docx", "xlsx", "pptx" -> showOfficeViewer(file)
            "doc", "xls", "ppt" -> openManagerFileExternally(file)
            "epub" -> showEpubViewer(file)
            "aab", "apks", "xapk" -> showPackageInspector(file)
            "heic", "heif", "avif", "tif", "tiff" -> showModernImageViewer(file)
            "jpg", "jpeg", "jpe", "png", "webp", "gif", "bmp" -> showImageViewer(file)
            "mp4", "m4v", "mkv", "mov", "3gp", "3g2", "webm", "avi", "wmv", "flv",
            "mpg", "mpeg", "m2v", "ts", "mts", "m2ts", "vob", "ogv", "asf" -> showVideoViewer(file)
            "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "aiff", "aif",
            "amr", "3ga", "mid", "midi", "mka" -> showAudioViewer(file)
            else -> if (isManagerTextFile(file)) showTextFileViewer(file) else openManagerFileExternally(file)
        }
    }

    private fun openManagerFileExternally(file: File) {
        try {
            val mime = java.net.URLConnection.guessContentTypeFromName(file.name) ?: "*/*"
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Buka file dengan"))
        } catch (e: Exception) {
            setStatus("Tidak ada aplikasi untuk membuka file ini: ${e.message}")
        }
    }

    private fun buildPreviewActions(file: File, onDeleted: () -> Unit, onClose: (() -> Unit)? = null): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(14), eshareDp(12), eshareDp(14), eshareDp(8))
            background = eshareRounded(Color.parseColor("#0B1510"), 16)
        }
        val sizeText = eshareFormatBytes(file.length())
        val modifiedText = java.text.SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault()).format(java.util.Date(file.lastModified()))
        panel.addView(eshareUiLabel("$sizeText  •  $modifiedText", 10f, Color.parseColor("#8FA69B")).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(12) }
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun action(label: String, color: Int, click: () -> Unit) {
            actions.addView(eshareUiLabel(label, 10.5f, color, true).apply {
                gravity = Gravity.CENTER; setPadding(eshareDp(8), eshareDp(10), eshareDp(8), eshareDp(10))
                background = eshareRounded(Color.parseColor("#17251E"), 11, Color.parseColor("#315044"))
                isClickable = true; isFocusable = true
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = eshareDp(5) }
                setOnClickListener { click() }
            })
        }
        action("Bagikan", Color.parseColor("#5FE3B8")) {
            try {
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT)) ?: "*/*"
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Bagikan file"))
            } catch (error: Exception) { setStatus("Gagal membagikan file: ${error.message}") }
        }
        if (onClose != null) {
            action("Tutup", Color.WHITE, onClose)
        } else {
            action("Buka dengan", Color.WHITE) {
                try {
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT)) ?: "*/*"
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "Buka dengan"))
                } catch (error: Exception) { setStatus("Tidak ada aplikasi yang bisa membuka file ini: ${error.message}") }
            }
        }
        action("Hapus", Color.parseColor("#FF8F8F")) {
            AlertDialog.Builder(this).setTitle("Hapus file?").setMessage("File \"${file.name}\" akan dihapus dari perangkat.")
                .setNegativeButton("Batal", null).setPositiveButton("Hapus") { _, _ -> startManagerDelete(listOf(file), onComplete = onDeleted) }.show()
        }
        panel.addView(actions)
        return panel
    }
    private fun showImageViewer(file: File) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Format gambar tidak didukung")
            var sample = 1
            while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 1800) sample *= 2
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample.coerceAtLeast(1)
                inPreferredConfig = Bitmap.Config.RGB_565
            }) ?: throw IOException("Format gambar tidak didukung")
            var zoomScale = 1f
            val image = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                setBackgroundColor(Color.BLACK)
                layoutParams = FrameLayout.LayoutParams(-1, -1)
            }
            val zoomDetector = android.view.ScaleGestureDetector(
                this,
                object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                        zoomScale = (zoomScale * detector.scaleFactor).coerceIn(1f, 5f)
                        image.scaleX = zoomScale
                        image.scaleY = zoomScale
                        return true
                    }
                }
            )
            image.setOnTouchListener { _, event ->
                zoomDetector.onTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_UP && zoomScale < 1.02f) {
                    zoomScale = 1f
                    image.scaleX = 1f
                    image.scaleY = 1f
                }
                true
            }
            val previousSystemUiVisibility = window.decorView.systemUiVisibility
            var closed = false
            fun closePreview() {
                if (closed) return
                closed = true
                standalonePreviewBackAction = null
                image.setImageDrawable(null)
                if (!bitmap.isRecycled) bitmap.recycle()
                window.decorView.systemUiVisibility = previousSystemUiVisibility
                showFileManager()
            }
            val frame = FrameLayout(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(image, FrameLayout.LayoutParams(-1, -1))
            }
            val previewRoot = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 0)
                setBackgroundColor(Color.BLACK)
                tag = "eshare-media-preview"
            }
            previewRoot.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
            previewRoot.addView(buildPreviewActions(file, {
                closePreview()
                setStatus("File dihapus.")
            }, ::closePreview))
            standalonePreviewBackAction = ::closePreview
            replaceScreen(previewRoot, animate = false)
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        } catch (e: Exception) {
            setStatus("Gagal menampilkan gambar: ${e.message}")
        }
    }

    private fun showVideoViewer(file: File) {
        try {
            fun formatTime(milliseconds: Int): String {
                val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
                return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
            }
            val video = VideoView(this)
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            video.setVideoURI(uri)
            val frame = FrameLayout(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            }
            val controlBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(12), eshareDp(8), eshareDp(12), eshareDp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E6101915"))
                    cornerRadius = eshareDp(14).toFloat()
                }
                isClickable = true
                isFocusable = true
                layoutParams = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                    setMargins(eshareDp(10), 0, eshareDp(10), eshareDp(10))
                }
            }
            val playPause = ImageView(this).apply {
                setImageResource(android.R.drawable.ic_media_pause)
                setColorFilter(Color.parseColor("#5FE3B8"))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                layoutParams = LinearLayout.LayoutParams(eshareDp(34), eshareDp(34))
                contentDescription = "Putar atau jeda"
                setOnClickListener {
                    if (video.isPlaying) video.pause() else video.start()
                    setImageResource(if (video.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
                }
            }
            val seek = SeekBar(this).apply {
                max = 1000
                progressTintList = ColorStateList.valueOf(Color.parseColor("#1ED39A"))
                thumbTintList = ColorStateList.valueOf(Color.parseColor("#5FE3B8"))
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#52645A"))
                layoutParams = LinearLayout.LayoutParams(0, eshareDp(30), 1f).apply {
                    marginStart = eshareDp(8)
                    marginEnd = eshareDp(8)
                }
            }
            val time = TextView(this).apply {
                text = "0:00 / 0:00"
                textSize = 10.5f
                setTextColor(Color.WHITE)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                includeFontPadding = false
            }
            val fullscreen = TextView(this).apply {
                text = "⛶"
                textSize = 25f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                contentDescription = "Putar dalam layar penuh landscape"
                isFocusable = true
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(eshareDp(38), eshareDp(38)).apply {
                    marginStart = eshareDp(6)
                }
            }
            val previousOrientation = requestedOrientation
            val previousSystemUiVisibility = window.decorView.systemUiVisibility
            var landscapeFullscreen = false
            var videoPrepared = false
            var closed = false
            val handler = Handler(Looper.getMainLooper())
            val hideControls = Runnable { controlBar.visibility = View.GONE }
            val updateProgress = object : Runnable {
                override fun run() {
                    if (closed || !videoPrepared) return
                    val duration = video.duration.coerceAtLeast(0)
                    val position = video.currentPosition.coerceAtLeast(0)
                    if (!seek.isPressed && duration > 0) {
                        seek.progress = ((position.toLong() * 1000L) / duration).toInt().coerceIn(0, 1000)
                    }
                    time.text = "${formatTime(position)} / ${formatTime(duration)}"
                    handler.postDelayed(this, 250L)
                }
            }
            fun revealControls() {
                controlBar.visibility = View.VISIBLE
                handler.removeCallbacks(hideControls)
                handler.postDelayed(hideControls, 3000L)
                handler.removeCallbacks(updateProgress)
                if (videoPrepared) handler.post(updateProgress)
            }
            fun closePreview() {
                if (closed) return
                closed = true
                standalonePreviewBackAction = null
                handler.removeCallbacks(hideControls)
                handler.removeCallbacks(updateProgress)
                runCatching { video.stopPlayback() }
                requestedOrientation = previousOrientation
                window.decorView.systemUiVisibility = previousSystemUiVisibility
                showFileManager()
            }
            controlBar.addView(playPause)
            controlBar.addView(seek)
            controlBar.addView(time)
            controlBar.addView(fullscreen)
            frame.addView(controlBar)
            fullscreen.setOnClickListener {
                landscapeFullscreen = !landscapeFullscreen
                requestedOrientation = if (landscapeFullscreen) {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else previousOrientation
                fullscreen.contentDescription = if (landscapeFullscreen) "Kembali ke mode portrait" else "Putar dalam layar penuh landscape"
                revealControls()
            }
            frame.setOnClickListener { revealControls() }
            video.setOnClickListener { revealControls() }
            controlBar.setOnClickListener { /* Pertahankan sentuhan di area kontrol. */ }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val duration = video.duration.coerceAtLeast(0)
                        time.text = "${formatTime((duration.toLong() * progress / 1000L).toInt())} / ${formatTime(duration)}"
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) { handler.removeCallbacks(hideControls) }
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    val duration = video.duration.coerceAtLeast(0)
                    if (videoPrepared && duration > 0) {
                        val target = (duration.toLong() * (bar?.progress ?: 0).coerceIn(0, 1000) / 1000L).toInt()
                        video.seekTo(target.coerceIn(0, duration))
                        time.text = "${formatTime(target)} / ${formatTime(duration)}"
                    }
                    revealControls()
                }
            })
            val previewRoot = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, 0)
                setBackgroundColor(Color.BLACK)
                tag = "eshare-media-preview"
            }
            previewRoot.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
            previewRoot.addView(buildPreviewActions(file, {
                closePreview()
                setStatus("File dihapus.")
            }, ::closePreview))
            standalonePreviewBackAction = ::closePreview
            replaceScreen(previewRoot, animate = false)
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
            video.setOnPreparedListener { player ->
                if (closed) return@setOnPreparedListener
                player.isLooping = false
                videoPrepared = true
                seek.max = 1000
                time.text = "0:00 / ${formatTime(player.duration)}"
                video.start()
                playPause.setImageResource(android.R.drawable.ic_media_pause)
                revealControls()
                handler.removeCallbacks(updateProgress)
                handler.post(updateProgress)
            }
            video.setOnCompletionListener {
                playPause.setImageResource(android.R.drawable.ic_media_play)
                revealControls()
            }
        } catch (e: Exception) {
            standalonePreviewBackAction = null
            setStatus("Gagal memutar video: ${e.message}")
        }
    }

    private fun showAudioViewer(file: File) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(eshareDp(22), eshareDp(20), eshareDp(22), eshareDp(12))
            background = eshareRounded(Color.parseColor("#0D1713"), 18)
        }
        panel.addView(ImageView(this).apply { setImageResource(android.R.drawable.ic_media_play); setColorFilter(Color.parseColor("#5FE3B8")); contentDescription = "Pemutar audio"; layoutParams = LinearLayout.LayoutParams(eshareDp(42), eshareDp(42)) })
        panel.addView(eshareUiLabel(file.name, 13f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(10) }
        })
        val timeLabel = eshareUiLabel("00:00 / --:--", 11f, Color.parseColor("#9BB1A5"))
        panel.addView(timeLabel)
        val seek = SeekBar(this).apply { max = 1000; isEnabled = false }
        panel.addView(seek, LinearLayout.LayoutParams(-1, -2))
        val play = TextView(this).apply { text = "Putar"; textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.parseColor("#05251A")); setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_media_play, 0, 0, 0); compoundDrawablePadding = eshareDp(8); setPadding(eshareDp(22), eshareDp(11), eshareDp(22), eshareDp(11)); background = eshareRounded(Color.parseColor("#2BD8A6"), 13); layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(10) } }
        panel.addView(play)
        val dialog = AlertDialog.Builder(this).setTitle("Pemutar audio")
            .setView(panel).setNegativeButton("Minimalkan", null)
            .setPositiveButton("Tutup", null).create()
        var player: MediaPlayer? = null
        var audioPrepared = false
        val handler = Handler(Looper.getMainLooper())
        val updater = object : Runnable {
            override fun run() {
                val current = player ?: return
                if (!audioPrepared) return
                val duration = current.duration.coerceAtLeast(1)
                val position = current.currentPosition.coerceIn(0, duration)
                if (!seek.isPressed) seek.progress = position
                timeLabel.text = "${android.text.format.DateUtils.formatElapsedTime((position / 1000).toLong())} / ${android.text.format.DateUtils.formatElapsedTime((duration / 1000).toLong())}"
                handler.postDelayed(this, 250L)
            }
        }
        play.setOnClickListener {
            val current = player
            if (current == null) {
                try {
                    player = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        setOnPreparedListener { media ->
                            audioPrepared = true
                            seek.isEnabled = true
                            seek.max = media.duration.coerceAtLeast(1)
                            media.start()
                            play.text = "Jeda"; play.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_media_pause, 0, 0, 0)
                            timeLabel.text = "0:00 / ${android.text.format.DateUtils.formatElapsedTime((media.duration / 1000).toLong())}"
                            handler.removeCallbacks(updater)
                            handler.post(updater)
                        }
                        setOnCompletionListener {
                            play.text = "Putar"
                            play.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_media_play, 0, 0, 0)
                            seek.progress = 0
                            timeLabel.text = "0:00 / ${android.text.format.DateUtils.formatElapsedTime((it.duration / 1000).toLong())}"
                        }
                        setOnErrorListener { _, _, _ -> setStatus("Format audio tidak didukung."); true }
                        prepareAsync()
                    }
                    play.text = "Memuat…"
                } catch (e: Exception) { setStatus("Gagal membuka audio: ${e.message}") }
            } else if (current.isPlaying) {
                current.pause()
                play.text = "Lanjutkan"; play.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_media_play, 0, 0, 0)
            } else {
                current.start()
                play.text = "Jeda"; play.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_media_pause, 0, 0, 0)
                handler.post(updater)
            }
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && audioPrepared) {
                    val duration = player?.duration ?: 0
                    timeLabel.text = "${android.text.format.DateUtils.formatElapsedTime((progress / 1000).toLong())} / ${android.text.format.DateUtils.formatElapsedTime((duration / 1000).toLong())}"
                }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {
                handler.removeCallbacks(updater)
            }
            override fun onStopTrackingTouch(bar: SeekBar?) {
                val current = player
                if (audioPrepared && current != null) {
                    val target = (bar?.progress ?: 0).coerceIn(0, current.duration.coerceAtLeast(0))
                    current.seekTo(target)
                    timeLabel.text = "${android.text.format.DateUtils.formatElapsedTime((target / 1000).toLong())} / ${android.text.format.DateUtils.formatElapsedTime((current.duration / 1000).toLong())}"
                }
                handler.removeCallbacks(updater)
                if (audioPrepared) handler.post(updater)
            }
        })
        var minimized = false
        var miniPlayer: LinearLayout? = null
        fun removeMiniPlayer() {
            (miniPlayer?.parent as? ViewGroup)?.removeView(miniPlayer)
            miniPlayer = null
        }
        fun reopenPlayer() {
            removeMiniPlayer()
            minimized = false
            dialog.show()
            dialog.window?.setLayout(
                (resources.displayMetrics.widthPixels * 0.92f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
        }
        fun minimizePlayer() {
            if (minimized) return
            minimized = true
            dialog.hide()
            val mini = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(eshareDp(14), eshareDp(9), eshareDp(13), eshareDp(9))
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#173C2B"), Color.parseColor("#10251B"))
                ).apply {
                    cornerRadius = eshareDp(24).toFloat()
                    setStroke(eshareDp(1), Color.parseColor("#5575DDB0"))
                }
                elevation = eshareDp(16).toFloat()
                isClickable = true
                isFocusable = true
                contentDescription = "Pemutar audio mini. Sentuh untuk membuka, geser untuk memindahkan."
                minimumHeight = eshareDp(46)
            }
            mini.addView(ImageView(this).apply {
                setImageResource(if (player?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
                setColorFilter(Color.parseColor("#5FE3B8"))
                contentDescription = "Status pemutaran"
                layoutParams = LinearLayout.LayoutParams(eshareDp(21), eshareDp(21)).apply {
                    marginEnd = eshareDp(9)
                }
            })
            mini.addView(eshareUiLabel(file.name, 11f, Color.WHITE, true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginEnd = eshareDp(12)
                }
                maxWidth = (resources.displayMetrics.widthPixels * 0.48f).toInt()
            })
            mini.addView(eshareUiLabel("BUKA", 9f, Color.parseColor("#5FE3B8"), true).apply {
                setPadding(eshareDp(10), eshareDp(6), eshareDp(2), eshareDp(6))
            })

            val decor = window.decorView as? ViewGroup
            if (decor != null) {
                val params = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT).apply {
                    topMargin = (ViewCompat.getRootWindowInsets(decor)
                        ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: eshareDp(28)) + eshareDp(8)
                }
                mini.setOnClickListener { reopenPlayer() }
                mini.setOnTouchListener { view, event ->
                    val lp = view.layoutParams as? FrameLayout.LayoutParams
                        ?: return@setOnTouchListener false
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            view.tag = floatArrayOf(
                                event.rawX, event.rawY, lp.leftMargin.toFloat(), lp.topMargin.toFloat()
                            )
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val state = view.tag as? FloatArray
                                ?: return@setOnTouchListener true
                            val dx = event.rawX - state[0]
                            val dy = event.rawY - state[1]
                            val minX = eshareDp(6)
                            val maxX = (decor.width - view.width - eshareDp(6)).coerceAtLeast(minX)
                            val statusTop = (ViewCompat.getRootWindowInsets(decor)
                                ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: eshareDp(28)) + eshareDp(4)
                            val navBottom = ViewCompat.getRootWindowInsets(decor)
                                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: eshareDp(8)
                            val maxY = (decor.height - view.height - navBottom - eshareDp(8)).coerceAtLeast(statusTop)
                            lp.leftMargin = (state[2] + dx).toInt().coerceIn(minX, maxX)
                            lp.topMargin = (state[3] + dy).toInt().coerceIn(statusTop, maxY)
                            view.layoutParams = lp
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val state = view.tag as? FloatArray
                            view.tag = null
                            if (state != null) {
                                val moved = kotlin.math.hypot(
                                    (event.rawX - state[0]).toDouble(),
                                    (event.rawY - state[1]).toDouble()
                                ) > android.view.ViewConfiguration.get(this).scaledTouchSlop
                                if (!moved) view.performClick()
                            }
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            view.tag = null
                            true
                        }
                        else -> true
                    }
                }
                decor.addView(mini, params)
                miniPlayer = mini
                mini.post {
                    if (mini.parent == decor) {
                        val lp = mini.layoutParams as FrameLayout.LayoutParams
                        lp.leftMargin = ((decor.width - mini.width) / 2).coerceAtLeast(eshareDp(6))
                        mini.layoutParams = lp
                    }
                }
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener { minimizePlayer() }
        }
        dialog.setOnDismissListener {
            removeMiniPlayer()
            handler.removeCallbacksAndMessages(null)
            try { player?.stop() } catch (_: Exception) {}
            player?.release()
            player = null
        }
        dialog.show()
    }

    private fun showPdfViewer(file: File) {
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            if (file.length() > 120L * 1024L * 1024L) {
                setStatus("PDF terlalu besar untuk pratinjau internal.")
                return
            }
            descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(descriptor)
            val pageCount = renderer.pageCount
            val pageColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(eshareDp(8), eshareDp(8), eshareDp(8), eshareDp(8))
                background = eshareRounded(Color.parseColor("#18211D"), 12)
            }
            val maxPages = minOf(pageCount, 30)
            for (index in 0 until maxPages) {
                val page = renderer.openPage(index)
                try {
                    val width = 800
                    val height = (width.toFloat() * page.height / page.width).toInt().coerceAtMost(1200)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageColumn.addView(ImageView(this).apply {
                        setImageBitmap(bitmap)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        background = eshareRounded(Color.WHITE, 3)
                        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(12) }
                    })
                } finally { page.close() }
            }
            val scroll = ScrollView(this).apply { addView(pageColumn) }
            val dialog = AlertDialog.Builder(this)
                .setTitle("${file.name} • $pageCount halaman")
                .setView(scroll).setPositiveButton("Tutup", null).create()
            renderer.close()
            renderer = null
            descriptor.close()
            descriptor = null
            dialog.show()
            dialog.window?.setLayout(-1, (resources.displayMetrics.heightPixels * 0.82f).toInt())
            if (pageCount > maxPages) setStatus("Menampilkan $maxPages dari $pageCount halaman pertama.")
        } catch (e: Exception) {
            try { renderer?.close() } catch (_: Exception) {}
            try { descriptor?.close() } catch (_: Exception) {}
            setStatus("PDF tidak dapat dibuka: ${e.message}")
        }
    }

    private fun showApkContents(file: File) {
        try {
            val zip = ZipFile(file)
            val allEntries = mutableListOf<java.util.zip.ZipEntry>()
            val enumeration = zip.entries()
            while (enumeration.hasMoreElements()) allEntries += enumeration.nextElement()
            zip.close()

            fun openFolder(folder: String) {
                val prefix = if (folder.isEmpty()) "" else "$folder/"
                val children = linkedMapOf<String, java.util.zip.ZipEntry?>()
                allEntries.forEach { entry ->
                    val name = entry.name
                    if (!name.startsWith(prefix) || name == prefix) return@forEach
                    val remainder = name.removePrefix(prefix)
                    val childName = remainder.substringBefore("/")
                    if (childName.isBlank()) return@forEach
                    val isFolder = remainder.contains("/") || entry.isDirectory
                    val key = if (isFolder) "$childName/" else childName
                    if (!children.containsKey(key) || children[key] == null) {
                        children[key] = if (isFolder) null else entry
                    }
                }
                val names = children.keys.sortedWith(compareBy<String> { !it.endsWith("/") }.thenBy { it.lowercase(Locale.US) })
                val display = mutableListOf<String>()
                val targets = mutableListOf<Pair<String, java.util.zip.ZipEntry?>>()
                if (folder.isNotEmpty()) {
                    display += ".."
                    targets += Pair("..", null)
                }
                names.forEach { name ->
                    val entry = children[name]
                    val isDirectory = name.endsWith("/")
                    val cleanName = name.removeSuffix("/")
                    display += cleanName + if (isDirectory) "/" else "   •   " + eshareFormatBytes(entry?.size ?: 0L)
                    targets += Pair(name, entry)
                }
                val titlePath = if (folder.isEmpty()) "/" else "/$folder/"
                val builder = AlertDialog.Builder(this)
                    .setTitle("APK • $titlePath")
                    .setItems(display.toTypedArray()) { _, index ->
                        val (name, entry) = targets[index]
                        when {
                            name == ".." -> openFolder(folder.substringBeforeLast("/", ""))
                            name.endsWith("/") -> openFolder(prefix + name.removeSuffix("/"))
                            entry != null -> {
                                val detail = buildString {
                                    append("Nama: ").append(entry.name)
                                    append("\\nUkuran: ").append(eshareFormatBytes(entry.size.coerceAtLeast(0L)))
                                    append("\\nUkuran terkompresi: ").append(eshareFormatBytes(entry.compressedSize.coerceAtLeast(0L)))
                                    append("\\nCRC: ").append(entry.crc)
                                    append("\\nMetode: ").append(if (entry.method == java.util.zip.ZipEntry.STORED) "Stored" else "Deflate")
                                }
                                AlertDialog.Builder(this).setTitle("Detail file APK").setMessage(detail)
                                    .setPositiveButton("Tutup", null).show()
                            }
                        }
                    }
                    .setNegativeButton("Tutup", null)
                if (folder.isNotEmpty()) {
                    builder.setNeutralButton("Ke root") { _, _ -> openFolder("") }
                }
                builder.show()
            }
            openFolder("")
        } catch (e: Exception) {
            setStatus("Isi APK tidak dapat dibaca: ${e.message}")
        }
    }

    private fun showZipContents(file: File, password: String = "") {
        try {
            val zip = if (password.isNotEmpty()) net.lingala.zip4j.ZipFile(file, password.toCharArray())
                else net.lingala.zip4j.ZipFile(file)
            if (zip.isEncrypted && password.isEmpty()) {
                val passwordInput = eshareInput("Password ZIP").apply {
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50))
                }
                val wrapper = LinearLayout(this).apply {
                    setPadding(eshareDp(20), eshareDp(8), eshareDp(20), 0)
                    addView(passwordInput)
                }
                AlertDialog.Builder(this).setTitle("ZIP dilindungi password").setView(wrapper)
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Buka") { _, _ -> showZipContents(file, passwordInput.text.toString()) }
                    .show()
                return
            }
            val headers = zip.fileHeaders
            fun openFolder(folder: String) {
                val prefix = if (folder.isEmpty()) "" else "$folder/"
                val children = linkedMapOf<String, net.lingala.zip4j.model.FileHeader?>()
                headers.forEach { header ->
                    val name = header.fileName
                    if (!name.startsWith(prefix) || name == prefix) return@forEach
                    val remainder = name.removePrefix(prefix)
                    val childName = remainder.substringBefore("/")
                    if (childName.isBlank()) return@forEach
                    val isFolder = remainder.contains("/") || header.isDirectory
                    val key = if (isFolder) "$childName/" else childName
                    if (!children.containsKey(key) || children[key] == null) children[key] = if (isFolder) null else header
                }
                val names = children.keys.sortedWith(compareBy<String> { !it.endsWith("/") }.thenBy { it.lowercase(Locale.US) })
                val display = mutableListOf<String>()
                val targets = mutableListOf<Pair<String, net.lingala.zip4j.model.FileHeader?>>()
                if (folder.isNotEmpty()) { display += ".."; targets += Pair("..", null) }
                names.forEach { name ->
                    val header = children[name]
                    val isDirectory = name.endsWith("/")
                    val cleanName = name.removeSuffix("/")
                    display += cleanName + if (isDirectory) "/" else "   •   " + eshareFormatBytes(header?.uncompressedSize ?: 0L)
                    targets += Pair(name, header)
                }
                val titlePath = if (folder.isEmpty()) "/" else "/$folder/"
                val builder = AlertDialog.Builder(this).setTitle("ZIP • $titlePath")
                    .setItems(display.toTypedArray()) { _, index ->
                        val (name, header) = targets[index]
                        when {
                            name == ".." -> openFolder(folder.substringBeforeLast("/", ""))
                            name.endsWith("/") -> openFolder(prefix + name.removeSuffix("/"))
                            header != null -> {
                                if (!header.isDirectory && header.fileName.substringAfterLast('/').endsWith(".apk", true)) {
                                    val apkName = header.fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    val targetDir = File(cacheDir, "zip-apk/${java.util.UUID.randomUUID()}").apply { mkdirs() }
                                    setStatus("Menyiapkan APK dari arsip…")
                                    Thread {
                                        val extracted = runCatching {
                                            zip.extractFile(header, targetDir.absolutePath, apkName)
                                            File(targetDir, apkName).takeIf { it.isFile && it.length() > 0L }
                                                ?: throw IOException("APK hasil ekstraksi tidak valid.")
                                        }.getOrElse { error ->
                                            runOnUiThread { setStatus("APK di dalam ZIP gagal diekstrak: ${error.message}") }
                                            null
                                        }
                                        if (extracted != null) runOnUiThread {
                                            setStatus("APK siap dipasang.")
                                            installManagerApk(extracted)
                                        }
                                    }.start()
                                } else {
                                    val detail = "Nama: ${header.fileName}\nUkuran: ${eshareFormatBytes(header.uncompressedSize)}\nUkuran terkompresi: ${eshareFormatBytes(header.compressedSize)}"
                                    AlertDialog.Builder(this).setTitle("Detail file ZIP").setMessage(detail)
                                        .setPositiveButton("Tutup", null).show()
                                }
                            }
                        }
                    }.setNegativeButton("Tutup", null)
                if (folder.isNotEmpty()) builder.setNeutralButton("Ke root") { _, _ -> openFolder("") }
                builder.setPositiveButton("Ekstrak") { _, _ -> extractManagerArchives(listOf(file)) }
                builder.show()
            }
            if (headers.isEmpty()) setStatus("Arsip ZIP kosong.") else openFolder("")
        } catch (e: Exception) {
            setStatus("ZIP tidak dapat dibuka: ${e.message ?: "password salah atau arsip rusak"}")
        }
    }

    private fun showCreateMenu() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(18), eshareDp(4), eshareDp(18), eshareDp(8))
        }
        var createMenuDialog: AlertDialog? = null
        fun addCreateOption(icon: String, label: String, onClick: () -> Unit) {
            content.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = eshareDp(52)
                setPadding(eshareDp(4), eshareDp(8), eshareDp(4), eshareDp(8))
                isClickable = true
                isFocusable = true
                addView(eshareUiLabel(icon, 19f, Color.parseColor("#5FE3B8"), true).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(eshareDp(34), eshareDp(34))
                })
                addView(eshareUiLabel(label, 13f, Color.WHITE, true).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = eshareDp(10) }
                })
                addView(ImageView(this@MainActivity).apply { setImageResource(R.drawable.eshare_ic_chevron_right); setColorFilter(Color.parseColor("#8FA69B")); contentDescription = "Buka folder"; layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20)) })
                setOnClickListener {
                    createMenuDialog?.dismiss()
                    onClick()
                }
            })
        }
        addCreateOption("+", "Buat file baru") { showCreateFileDialog() }
        content.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#26382F"))
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(1))
        })
        addCreateOption("＋", "Buat folder baru") { showCreateFolderDialog() }
        createMenuDialog = AlertDialog.Builder(this)
            .setTitle("Buat baru")            .setView(content)
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun showCreateFileDialog() {
        val nameInput = eshareInput("Nama file, contoh catatan.txt").apply {
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50))
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(20), eshareDp(8), eshareDp(20), 0)
            addView(nameInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Buat file baru")
            .setView(wrapper)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("BUAT") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (name.isBlank() || name == "." || name == ".." ||
                    name.contains(File.separator) || name.endsWith(".")) {
                    setStatus("Nama file tidak valid.")
                } else {
                    val file = File(managerDirectory, name)
                    if (file.exists()) setStatus("Nama file sudah digunakan.")
                    else {
                        try {
                            if (file.createNewFile()) { invalidateManagerIndexes(); showTextFileEditor(file, "") }
                            else setStatus("File tidak dapat dibuat.")
                        } catch (e: Exception) {
                            setStatus("Gagal membuat file: ${e.message}")
                        }
                    }
                }
            }.show()
    }

    private fun isManagerTextFile(file: File): Boolean =
        file.extension.lowercase(Locale.US) in setOf(
            // Documents and web
            "txt", "text", "md", "markdown", "csv", "tsv", "log",
            "html", "htm", "xhtml", "css", "scss", "sass", "less",
            "js", "mjs", "cjs", "jsx", "ts", "tsx", "json", "jsonc",
            "xml", "svg", "yaml", "yml", "toml", "ini", "conf", "cfg",
            "properties", "env",
            // Apps Script and common programming languages
            "gs", "py", "pyw", "java", "kt", "kts", "swift", "c", "h",
            "cc", "cpp", "cxx", "hpp", "hh", "cs", "php", "rb", "go",
            "rs", "dart", "scala", "gradle", "groovy", "sql", "r",
            "lua", "pl", "pm", "sh", "bash", "zsh", "fish", "bat",
            "cmd", "ps1", "dockerfile", "makefile", "mk", "vue", "svelte"
        )

    private fun showTextFileViewer(file: File) {
        if (file.length() > 2L * 1024L * 1024L) {
            setStatus("File terlalu besar untuk pratinjau langsung (maksimal 2 MB).")
            return
        }
        try {
            showTextEditorDialog(file, file.readText(Charsets.UTF_8), allowEdit = true)
        } catch (e: Exception) {
            setStatus("Tidak dapat membaca teks: ${e.message}")
        }
    }

    private fun showTextFileEditor(file: File, initialText: String, readOnly: Boolean = false) {
        showTextEditorDialog(file, initialText, allowEdit = !readOnly)
    }

    private fun showTextEditorDialog(file: File, initialText: String, allowEdit: Boolean) {
        prepareTextMateRegistry()
        val dialog = android.app.Dialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(14), eshareDp(12), eshareDp(14), eshareDp(12))
            background = eshareRounded(Color.parseColor("#0D1713"), 20, Color.parseColor("#315044"))
        }
        val extension = file.extension.lowercase(Locale.US)
        val automaticLanguage = when (extension) {
            "kt" -> "kotlin"
            "html", "htm" -> "html"
            "js" -> "javascript"
            "css" -> "css"
            "json" -> "json"
            "xml" -> "xml"
            "java" -> "java"
            "py" -> "python"
            else -> "text"
        }
        val languageOptions = linkedMapOf(
            "Otomatis" to "auto", "Teks biasa" to "text", "Kotlin" to "kotlin",
            "HTML" to "html", "JavaScript" to "javascript", "CSS" to "css",
            "JSON" to "json", "XML" to "xml", "Java" to "java", "Python" to "python"
        )
        val languageNames = mapOf(
            "text" to "Teks biasa", "kotlin" to "Kotlin", "html" to "HTML",
            "javascript" to "JavaScript", "css" to "CSS", "json" to "JSON", "xml" to "XML",
            "java" to "Java", "python" to "Python"
        )
        var editorLanguage = automaticLanguage
        var automaticMode = true
        val wrapPreferences = getSharedPreferences("eshare_editor_preferences", MODE_PRIVATE)
        fun defaultWrapForLanguage(language: String): Boolean =
            language == "text" || language == "xml"
        var wrapEnabled = wrapPreferences.getBoolean(
            "wrap_$editorLanguage", defaultWrapForLanguage(editorLanguage)
        )
        var wrapButton: TextView? = null
        var savedText = initialText
        var editorDirty = false
        var restoring = false

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBlock.addView(eshareUiLabel(file.name, 14f, Color.WHITE, true))
        val languageSubtitle = eshareUiLabel(
            if (allowEdit) "Editor • ${languageNames[editorLanguage] ?: "Teks biasa"}" else "Pratinjau teks • UTF-8",
            10f, Color.parseColor("#8FA69B")
        ).apply { layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(3) } }
        titleBlock.addView(languageSubtitle)
        titleBlock.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        header.addView(titleBlock)

        lateinit var editor: io.github.rosemoe.sora.widget.CodeEditor
        val unsavedIndicator = eshareUiLabel("●", 11f, Color.parseColor("#E6A15A"), true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Belum disimpan"
            setPadding(eshareDp(5), eshareDp(5), eshareDp(5), eshareDp(5))
            visibility = View.GONE
        }
        fun updateUnsavedIndicator() {
            unsavedIndicator.visibility = if (allowEdit && editorDirty) View.VISIBLE else View.GONE
        }
        val close = ImageView(this).apply { setImageResource(R.drawable.eshare_ic_close); setColorFilter(Color.parseColor("#AFC4B8")); contentDescription = "Tutup editor"; setPadding(eshareDp(12), eshareDp(6), eshareDp(6), eshareDp(6)); setOnClickListener {
                if (allowEdit && editorDirty) {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("Perubahan belum disimpan. Tutup editor?")
                        .setNegativeButton("Lanjut edit", null)
                        .setPositiveButton("Tutup") { _, _ -> dialog.dismiss() }
                        .show()
                } else dialog.dismiss()
            }
        }

        val toolbarScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(10) }
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bottomTools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bottomToolsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(8) }
        }

        editor = io.github.rosemoe.sora.widget.CodeEditor(this).apply {
            setText(initialText)
            setTextSize(12.5f)
            setTypefaceText(jetBrainsMonoTypeface)
            setTypefaceLineNumber(jetBrainsMonoTypeface)
            setLineNumberEnabled(true)
            setPinLineNumber(true)
            setLineNumberMarginLeft(eshareDp(7).toFloat())
            setWordwrap(wrapEnabled)
            setBlockLineEnabled(true)
            setHighlightCurrentBlock(true)
            setHighlightCurrentLine(true)
            setHighlightBracketPair(true)
            props.autoIndent = true
            props.symbolPairAutoCompletion = true
            setEditable(allowEdit)
            setUndoEnabled(true)
            setPadding(eshareDp(10), eshareDp(12), eshareDp(12), eshareDp(12))
            setBackgroundColor(Color.parseColor("#080E0B"))
            colorScheme = io.github.rosemoe.sora.langs.textmate.TextMateColorScheme.create(
                io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry.getInstance()
            )
            colorScheme.apply {
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_THUMB, Color.parseColor("#3D10D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_THUMB_PRESSED, Color.parseColor("#8010D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_TRACK, Color.TRANSPARENT)
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.LINE_NUMBER, Color.parseColor("#668477"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.LINE_NUMBER_CURRENT, Color.parseColor("#10D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.BLOCK_LINE, Color.parseColor("#2610D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.BLOCK_LINE_CURRENT, Color.parseColor("#6610D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, Color.parseColor("#F0D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, Color.parseColor("#314A3D"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTION_INSERT, Color.parseColor("#10D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTION_HANDLE, Color.parseColor("#10D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTED_TEXT_BACKGROUND, Color.parseColor("#4D10D98A"))
                setColor(io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTED_TEXT_BORDER, Color.parseColor("#8010D98A"))
            }
            getComponent(io.github.rosemoe.sora.widget.component.EditorTextActionWindow::class.java)
                .setEnabled(false)
            invalidate()
        }

        var renderExtraKeys: ((String) -> Unit)? = null

        fun applyLanguage(language: String) {
            editorLanguage = language
            try {
                val scope = when (language) {
                    "kotlin" -> "source.kotlin"
                    "html" -> "text.html.basic"
                    "javascript" -> "source.js"
                    "css" -> "source.css"
                    "json" -> "source.json"
                    "xml" -> "text.xml"
                    "java" -> "source.java"
                    "python" -> "source.python"
                    else -> null
                }
                editor.setEditorLanguage(
                    if (scope == null) null
                    else io.github.rosemoe.sora.langs.textmate.TextMateLanguage.create(scope, false)
                )
            } catch (error: Exception) {
                editor.setEditorLanguage(null)
                android.util.Log.w("eShareEditor", "Language setup failed: $language", error)
                android.widget.Toast.makeText(this@MainActivity, "Highlight bahasa tidak tersedia", android.widget.Toast.LENGTH_SHORT).show()
            }
            wrapEnabled = wrapPreferences.getBoolean(
                "wrap_$language", defaultWrapForLanguage(language)
            )
            editor.setWordwrap(wrapEnabled)
            wrapButton?.apply {
                text = if (wrapEnabled) "Wrap: ON" else "Wrap: OFF"
                setTextColor(if (wrapEnabled) Color.parseColor("#63DDB0") else Color.parseColor("#AFC4B8"))
            }
            languageSubtitle.text = "Editor • ${languageNames[language] ?: "Teks biasa"}"
            renderExtraKeys?.invoke(language)
            editor.invalidate()
        }
        applyLanguage(editorLanguage)

        fun selectionOffsets(): Pair<Int, Int> {
            val cursor = editor.cursor
            val indexer = editor.text.indexer
            return indexer.getCharIndex(cursor.leftLine, cursor.leftColumn) to
                indexer.getCharIndex(cursor.rightLine, cursor.rightColumn)
        }
        fun positionAt(offset: Int): io.github.rosemoe.sora.text.CharPosition {
            return editor.text.indexer.getCharPosition(offset.coerceIn(0, editor.text.length))
        }
        fun setSelectionOffsets(startOffset: Int, endOffset: Int = startOffset) {
            val startPosition = positionAt(minOf(startOffset, endOffset))
            val endPosition = positionAt(maxOf(startOffset, endOffset))
            editor.setSelectionRegion(
                startPosition.line, startPosition.column,
                endPosition.line, endPosition.column
            )
        }
        fun replaceRange(startOffset: Int, endOffset: Int, replacement: CharSequence) {
            val startPosition = positionAt(minOf(startOffset, endOffset))
            val endPosition = positionAt(maxOf(startOffset, endOffset))
            editor.text.replace(
                startPosition.line, startPosition.column,
                endPosition.line, endPosition.column, replacement
            )
        }
        fun selectedText(): String {
            val (startOffset, endOffset) = selectionOffsets()
            if (endOffset <= startOffset) return ""
            val startPosition = positionAt(startOffset)
            val endPosition = positionAt(endOffset)
            val selected = editor.text.subContent(
                startPosition.line, startPosition.column,
                endPosition.line, endPosition.column
            )
            return try { selected.toString() } finally { selected.release() }
        }

        val buttonViews = mutableMapOf<String, View>()
        val cursorPositionLabel = eshareUiLabel("Ln 1 : Col 1", 9.5f, Color.parseColor("#63DDB0"), true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            typeface = Typeface.create("monospace", Typeface.BOLD)
            setPadding(eshareDp(8), 0, 0, 0)
        }
        val viewStateKey = "view_${file.absolutePath}"
        fun saveEditorViewState() {
            val cursor = editor.cursor
            wrapPreferences.edit()
                .putInt("${viewStateKey}_line", cursor.leftLine)
                .putInt("${viewStateKey}_column", cursor.leftColumn)
                .putInt("${viewStateKey}_scroll_x", editor.offsetX)
                .putInt("${viewStateKey}_scroll_y", editor.offsetY)
                .apply()
        }
        val viewStateSaveRunnable = Runnable { saveEditorViewState() }
        fun updateCursorPosition() {
            val cursor = editor.cursor
            cursorPositionLabel.text = "Ln ${cursor.leftLine + 1} : Col ${cursor.leftColumn + 1}"
        }
        fun refreshEditorActions() {
            val (selectionStart, selectionEnd) = selectionOffsets()
            val hasText = editor.text.length > 0
            val selected = selectionEnd > selectionStart
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val states = mapOf(
                "Pilih semua" to (allowEdit && hasText),
                "Potong" to (allowEdit && selected),
                "Salin" to selected,
                "Tempel" to (allowEdit && clipboard.hasPrimaryClip()),
                "Undo" to (allowEdit && editor.canUndo()),
                "Redo" to (allowEdit && editor.canRedo()),
                "Simpan" to (allowEdit && editorDirty)
            )
            states.forEach { (name, enabled) ->
                buttonViews[name]?.apply {
                    isEnabled = enabled
                    alpha = if (enabled) 1f else 0.30f
                }
            }
            updateUnsavedIndicator()
        }
        val editorUiUpdateRunnable = Runnable {
            if (editor.isAttachedToWindow) {
                updateCursorPosition()
                refreshEditorActions()
            }
        }
        if (allowEdit) {
            val languageButton = eshareUiLabel("Bahasa ▾", 10f, Color.parseColor("#63DDB0"), true).apply {
                gravity = Gravity.CENTER
                setPadding(eshareDp(9), eshareDp(8), eshareDp(9), eshareDp(8))
                background = eshareRounded(Color.parseColor("#17251E"), 9, Color.parseColor("#315044"))
                setOnClickListener {
                    val labels = languageOptions.keys.toTypedArray()
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Pilih bahasa editor")
                        .setItems(labels) { _, which ->
                            val selected = languageOptions[labels[which]] ?: "text"
                            automaticMode = selected == "auto"
                            applyLanguage(if (automaticMode) automaticLanguage else selected)
                        }
                        .setNegativeButton("Batal", null)
                        .show()
                }
            }
            header.addView(languageButton, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = eshareDp(6) })
            val wrapControl = eshareUiLabel(
                if (wrapEnabled) "Wrap: ON" else "Wrap: OFF", 10f,
                if (wrapEnabled) Color.parseColor("#63DDB0") else Color.parseColor("#AFC4B8"), true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(eshareDp(8), eshareDp(8), eshareDp(8), eshareDp(8))
                background = eshareRounded(Color.parseColor("#17251E"), 9, Color.parseColor("#315044"))
                setOnClickListener {
                    wrapEnabled = !wrapEnabled
                    wrapPreferences.edit().putBoolean("wrap_$editorLanguage", wrapEnabled).apply()
                    text = if (wrapEnabled) "Wrap: ON" else "Wrap: OFF"
                    setTextColor(if (wrapEnabled) Color.parseColor("#63DDB0") else Color.parseColor("#AFC4B8"))
                    editor.setWordwrap(wrapEnabled)
                    editor.invalidate()
                }
            }
            wrapButton = wrapControl
            header.addView(wrapControl, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = eshareDp(6) })
            header.addView(unsavedIndicator, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = eshareDp(6) })
        }
        header.addView(close)
        root.addView(header)

        fun tool(label: String, iconRes: Int, target: LinearLayout = toolbar, iconOnly: Boolean = false, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(
                    eshareDp(if (iconOnly) 11 else 10), eshareDp(if (iconOnly) 11 else 7),
                    eshareDp(if (iconOnly) 11 else 10), eshareDp(if (iconOnly) 11 else 7)
                )
                background = eshareRounded(Color.parseColor("#17251E"), 10, Color.parseColor("#2B4035"))
                isClickable = true
                isFocusable = true
                contentDescription = label
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = eshareDp(10) }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.parseColor("#5FE3B8"))
                    layoutParams = LinearLayout.LayoutParams(eshareDp(20), eshareDp(20))
                })
                if (!iconOnly) addView(eshareUiLabel(label, 9f, Color.parseColor("#D4E5DA"), true).apply {
                    gravity = Gravity.CENTER
                    letterSpacing = 0.015f
                    setPadding(eshareDp(2), 0, eshareDp(2), 0)
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = eshareDp(4) }
                })
                setOnClickListener { if (isEnabled) { action(); refreshEditorActions() } }
            }
            target.addView(item)
            buttonViews[label] = item
        }

        tool("Find", android.R.drawable.ic_menu_search, bottomTools, iconOnly = true) {
            val searchInput = EditText(this@MainActivity).apply {
                hint = "Cari teks..."
                setSingleLine(true)
                setTextColor(Color.parseColor("#E4F1E9"))
                setHintTextColor(Color.parseColor("#71877B"))
                setPadding(eshareDp(12), eshareDp(10), eshareDp(12), eshareDp(10))
                setSelectAllOnFocus(true)
            }
            val findPanel = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(eshareDp(4), eshareDp(4), eshareDp(4), 0)
            }
            val findCount = eshareUiLabel("0 hasil", 11f, Color.parseColor("#63DDB0"), true).apply {
                setPadding(eshareDp(4), eshareDp(8), eshareDp(4), eshareDp(2))
            }
            findPanel.addView(searchInput)
            findPanel.addView(findCount)
            fun findMatches(query: String): List<Int> {
                if (query.isEmpty()) return emptyList()
                return Regex(Regex.escape(query), RegexOption.IGNORE_CASE)
                    .findAll(editor.text.toString()).map { it.range.first }.toList()
            }
            searchInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val matches = findMatches(s?.toString().orEmpty())
                    findCount.text = if (matches.isEmpty()) "0 hasil" else "${matches.size} hasil"
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            val searchDialog = AlertDialog.Builder(this@MainActivity)
                .setTitle("Cari dalam file").setView(findPanel)
                .setPositiveButton("Berikutnya", null).setNegativeButton("Sebelumnya", null)
                .setNeutralButton("Tutup", null).create()
            searchDialog.setOnShowListener {
                fun findMatch(forward: Boolean) {
                    val query = searchInput.text.toString()
                    if (query.isEmpty()) {
                        searchInput.error = "Masukkan teks yang dicari"
                        return
                    }
                    val matches = findMatches(query)
                    if (matches.isEmpty()) {
                        findCount.text = "0 hasil"
                        android.widget.Toast.makeText(this@MainActivity, "Teks tidak ditemukan", android.widget.Toast.LENGTH_SHORT).show()
                        return
                    }
                    val (selectionStart, selectionEnd) = selectionOffsets()
                    val current = if (forward) {
                        matches.firstOrNull { it >= selectionEnd.coerceAtLeast(selectionStart + 1) } ?: matches.first()
                    } else {
                        matches.lastOrNull { it < selectionStart } ?: matches.last()
                    }
                    val index = matches.indexOf(current)
                    findCount.text = "${index + 1} dari ${matches.size} hasil"
                    editor.requestFocus()
                    setSelectionOffsets(current, current + query.length)
                }
                searchDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { findMatch(true) }
                searchDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { findMatch(false) }
                searchInput.requestFocus()
                searchDialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            }
            searchDialog.show()
        }
        val openGoToLine = {
            val lineInput = EditText(this@MainActivity).apply {
                hint = "Nomor baris"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                setTextColor(Color.parseColor("#E4F1E9"))
                setHintTextColor(Color.parseColor("#71877B"))
                setPadding(eshareDp(12), eshareDp(10), eshareDp(12), eshareDp(10))
                setText((editor.cursor.leftLine + 1).toString())
                setSelectAllOnFocus(true)
            }
            val lineDialog = AlertDialog.Builder(this@MainActivity)
                .setTitle("Pergi ke baris").setView(lineInput)
                .setPositiveButton("Buka", null).setNegativeButton("Batal", null).create()
            lineDialog.setOnShowListener {
                lineDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val requestedLine = lineInput.text.toString().toIntOrNull()
                    val totalLines = editor.text.lineCount
                    if (requestedLine == null || requestedLine < 1 || requestedLine > totalLines) {
                        lineInput.error = "Masukkan baris 1 sampai $totalLines"
                        return@setOnClickListener
                    }
                    editor.requestFocus()
                    editor.setSelection(requestedLine - 1, 0)
                    editor.ensurePositionVisible(requestedLine - 1, 0)
                    lineDialog.dismiss()
                }
                lineInput.requestFocus()
                lineDialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            }
            lineDialog.show()
        }
        cursorPositionLabel.apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Pergi ke baris"
            setOnClickListener { openGoToLine() }
        }
        val extraKeysRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bottomTools.addView(extraKeysRow)
        renderExtraKeys = { language ->
            val symbols = when (language.lowercase()) {
                "kotlin" -> listOf("{", "}", "(", ")", "\$", ":", "=", ";")
                "html" -> listOf("<", ">", "/", "=", "\"", ";")
                "javascript" -> listOf("{", "}", "(", ")", ";", "=")
                else -> listOf("{", "}", "(", ")", ";", "=", "<", ">")
            }

            extraKeysRow.removeAllViews()
            symbols.forEach { symbol ->
                extraKeysRow.addView(TextView(this@MainActivity).apply {
                    text = symbol
                    textSize = 17f
                    typeface = Typeface.create("monospace", Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#5FE3B8"))
                    background = eshareRounded(Color.parseColor("#17251E"), 9, Color.parseColor("#2B4035"))
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(eshareDp(40), eshareDp(40)).apply {
                        marginEnd = eshareDp(5)
                    }
                    setOnClickListener {
                        val (from, to) = selectionOffsets()
                        replaceRange(from, to, symbol)
                        setSelectionOffsets(from + symbol.length)
                        editor.requestFocus()
                        refreshEditorActions()
                    }
                })
            }
        }
        renderExtraKeys?.invoke(editorLanguage)

        tool("Pilih semua", R.drawable.eshare_editor_select_all) { editor.selectAll() }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        tool("Potong", R.drawable.eshare_editor_cut) {
            val text = selectedText()
            if (text.isNotEmpty()) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("eShare", text))
                val (from, to) = selectionOffsets()
                replaceRange(from, to, "")
            }
        }
        tool("Salin", R.drawable.eshare_editor_copy) {
            val text = selectedText()
            if (text.isNotEmpty()) clipboard.setPrimaryClip(android.content.ClipData.newPlainText("eShare", text))
        }
        tool("Tempel", R.drawable.eshare_editor_paste) {
            if (clipboard.hasPrimaryClip()) {
                val clip = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)
                if (clip != null) {
                    val (from, to) = selectionOffsets()
                    replaceRange(from, to, clip)
                }
            }
        }
        tool("Undo", R.drawable.eshare_editor_undo) { editor.undo() }
        tool("Redo", R.drawable.eshare_editor_redo) { editor.redo() }
        tool("Simpan", R.drawable.eshare_editor_save) {
            try {
                val text = editor.text.toString()
                val bytes = text.toByteArray(Charsets.UTF_8)
                if (bytes.size > 2 * 1024 * 1024) setStatus("Ukuran teks melebihi batas 2 MB.")
                else {
                    file.writeBytes(bytes)
                    savedText = text
                    editorDirty = false
                    setStatus("Perubahan ${file.name} disimpan.")
                    refreshEditorActions()
                }
            } catch (e: Exception) {
                setStatus("Gagal menyimpan file: ${e.message}")
            }
        }
        if (file.extension.equals("html", true) || file.extension.equals("htm", true)) {
            tool("Preview", android.R.drawable.ic_menu_view) {
                val previewHtml = editor.text.toString()
                dialog.dismiss()
                showHtmlPreview(file, previewHtml)
            }
        }

        toolbarScroll.addView(toolbar)
        root.addView(toolbarScroll)
        editor.background = eshareRounded(Color.parseColor("#080E0B"), 13, Color.parseColor("#263B32"))
        editor.minimumHeight = eshareDp(240)
        root.addView(editor, LinearLayout.LayoutParams(-1, 0, 1f))
        bottomToolsScroll.addView(bottomTools)
        root.addView(bottomToolsScroll)
        val editorFooter = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, eshareDp(8), 0, 0)
        }
        editorFooter.addView(eshareUiLabel("UTF-8 • ${eshareFormatBytes(file.length())} • ${file.absolutePath}", 9.5f, Color.parseColor("#789087")).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        editorFooter.addView(cursorPositionLabel, LinearLayout.LayoutParams(-2, -2))
        root.addView(editorFooter)

        editor.subscribeAlways(io.github.rosemoe.sora.event.ContentChangeEvent::class.java) { _ ->
            if (!restoring) editorDirty = true
            editor.removeCallbacks(editorUiUpdateRunnable)
            editor.postDelayed(editorUiUpdateRunnable, 90L)
        }
        editor.subscribeAlways(io.github.rosemoe.sora.event.SelectionChangeEvent::class.java) { _ ->
            editor.removeCallbacks(editorUiUpdateRunnable)
            editor.postDelayed(editorUiUpdateRunnable, 70L)
            editor.removeCallbacks(viewStateSaveRunnable)
            editor.postDelayed(viewStateSaveRunnable, 220L)
        }
        editor.subscribeAlways(io.github.rosemoe.sora.event.ScrollEvent::class.java) { _ ->
            editor.removeCallbacks(viewStateSaveRunnable)
            editor.postDelayed(viewStateSaveRunnable, 260L)
        }

        updateCursorPosition()
        refreshEditorActions()
        dialog.setContentView(root)
        val bottomNav = window.decorView.findViewWithTag<View>("eshare-bottom-nav")
        val previousBottomNavVisibility = bottomNav?.visibility
        bottomNav?.visibility = View.GONE
        dialog.setOnDismissListener {
            editor.removeCallbacks(editorUiUpdateRunnable)
            editor.removeCallbacks(viewStateSaveRunnable)
            saveEditorViewState()
            editor.release()
            if (bottomNav != null && previousBottomNavVisibility != null) {
                bottomNav.visibility = previousBottomNavVisibility
            }
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        editor.post {
            if (wrapPreferences.contains("${viewStateKey}_line")) {
                val line = wrapPreferences.getInt("${viewStateKey}_line", 0)
                    .coerceIn(0, (editor.lineCount - 1).coerceAtLeast(0))
                val column = wrapPreferences.getInt("${viewStateKey}_column", 0)
                    .coerceIn(0, editor.text.getColumnCount(line).coerceAtLeast(0))
                editor.setSelection(line, column)
                val targetX = wrapPreferences.getInt("${viewStateKey}_scroll_x", 0).coerceAtLeast(0)
                val targetY = wrapPreferences.getInt("${viewStateKey}_scroll_y", 0).coerceAtLeast(0)
                val scroller = editor.scroller
                scroller.startScroll(
                    editor.offsetX, editor.offsetY,
                    targetX - editor.offsetX, targetY - editor.offsetY, 1
                )
                scroller.abortAnimation()
                updateCursorPosition()
            }
        }
        if (!allowEdit) {
            toolbar.visibility = View.GONE
            bottomToolsScroll.visibility = View.GONE
        }
    }

    private var textMateRegistryReady = false

    private fun prepareTextMateRegistry() {
        if (textMateRegistryReady) return
        try {
            val provider = io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver(applicationContext.assets)
            io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry.getInstance()
                .addFileProvider(provider)
            val registry = io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry.getInstance()
            val themePath = "textmate/eshare-dark.json"
            val themeSource = org.eclipse.tm4e.core.registry.IThemeSource.fromInputStream(
                io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry.getInstance()
                    .tryGetInputStream(themePath),
                themePath,
                null
            )
            registry.loadTheme(
                io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel(themeSource, "eshare-dark").apply {
                    setDark(true)
                }
            )
            registry.setTheme("eshare-dark")
            io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry.getInstance()
                .loadGrammars("textmate/languages.json")
            textMateRegistryReady = true
        } catch (error: Exception) {
            android.util.Log.e("eShareEditor", "TextMate registry initialization failed", error)
        }    }

    private fun showHtmlPreview(file: File, html: String) {
        val parent = file.parentFile ?: filesDir
        val baseUrl = Uri.fromFile(parent).toString().trimEnd('/') + "/"
        val previousSystemUiVisibility = window.decorView.systemUiVisibility
        val previousStatusBarColor = window.statusBarColor
        var closed = false
        val web = android.webkit.WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            // File HTML lokal perlu membaca CSS, gambar, dan skrip relatif dari folder yang sama.
            // Akses universal tetap dimatikan agar halaman lokal tidak dapat membaca origin lain.
            settings.allowFileAccessFromFileURLs = true
            settings.allowUniversalAccessFromFileURLs = false
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = android.webkit.WebViewClient()
            webChromeClient = android.webkit.WebChromeClient()
            loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", Uri.fromFile(file).toString())
        }
        fun closePreview() {
            if (closed) return
            closed = true
            standalonePreviewBackAction = null
            web.stopLoading()
            web.loadUrl("about:blank")
            web.destroy()
            window.decorView.systemUiVisibility = previousSystemUiVisibility
            window.statusBarColor = previousStatusBarColor
            // Return directly to the editor with the exact text that was previewed,
            // including unsaved changes, instead of dropping the user in File Manager.
            showTextEditorDialog(file, html, allowEdit = true)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Content now lays out below the Android status bar; keep a little
            // extra breathing room so the Preview title and Close action never overlap it.
            setPadding(eshareDp(14), eshareDp(16), eshareDp(14), 0)
            setBackgroundColor(Color.parseColor("#0A120F"))
            tag = "eshare-html-preview"
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(48))
        }
        header.addView(eshareUiLabel("Preview • ${file.name}", 13f, Color.WHITE, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(eshareActionButton("Tutup", Color.parseColor("#1B3027"), Color.parseColor("#DCEAE1")) {
            closePreview()
        }.apply {
            textSize = 11f
            setPadding(eshareDp(16), 0, eshareDp(16), 0)
            background = eshareRounded(Color.parseColor("#1B3027"), 12, Color.parseColor("#355448"))
            contentDescription = "Tutup preview dan kembali ke editor"
            layoutParams = LinearLayout.LayoutParams(-2, eshareDp(38))
        })
        root.addView(header)
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        standalonePreviewBackAction = ::closePreview
        // Do not draw edge-to-edge behind the status bar on this screen.
        // Let Android apply the status-bar inset to the standalone preview.
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        window.statusBarColor = Color.parseColor("#0A120F")
        replaceScreen(root, animate = false)
    }

    private fun installManagerApk(file: File) {
        if (!file.isFile || !file.canRead()) {
            setStatus("File APK tidak ditemukan atau tidak dapat dibaca.")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            pendingApkInstall = file
            AlertDialog.Builder(this)
                .setTitle("Izin instalasi aplikasi")
                .setMessage("Izinkan eShare memasang aplikasi dari file APK. Aktifkan izin “Izinkan dari sumber ini”, lalu kembali ke eShare.")
                .setNegativeButton("Batal") { _, _ -> pendingApkInstall = null }
                .setPositiveButton("Buka Pengaturan") { _, _ ->
                    try {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } catch (e: Exception) {
                        pendingApkInstall = null
                        setStatus("Tidak dapat membuka pengaturan izin instalasi: ${e.message}")
                    }
                }
                .show()
            return
        }
        launchManagerApkInstaller(file)
    }

    private fun launchManagerApkInstaller(file: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = android.content.ClipData.newUri(contentResolver, file.name, uri)
            }
            startActivity(intent)
        } catch (e: Exception) {
            setStatus("Tidak dapat memulai instalasi APK: ${e.message}")
        }
    }

    private fun sendManagerFile(file: File) {
        if (!file.isFile || !file.canRead()) {
            setStatus("File tidak bisa dikirim.")
            return
        }
        if (!clearPendingSendQueueSafely()) {
            setStatus("Antrean pengiriman sebelumnya belum berhasil dibersihkan. File baru belum dipilih.")
            return
        }
        selectedManagerFiles.clear()
        selectedManagerFiles.add(file)
        managerRangeAnchorIndex = -1
        sendSelectionMode = true
        finishSendFileSelection()
    }

    private fun showCreateFolderDialog() {
        val nameInput = eshareInput("Nama folder").apply {
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50))
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(20), eshareDp(8), eshareDp(20), 0)
            addView(nameInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Buat folder baru")
            .setView(wrapper)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("BUAT") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (name.isBlank() || name == "." || name == ".." || name.contains(File.separator)) {
                    setStatus("Nama folder tidak valid.")
                } else {
                    val folder = File(managerDirectory, name)
                    if (folder.exists()) setStatus("Nama folder sudah digunakan.")
                    else if (folder.mkdir()) { invalidateManagerIndexes(); showFileManager() }
                    else setStatus("Folder tidak dapat dibuat.")
                }
            }.show()
    }

    private fun handleManagerSelectionAction(action: String) {
        val selected = selectedManagerFiles.filter { it.exists() && it.canRead() }
        if (selected.isEmpty()) {
            selectedManagerFiles.clear()
            sendSelectionMode = false
            showFileManager()
            return
        }
        when (action) {
            "Kirim" -> {
                sendSelectionMode = true
                finishSendFileSelection()
            }
            "Bagikan" -> shareManagerSelection(selected)
            "Salin", "Pindah" -> {
                managerClipboard = selected
                managerClipboardMove = action == "Pindah"
                selectedManagerFiles.clear()
                sendSelectionMode = false
                managerRangeAnchorIndex = -1
                setStatus(if (action == "Salin")
                    "${selected.size} item siap disalin. Buka folder tujuan lalu pilih Tempel."
                else "${selected.size} item siap dipindahkan. Buka folder tujuan lalu pilih Tempel.")
                showFileManager()
            }
            "Ganti nama" -> {
                val item = selected.singleOrNull()
                if (item == null) setStatus("Ganti nama hanya tersedia untuk satu item.")
                else showRenameDialog(item)
            }
            "Hapus" -> confirmDeleteManagerItems(selected)
            "Detail" -> showManagerProperties(selected)
            else -> setStatus("Aksi tidak dikenal: $action")
        }
    }

    private fun shareManagerSelection(items: List<File>) {
        val files = items.filter { it.isFile && it.exists() && it.canRead() }
        val folders = items.filter { it.isDirectory && it.exists() && it.canRead() }
        if (folders.isEmpty()) {
            openManagerShareSheet(files)
            return
        }
        val progress = ProgressDialog(this).apply {
            setTitle("Menyiapkan folder")
            setMessage("Memindai dan mengemas folder…")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            progress = 0
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            show()
        }
        Thread {
            var archive: File? = null
            var failure: Exception? = null
            try {
                val tempDirectory = File(cacheDir, "manager-share").apply { mkdirs() }
                archive = File(tempDirectory, "eShare-share-${System.currentTimeMillis()}.zip")
                val zip = net.lingala.zip4j.ZipFile(archive)
                zip.setRunInThread(true)
                val parameters = net.lingala.zip4j.model.ZipParameters().apply {
                    compressionMethod = net.lingala.zip4j.model.enums.CompressionMethod.DEFLATE
                    compressionLevel = net.lingala.zip4j.model.enums.CompressionLevel.NORMAL
                }
                fun canonicalPath(file: File): String =
                    runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                val topLevelFolders = folders.filter { folder ->
                    val path = canonicalPath(folder)
                    folders.none { other ->
                        other != folder &&
                            path.startsWith(canonicalPath(other).trimEnd(File.separatorChar) + File.separator)
                    }
                }
                topLevelFolders.forEachIndexed { index, folder ->
                    if (!folder.exists() || !folder.isDirectory || !folder.canRead()) {
                        throw IOException("Folder tidak bisa dibaca: ${folder.name}")
                    }
                    zip.addFolder(folder, parameters)
                    val monitor = zip.progressMonitor
                    while (monitor.state == net.lingala.zip4j.progress.ProgressMonitor.State.BUSY) {
                        val itemPercent = monitor.percentDone.coerceIn(0, 99)
                        val overall = ((index * 100L + itemPercent) / topLevelFolders.size)
                            .toInt().coerceIn(0, 99)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                progress.progress = overall
                                progress.setMessage("Mengemas ${folder.name} • ${itemPercent}%")
                            }
                        }
                        Thread.sleep(100L)
                    }
                    if (monitor.result == net.lingala.zip4j.progress.ProgressMonitor.Result.ERROR) {
                        throw IOException(monitor.exception?.message ?: "Gagal mengemas folder ${folder.name}.")
                    }
                }
                if (topLevelFolders.isEmpty()) throw IOException("Tidak ada folder yang bisa dikemas.")
                if (archive?.isFile != true || (archive?.length() ?: 0L) <= 0L) {
                    throw IOException("Arsip ZIP kosong atau tidak terbentuk.")
                }
            } catch (error: Exception) {
                failure = error
                archive?.delete()
            }
            runOnUiThread {
                progress.dismiss()
                if (failure != null || archive?.isFile != true || (archive?.length() ?: 0L) <= 0L) {
                    archive?.delete()
                    setStatus("Gagal menyiapkan folder untuk dibagikan: ${failure?.message ?: "ZIP tidak terbentuk"}")
                } else {
                    openManagerShareSheet(files.filter { file ->
                        folders.none { folder ->
                            runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                                .startsWith(runCatching { folder.canonicalPath }.getOrDefault(folder.absolutePath)
                                    .trimEnd(File.separatorChar) + File.separator)
                        }
                    } + archive!!)
                }
            }
        }.start()
    }

    private fun openManagerShareSheet(files: List<File>) {
        if (files.isEmpty()) {
            setStatus("Tidak ada file yang bisa dibagikan.")
            return
        }
        try {
            val uris = ArrayList<Uri>()
            files.forEach { file ->
                uris.add(androidx.core.content.FileProvider.getUriForFile(
                    this, "$packageName.fileprovider", file
                ))
            }
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }.apply { addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startActivity(Intent.createChooser(intent, "Bagikan item"))
        } catch (error: Exception) {
            setStatus("Tidak bisa membuka menu berbagi: ${error.message}")
        }
    }

    private fun showManagerSelectionActions() {
        // A long-press can be followed by another queued UI callback. Never stack
        // a second bottom sheet over an already visible selection sheet.
        activeManagerSelectionDialog?.let { active ->
            if (active.isShowing) return
            activeManagerSelectionDialog = null
        }
        val selected = selectedManagerFiles.toList()
        if (selected.isEmpty()) {
            managerContextSheetVisible = false
            return
        }
        val single = selected.singleOrNull()
        val isApk = single?.isFile == true && single.extension.equals("apk", true)
        val isExtractable = selected.any { it.isFile && it.extension.lowercase(Locale.US) in setOf("zip", "apk") }
        val actions = mutableListOf<Triple<String, Int, () -> Unit>>()
        actions += Triple("Kirim", android.R.drawable.ic_menu_send) {
            val sendable = selected.filter { it.exists() && it.canRead() }
            if (sendable.isEmpty()) setStatus("Pilih file atau folder yang dapat dikirim.")
            else {
                selectedManagerFiles.clear()
                selectedManagerFiles.addAll(sendable)
                sendSelectionMode = true
                finishSendFileSelection()
            }
        }
        if (single?.isFile == true) {
            actions += Triple(if (isApk) "Lihat isi APK" else "Lihat", android.R.drawable.ic_menu_view) {
                if (isApk) showApkContents(single) else openManagerFile(single)
            }
            if (isApk) actions += Triple("Install", android.R.drawable.ic_menu_upload) { installManagerApk(single) }
            if (isExtractable) actions += Triple("Ekstrak", android.R.drawable.ic_menu_sort_by_size) {
                extractManagerArchives(selected.filter { it.isFile && it.extension.lowercase(Locale.US) in setOf("zip", "apk") })
            }
            if (isManagerTextFile(single)) actions += Triple("Edit teks", android.R.drawable.ic_menu_edit) {
                showTextFileViewer(single)
            }
        } else if (isExtractable) {
            actions += Triple("Ekstrak", android.R.drawable.ic_menu_sort_by_size) {
                extractManagerArchives(selected.filter { it.isFile && it.extension.lowercase(Locale.US) in setOf("zip", "apk") })
            }
        }
        actions += Triple("Kompres", android.R.drawable.ic_menu_save) { compressManagerItems(selected) }
        actions += Triple("Salin", R.drawable.eshare_editor_copy) {
            handleManagerSelectionAction("Salin")
        }
        actions += Triple("Potong", android.R.drawable.ic_menu_crop) {
            handleManagerSelectionAction("Pindah")
        }
        if (single != null) actions += Triple("Ganti nama", android.R.drawable.ic_menu_edit) { showRenameDialog(single) }
        actions += Triple("Hapus", android.R.drawable.ic_menu_delete) { confirmDeleteManagerItems(selected) }
        actions += Triple("Properti", android.R.drawable.ic_menu_info_details) { showManagerProperties(selected) }
        actions += Triple("Batal pilih", android.R.drawable.ic_menu_close_clear_cancel) {
            selectedManagerFiles.clear()
            managerRangeAnchorIndex = -1
            // Action sheet's dismiss callback runs before this action. Hide the
            // header again after clearing selection so it cannot remain orphaned.
            val activeRoot = if (::screenHost.isInitialized)
                screenHost.getChildAt(0) as? ViewGroup else null
            activeRoot
                ?.findViewWithTag<View>("eshare-manager-selection-header")
                ?.visibility = if (isManagerSelectionMode()) View.VISIBLE else View.GONE
            refreshManagerSelectionViews()
        }

        val dialog = android.app.Dialog(this)
        activeManagerSelectionDialog = dialog
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(16), eshareDp(8), eshareDp(16), eshareDp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111D17"))
                cornerRadius = eshareDp(24).toFloat()
                setStroke(eshareDp(1), Color.parseColor("#6610D98A"))
            }
        }
        panel.addView(View(this).apply {
            background = eshareRounded(Color.parseColor("#597267"), 4)
            layoutParams = LinearLayout.LayoutParams(eshareDp(38), eshareDp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = eshareDp(10)
            }
        })
        panel.addView(eshareUiLabel("${selected.size} item dipilih", 14f, Color.WHITE, true))
        panel.addView(eshareUiLabel(
            single?.name ?: "Pilih tindakan untuk item yang dipilih",
            10.5f, Color.parseColor("#8FA69B")
        ).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(3); bottomMargin = eshareDp(9) }
        })
        val gridScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rows = actions.chunked(3)
        rows.forEach { rowActions ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = eshareDp(6) }
            }
            rowActions.forEach { (label, icon, action) ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(eshareDp(4), eshareDp(8), eshareDp(4), eshareDp(8))
                    background = eshareRounded(Color.parseColor("#14231B"), 14, Color.parseColor("#3D10D98A"))
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(0, eshareDp(70), 1f).apply {
                        marginStart = eshareDp(3)
                        marginEnd = eshareDp(3)
                    }
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(icon)
                        setColorFilter(if (label == "Hapus") Color.parseColor("#FCA5A5") else Color.parseColor("#5FE3B8"))
                        layoutParams = LinearLayout.LayoutParams(eshareDp(23), eshareDp(23))
                    })
                    addView(eshareUiLabel(label, 10f, Color.parseColor("#D9E7DE"), true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 2
                        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(5) }
                    })
                    setOnClickListener {
                        managerContextSheetVisible = false
                        dialog.dismiss()
                        action()
                    }
                }
                row.addView(tile)
            }
            repeat(3 - rowActions.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            grid.addView(row)
        }
        gridScroll.addView(grid)
        panel.addView(gridScroll)
        // Sheet mengikuti jumlah baris tindakan; batasi tinggi agar tidak menjadi
        // kartu kosong besar yang menutupi sebagian besar layar.
        val desiredSheetHeight = eshareDp(86 + rows.size * 76)
        val maxSheetHeight = (resources.displayMetrics.heightPixels * 0.47f).toInt()
        val sheetHeight = minOf(desiredSheetHeight, maxSheetHeight).coerceAtLeast(eshareDp(190))
        panel.layoutParams = ViewGroup.LayoutParams(-1, sheetHeight)
        dialog.setContentView(panel)
        dialog.setOnDismissListener {
            if (activeManagerSelectionDialog === dialog) activeManagerSelectionDialog = null
            // Flag dapat lebih dulu diset false oleh tombol aksi sebelum dismiss().
            // Pemulihan header harus tetap berjalan untuk semua cara penutupan sheet.
            managerContextSheetVisible = false
            val activeRoot = if (::screenHost.isInitialized)
                screenHost.getChildAt(0) as? ViewGroup else null
            activeRoot
                ?.findViewWithTag<View>("eshare-manager-selection-header")
                ?.visibility = if (isManagerSelectionMode()) View.VISIBLE else View.GONE
            refreshManagerSelectionViews()
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(-1, sheetHeight)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.58f }
        }
    }

    private fun showManagerProperties(items: List<File>) {
        val details = items.joinToString("\n\n") { file ->
            val type = if (file.isDirectory) "Folder" else "File"
            val size = if (file.isDirectory) "—" else eshareFormatBytes(file.length())
            "$type: ${file.name}\nLokasi: ${file.absolutePath}\nUkuran: $size\nDiubah: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified()))}\nDapat dibaca: ${file.canRead()} • Dapat ditulis: ${file.canWrite()}"
        }
        AlertDialog.Builder(this).setTitle("Properti").setMessage(details)
            .setPositiveButton("Tutup", null).show()
    }

    private fun compressManagerItems(items: List<File>) {
        if (items.isEmpty()) return
        val rawName = if (items.size == 1) items.first().name else "Arsip"
        val defaultName = rawName.substringBeforeLast('.', rawName).ifBlank { "Arsip" }
        val nameInput = eshareInput("Nama arsip").apply {
            setText(defaultName)
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50))
        }
        val passwordInput = eshareInput("Password (opsional, AES-256)").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50)).apply { topMargin = eshareDp(10) }
        }
        val levelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Simpan saja", "Cepat", "Normal", "Maksimum")
            )
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(48)).apply { topMargin = eshareDp(8) }
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(20), eshareDp(8), eshareDp(20), 0)
            addView(eshareUiLabel("Nama file ZIP", 12f, Color.WHITE, true))
            addView(nameInput)
            addView(eshareUiLabel("Tingkat kompresi", 12f, Color.WHITE, true).apply {
                setPadding(0, eshareDp(12), 0, 0)
            })
            addView(levelSpinner)
            addView(eshareUiLabel("Kosongkan password jika tidak diperlukan. Password memakai AES-256.", 10.5f, Color.parseColor("#8FA69B")).apply {
                setPadding(0, eshareDp(8), 0, 0)
            })
            addView(passwordInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Buat arsip ZIP")
            .setView(wrapper)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Kompres", null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val archiveName = nameInput.text.toString().trim()
                        val password = passwordInput.text.toString()
                        if (archiveName.isBlank() || archiveName == "." || archiveName == ".." ||
                            archiveName.contains('/') || archiveName.contains('\\')) {
                            nameInput.error = "Nama arsip tidak valid."
                            return@setOnClickListener
                        }
                        val target = File(managerDirectory, "$archiveName.zip")
                        if (target.exists()) {
                            nameInput.error = "Nama arsip sudah digunakan."
                            return@setOnClickListener
                        }
                        dialog.dismiss()
                        runArchiveCompression(items, target, password, levelSpinner.selectedItemPosition)
                    }
                }
                dialog.show()
            }
    }

    private fun runArchiveCompression(items: List<File>, archive: File, password: String, level: Int) {
        val progress = showManagerOperationProgress("Mengompres file", "Menyiapkan arsip ZIP…")
        Thread {
            var error: Exception? = null
            try {
                EShareArchiveOperations.compress(
                    items = items,
                    archive = archive,
                    password = password,
                    level = level,
                    registerStaging = ::registerManagerStaging,
                    unregisterStaging = ::unregisterManagerStaging,
                    deleteStaging = ::deleteManagerFile,
                    pathExists = ::managerPathExists
                ) { percent, detail ->
                    updateManagerOperationProgress(progress, percent, detail)
                }
            } catch (e: Exception) {
                error = e
            }
            runOnUiThread {
                finishManagerOperationProgress(progress, error == null) {
                    if (error == null) {
                        selectedManagerFiles.clear()
                        managerRangeAnchorIndex = -1
                        setStatus("Arsip dibuat: ${archive.name}")
                        showFileManager()
                    } else {
                        setStatus("Gagal mengompres: ${error?.message ?: "kesalahan tidak diketahui"}")
                    }
                }
            }
        }.start()
    }
    private fun extractManagerArchives(items: List<File>) {
        val archives = items.filter {
            it.isFile && (it.extension.equals("zip", true) || it.extension.equals("apk", true))
        }
        if (archives.isEmpty()) {
            setStatus("Pilih file ZIP untuk diekstrak.")
            return
        }
        val encrypted = archives.any {
            try { net.lingala.zip4j.ZipFile(it).isEncrypted } catch (_: Exception) { false }
        }
        if (encrypted) {
            val passwordInput = eshareInput("Password arsip").apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50))
            }
            val wrapper = LinearLayout(this).apply {
                setPadding(eshareDp(20), eshareDp(8), eshareDp(20), 0)
                addView(passwordInput)
            }
            AlertDialog.Builder(this)
                .setTitle("Arsip dilindungi password")
                .setView(wrapper)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Ekstrak") { _, _ ->
                    runArchiveExtraction(archives, passwordInput.text.toString())
                }.show()
        } else runArchiveExtraction(archives, "")
    }

    private fun runArchiveExtraction(archives: List<File>, password: String) {
        val progress = showManagerOperationProgress("Mengekstrak arsip", "Memeriksa dan mengekstrak file…")
        Thread {
            val result = EShareArchiveOperations.extract(
                archives = archives,
                destinationRoot = managerDirectory,
                password = password,
                registerStaging = ::registerManagerStaging,
                unregisterStaging = ::unregisterManagerStaging,
                deleteStaging = ::deleteManagerFile,
                pathExists = ::managerPathExists
            ) { percent, detail ->
                updateManagerOperationProgress(progress, percent, detail)
            }
            runOnUiThread {
                finishManagerOperationProgress(progress, result.failed == 0) {
                    selectedManagerFiles.clear()
                    managerRangeAnchorIndex = -1
                    val summary = if (result.failed == 0) "${result.extracted} arsip berhasil diekstrak."
                        else "${result.extracted} arsip berhasil, ${result.failed} gagal. ${result.lastError.take(120)}"
                    setStatus(summary)
                    showFileManager()
                }
            }
        }.start()
    }
    private fun showRenameDialog(file: File) {
        val nameInput = eshareInput("Nama baru").apply {
            setText(file.name)
            setSelection(text.length)
            layoutParams = LinearLayout.LayoutParams(-1, eshareDp(50))
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(20), eshareDp(8), eshareDp(20), 0)
            addView(nameInput)
        }
        AlertDialog.Builder(this)
            .setTitle("Ganti nama")
            .setView(wrapper)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (name.isBlank() || name == "." || name == ".." || name.contains(File.separator)) {
                    setStatus("Nama tidak valid.")
                } else {
                    val target = File(file.parentFile, name)
                    if (target.exists()) setStatus("Nama tersebut sudah digunakan.")
                    else if (file.renameTo(target)) {
                        invalidateManagerIndexes()
                        selectedManagerFiles.remove(file)
                        showFileManager()
                    } else setStatus("Gagal mengganti nama. Periksa izin penyimpanan.")
                }
            }.show()
    }

    private data class ManagerProgressUi(
        val dialog: android.app.Dialog, val ring: EShareOrbitRingView,
        val percent: TextView, val detail: TextView, val backdrop: EShareOrbitHeroBackdropView,
        val pendingUpdate: java.util.concurrent.atomic.AtomicReference<Pair<Int, String>?> =
            java.util.concurrent.atomic.AtomicReference(null),
        val updateScheduled: java.util.concurrent.atomic.AtomicBoolean =
            java.util.concurrent.atomic.AtomicBoolean(false),
        val lastUpdateAt: java.util.concurrent.atomic.AtomicLong =
            java.util.concurrent.atomic.AtomicLong(0L),
        val shownAtMs: Long = android.os.SystemClock.elapsedRealtime(),
        val finishScheduled: java.util.concurrent.atomic.AtomicBoolean =
            java.util.concurrent.atomic.AtomicBoolean(false)
    )

    private fun showManagerOperationProgress(title: String, detailText: String): ManagerProgressUi {
        val backdrop = EShareOrbitHeroBackdropView(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(eshareDp(16), eshareDp(14), eshareDp(16), eshareDp(14))
            background = eshareRounded(Color.argb(224, 17, 26, 22), 18, Color.parseColor("#2A6652"))
        }
        val ringFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(eshareDp(64), eshareDp(64)).apply { marginEnd = eshareDp(12) }
        }
        val ring = EShareOrbitRingView(this).apply {
            ringColor = Color.parseColor("#1ED39A"); strokeWidthDp = 4.5f
            progressValue = 0; contentDescription = "Progres operasi file"
        }
        ringFrame.addView(backdrop, FrameLayout.LayoutParams(-1, -1))
        ringFrame.addView(ring, FrameLayout.LayoutParams(-1, -1))
        val percent = eshareUiLabel("0%", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; tag = "eshare_mono"
            typeface = Typeface.create(jetBrainsMonoTypeface, Typeface.BOLD)
        }
        ringFrame.addView(percent, FrameLayout.LayoutParams(-1, -1))
        panel.addView(ringFrame)
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        details.addView(eshareUiLabel(title, 13f, Color.WHITE, true))
        val detail = eshareUiLabel(detailText, 10.5f, Color.parseColor("#A6B5AC")).apply {
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(5) }
        }
        details.addView(detail)
        details.addView(eshareUiLabel("MOHON TUNGGU", 8f, Color.parseColor("#1ED39A"), true).apply {
            letterSpacing = .1f
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(7) }
        })
        panel.addView(details)
        // Dialog berisi kartu saja. Backdrop dibatasi di area ring agar tidak
        // memaksa jendela dialog membesar hampir setinggi layar.
        val dialog = android.app.Dialog(this).apply {
            // Paksa konten wrap-content. setContentView(view) default-nya dapat
            // memberi MATCH_PARENT pada tinggi kartu dan menghasilkan bidang kosong.
            setContentView(
                panel,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            setCancelable(false)
            setCanceledOnTouchOutside(false)
        }
        val ui = ManagerProgressUi(dialog, ring, percent, detail, backdrop)
        activeManagerProgressUi = ui
        dialog.setOnDismissListener {
            if (activeManagerProgressUi === ui) activeManagerProgressUi = null
            managerOrbitAnimator?.cancel(); managerOrbitAnimator = null
            managerOperationAnimator?.cancel(); managerOperationAnimator = null
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            // Gunakan lebar layar yang konsisten; jangan bergantung pada lebar
            // AlertDialog bawaan tema yang bisa membuat kartu progres tampak sempit.
            val dialogWidth = minOf(
                (resources.displayMetrics.widthPixels * 0.88f).toInt(), eshareDp(380)
            )
            setLayout(dialogWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.42f }
        }
        startManagerOrbitAnimation(ui)
        return ui
    }

    private fun startManagerOrbitAnimation(ui: ManagerProgressUi) {
        if (!orbitActivityStarted || !ui.dialog.isShowing || activeManagerProgressUi !== ui) return
        if (managerOrbitAnimator?.isRunning == true) return
        managerOrbitAnimator?.cancel()
        managerOrbitAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2200L; repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                if (activeManagerProgressUi === ui && ui.dialog.isShowing)
                    ui.backdrop.beamProgress = animation.animatedValue as Float
            }
            start()
        }
    }

    private fun updateManagerOperationProgress(ui: ManagerProgressUi, percentValue: Int, message: String) {
        // Selalu simpan update terbaru. Callback yang datang saat jeda throttle
        // tidak dibuang; UI akan mengambil nilai terakhir pada frame berikutnya.
        ui.pendingUpdate.set(percentValue.coerceIn(0, 100) to message)
        if (!ui.updateScheduled.compareAndSet(false, true)) return

        val now = android.os.SystemClock.elapsedRealtime()
        val delay = (90L - (now - ui.lastUpdateAt.get())).coerceAtLeast(0L)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val latest = ui.pendingUpdate.getAndSet(null)
            if (latest != null && ui.dialog.isShowing && activeManagerProgressUi === ui) {
                ui.detail.text = latest.second
                managerOperationAnimator?.cancel()
                managerOperationAnimator = null
                ui.ring.progressValue = latest.first
                ui.percent.text = "${latest.first}%"
                ui.lastUpdateAt.set(android.os.SystemClock.elapsedRealtime())
            }
            ui.updateScheduled.set(false)
            // Menutup race ketika callback baru tiba tepat saat update UI selesai.
            ui.pendingUpdate.get()?.let { next ->
                updateManagerOperationProgress(ui, next.first, next.second)
            }
        }, delay)
    }

    private fun finishManagerOperationProgress(
        ui: ManagerProgressUi,
        success: Boolean,
        afterDismiss: (() -> Unit)? = null
    ) {
        runOnUiThread {
            if (!ui.finishScheduled.compareAndSet(false, true)) return@runOnUiThread
            // Flush update terakhir sebelum dialog ditutup. Tanpa ini, callback
            // salin/tempel yang masih menunggu throttle 90 ms bisa hilang dan
            // pengguna hanya melihat dialog langsung selesai.
            ui.pendingUpdate.getAndSet(null)?.let { latest ->
                if (ui.dialog.isShowing && activeManagerProgressUi === ui) {
                    ui.detail.text = latest.second
                    ui.ring.progressValue = latest.first
                    ui.percent.text = "${latest.first}%"
                }
            }
            if (success) { ui.ring.progressValue = 100; ui.percent.text = "100%" }
            managerOperationAnimator?.cancel(); managerOperationAnimator = null
            managerOrbitAnimator?.cancel(); managerOrbitAnimator = null
            if (afterDismiss != null) {
                // Do not replace the page in the same UI frame that dismisses the
                // modal progress window; that can leak the final pointer event to
                // the newly attached File Manager underneath it.
                ui.dialog.setOnDismissListener {
                    if (activeManagerProgressUi === ui) activeManagerProgressUi = null
                    managerOrbitAnimator?.cancel(); managerOrbitAnimator = null
                    managerOperationAnimator?.cancel(); managerOperationAnimator = null
                    if (::screenHost.isInitialized) {
                        screenHost.postDelayed({
                            // A delayed completion must not reopen File Manager
                            // after the user has already navigated to another page.
                            if (screenHost.getChildAt(0)?.tag == "eshare-file-manager") {
                                afterDismiss()
                            }
                        }, 220L)
                    }
                }
            }
            // Beri waktu singkat agar progres 100%/hasil akhir sempat terlihat,
            // termasuk operasi kecil seperti hapus satu file atau arsip kecil.
            val remainingVisibleMs = (500L -
                (android.os.SystemClock.elapsedRealtime() - ui.shownAtMs)).coerceAtLeast(0L)
            if (remainingVisibleMs > 0L) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    if (ui.dialog.isShowing) ui.dialog.dismiss()
                }, remainingVisibleMs)
            } else ui.dialog.dismiss()
        }
    }

    private fun managerPathExists(file: File): Boolean =
        try { java.nio.file.Files.exists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) }
        catch (_: Exception) { file.exists() }

    private fun managerTreeBytes(file: File): Long {
        val visited = HashSet<String>()
        fun measure(node: File): Long {
            if (!managerPathExists(node)) return 0L
            val isSymbolicLink = try {
                java.nio.file.Files.isSymbolicLink(node.toPath())
            } catch (_: Exception) { true }
            if (isSymbolicLink) return 0L
            val canonical = try { node.canonicalPath } catch (_: Exception) { node.absolutePath }
            if (!visited.add(canonical)) return 0L
            if (!node.isDirectory) return if (node.isFile) node.length().coerceAtLeast(0L) else 0L
            val children = try { node.listFiles() } catch (_: Exception) { null } ?: return 0L
            return children.sumOf { measure(it) }
        }
        return measure(file)
    }

    private fun managerTreeEntryCount(file: File): Int {
        val visited = HashSet<String>()
        fun count(node: File): Int {
            if (!managerPathExists(node)) return 0
            val isSymbolicLink = try {
                java.nio.file.Files.isSymbolicLink(node.toPath())
            } catch (_: Exception) { true }
            if (isSymbolicLink) return 1
            val canonical = try { node.canonicalPath } catch (_: Exception) { node.absolutePath }
            if (!visited.add(canonical)) return 0
            if (!node.isDirectory) return 1
            val children = try { node.listFiles() } catch (_: Exception) { null } ?: return 1
            return 1 + children.sumOf { count(it) }
        }
        return count(file)
    }

    private fun startManagerDelete(items: List<File>, onComplete: (() -> Unit)? = null) {
        val ui = showManagerOperationProgress("Menghapus file", "Memeriksa ${items.size} item…")
        Thread {
            val totalEntries = items.sumOf { managerTreeEntryCount(it) }.coerceAtLeast(1)
            var deletedEntries = 0
            var failed = 0
            items.forEach { item ->
                val success = deleteManagerFile(item) {
                    deletedEntries++
                    updateManagerOperationProgress(ui, (deletedEntries * 100 / totalEntries).coerceAtMost(99), "Menghapus ${item.name}")
                }
                if (!success) failed++
            }
            runOnUiThread {
                finishManagerOperationProgress(ui, failed == 0) {
                    invalidateManagerIndexes()
                    if (onComplete != null) {
                        if (failed == 0) onComplete() else setStatus("$failed item gagal dihapus. Periksa izin penyimpanan.")
                    } else {
                        selectedManagerFiles.clear()
                        setStatus(if (failed == 0) "Item berhasil dihapus." else "$failed item gagal dihapus.")
                        showFileManager()
                    }
                }
            }
        }.start()
    }

    private fun confirmDeleteManagerItems(items: List<File>) {
        AlertDialog.Builder(this)
            .setTitle("Hapus ${items.size} item?")
            .setMessage("File dan folder yang dipilih akan dihapus. Isi folder juga ikut terhapus.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus") { _, _ -> startManagerDelete(items) }
            .show()
    }

    private fun deleteManagerFile(file: File, onDeleted: (() -> Unit)? = null): Boolean {
        return try {
            val path = file.toPath()
            // Jangan mengikuti symbolic link: hapus link-nya saja, bukan targetnya.
            if (!java.nio.file.Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return true
            if (!java.nio.file.Files.isSymbolicLink(path) && file.isDirectory) {
                val children = file.listFiles() ?: return false
                for (child in children) if (!deleteManagerFile(child, onDeleted)) return false
            }
            val deleted = java.nio.file.Files.deleteIfExists(path)
            if (deleted) onDeleted?.invoke()
            deleted || !java.nio.file.Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)
        } catch (_: Exception) {
            false
        }
    }

    private fun cancelManagerClipboard() {
        managerClipboard = emptyList()
        managerClipboardMove = false
        selectedManagerFiles.clear()
        setStatus("Operasi salin/pindah dibatalkan. Tidak ada file yang diubah.")
        showFileManager()
    }

    private fun pasteManagerClipboard() {
        val sources = managerClipboard.toList()
        val moveItems = managerClipboardMove
        if (sources.isEmpty()) return
        val destination = managerDirectory
        val ui = showManagerOperationProgress(if (moveItems) "Memindahkan file" else "Menyalin file", "Memeriksa ${sources.size} item…")
        val operationStartedAt = android.os.SystemClock.elapsedRealtime()
        updateManagerOperationProgress(ui, 0, "Menyiapkan ${sources.size} item…")
        Thread {
            val totalBytes = sources.sumOf { managerTreeBytes(it) }.coerceAtLeast(1L)
            var copiedBytes = 0L
            var completedSources = 0
            var failed = 0
            var preservedCopies = 0
            val failedSources = mutableListOf<File>()
            sources.forEachIndexed { _, source ->
                if (!managerPathExists(source)) {
                    failed++
                    failedSources.add(source)
                    completedSources++
                    val byteProgress = (copiedBytes * 90L / totalBytes).toInt()
                    val itemProgress = completedSources * 10 / sources.size
                    updateManagerOperationProgress(ui, maxOf(byteProgress, itemProgress).coerceAtMost(99),
                        "Melewati item tidak tersedia: ${source.name}")
                    return@forEachIndexed
                }
                var target: File? = null
                var keepTargetOnFailure = false
                try {
                    val sourceCanonical = source.canonicalFile
                    val destinationCanonical = destination.canonicalFile
                    if (destinationCanonical.path == sourceCanonical.path ||
                        destinationCanonical.path.startsWith(sourceCanonical.path + File.separator)) {
                        failed++
                        failedSources.add(source)
                        return@forEachIndexed
                    }
                    val originalTarget = File(destination, source.name)
                    var candidate = originalTarget
                    if (managerPathExists(candidate)) {
                        val extension = if (source.isFile) source.extension else ""
                        val baseName = if (extension.isNotEmpty()) source.name.substringBeforeLast('.') else source.name
                        var suffix = 1
                        do {
                            val candidateName = if (extension.isNotEmpty()) "$baseName ($suffix).$extension" else "$baseName ($suffix)"
                            candidate = File(destination, candidateName)
                            suffix++
                        } while (managerPathExists(candidate) && suffix < 10000)
                        if (managerPathExists(candidate)) { failed++; failedSources.add(source); return@forEachIndexed }
                    }
                    target = candidate
                    val progressCallback: (Long) -> Unit = { delta ->
                        copiedBytes = (copiedBytes + delta).coerceAtMost(totalBytes)
                        updateManagerOperationProgress(ui, (copiedBytes * 100L / totalBytes).toInt().coerceAtMost(99), "Memproses ${source.name}")
                    }
                    val success = if (moveItems) {
                        if (source.renameTo(candidate)) {
                            copiedBytes = (copiedBytes + managerTreeBytes(candidate)).coerceAtMost(totalBytes)
                            updateManagerOperationProgress(ui, (copiedBytes * 100L / totalBytes).toInt().coerceAtMost(99), "Memindahkan ${source.name}")
                            true
                        } else {
                            val copied = copyManagerFile(source, candidate, progressCallback)
                            if (!copied) false
                            else if (deleteManagerFile(source)) true
                            else {
                                // Penghapusan sumber bisa parsial. Pertahankan salinan lengkap
                                // agar data yang tersisa tidak ikut hilang.
                                keepTargetOnFailure = true
                                preservedCopies++
                                false
                            }
                        }
                    } else copyManagerFile(source, candidate, progressCallback)
                    if (!success) {
                        failed++
                        failedSources.add(source)
                        if (!keepTargetOnFailure && managerPathExists(candidate)) deleteManagerFile(candidate)
                    }
                } catch (_: Exception) {
                    failed++
                    failedSources.add(source)
                    val cleanup = target
                    if (!keepTargetOnFailure && cleanup != null && managerPathExists(cleanup)) deleteManagerFile(cleanup)
                } finally {
                    completedSources++
                    // Byte progress accounts for most of the work; completed-item
                    // progress keeps empty/tiny files and directory operations visible.
                    val byteProgress = (copiedBytes * 90L / totalBytes).toInt()
                    val itemProgress = completedSources * 10 / sources.size
                    val visibleProgress = maxOf(byteProgress, itemProgress).coerceAtMost(99)
                    updateManagerOperationProgress(ui, visibleProgress, "Memproses ${source.name}")
                }
            }
            runOnUiThread {
                val finishOperation = {
                    finishManagerOperationProgress(ui, failed == 0) {
                    // Jangan hilangkan antrean yang gagal: item sumber yang masih ada
                    // tetap bisa dicoba ulang setelah pengguna memeriksa penyebabnya.
                    managerClipboard = failedSources.filter { managerPathExists(it) }
                    managerClipboardMove = moveItems && managerClipboard.isNotEmpty()
                    selectedManagerFiles.clear()
                    invalidateManagerIndexes()
                    val message = when {
                        failed == 0 -> "Operasi file selesai."
                        preservedCopies > 0 -> "$failed item gagal dipindahkan; salinan cadangan dipertahankan di tujuan ($preservedCopies item). Periksa sumber dan tujuan."
                        else -> "$failed item gagal diproses. Item yang masih tersedia tetap ada di antrean Tempel untuk dicoba ulang."
                    }
                    setStatus(message)
                    showFileManager()
                    }
                }
                // Keep the progress surface visible long enough to be perceived,
                // even when a small file finishes in a single read.
                val minimumVisibleMs = 450L
                val remainingMs = (minimumVisibleMs -
                    (android.os.SystemClock.elapsedRealtime() - operationStartedAt)).coerceAtLeast(0L)
                if (remainingMs > 0L) {
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                        { finishOperation() }, remainingMs
                    )
                } else finishOperation()
            }
        }.start()
    }

    private fun copyManagerFile(
        source: File,
        target: File,
        onBytesCopied: ((Long) -> Unit)? = null
    ): Boolean = EShareFileOperations.copyStaged(
        source = source,
        target = target,
        pathExists = ::managerPathExists,
        registerStaging = ::registerManagerStaging,
        unregisterStaging = ::unregisterManagerStaging,
        deleteStaging = ::deleteManagerFile,
        onBytesCopied = onBytesCopied
    )

    private fun pruneSharingHistory() {
        val cutoff = System.currentTimeMillis() - SHARING_HISTORY_RETENTION_MS
        synchronized(receivedFiles) {
            receivedFiles.removeAll { it.timestamp < cutoff }
        }
    }

    private fun cleanupStaleManagerShareArchives() {
        EShareArchiveCacheCleanup.cleanupShareArchives(cacheDir)
    }

    private fun cleanupStaleManagerSendArchives() {
        // Activity dapat dibuat ulang saat worker tetap hidup di Application.
        // Periksa runtime juga karena pilihan lokal Activity sengaja dikosongkan
        // selama worker memegang snapshot URI.
        if (sending || outgoingTransferRuntime.isSending) return

        // Arsip ZIP yang masih ada di antrean retry harus dipertahankan, termasuk
        // setelah aplikasi dimatikan atau melewati batas umur/ukuran cache.
        EShareArchiveCacheCleanup.cleanupSendArchives(cacheDir) { canonicalPath ->
            selectedUris.any { uri ->
                uri.scheme == "file" &&
                    uri.path?.let { path ->
                        runCatching { File(path).canonicalPath }.getOrNull() == canonicalPath
                    } == true
            }
        }
    }
    private fun persistSharingHistory() {
        val cutoff = System.currentTimeMillis() - SHARING_HISTORY_RETENTION_MS
        val history = org.json.JSONArray()
        synchronized(receivedFiles) {
            receivedFiles.removeAll { it.timestamp < cutoff }
            receivedFiles.forEach { item ->
                val savedStatus = if (item.status == "Mengirim" || item.status == "Menerima") "Terputus" else item.status
                history.put(org.json.JSONObject()
                    .put("name", item.name)
                    .put("size", item.size)
                    .put("mime", item.mime)
                    .put("source", item.source)
                    .put("outgoing", item.outgoing)
                    .put("status", savedStatus)
                    .put("timestamp", item.timestamp)
                    .put("senderName", item.senderName)
                    .put("recipientName", item.recipientName))
            }
        }
        getSharedPreferences("eshare_sharing_history", Context.MODE_PRIVATE)
            .edit().putString("items", history.toString()).apply()
    }

    private fun restoreSharingHistory() {
        val raw = getSharedPreferences("eshare_sharing_history", Context.MODE_PRIVATE)
            .getString("items", null) ?: return
        val cutoff = System.currentTimeMillis() - SHARING_HISTORY_RETENTION_MS
        // Jangan mengubah preferensi menjadi array kosong jika JSON rusak.
        // Itu dapat menghapus satu-satunya salinan riwayat yang masih tersimpan.
        val history = try {
            org.json.JSONArray(raw)
        } catch (e: Exception) {
            Log.e("eShare-History", "Riwayat Sharing rusak; data asli dipertahankan agar tidak tertimpa.", e)
            return
        }
        synchronized(receivedFiles) {
            // Keep live transfers owned by the Application while merging persisted history.
            val activeItems = receivedFiles.filter { it.status == "Menerima" || it.status == "Mengirim" }
            receivedFiles.clear()
            for (index in 0 until history.length()) {
                val entry = history.optJSONObject(index) ?: continue
                val timestamp = entry.optLong("timestamp", 0L)
                val size = entry.optLong("size", -1L)
                val name = File(entry.optString("name", "file")).name
                if (timestamp < cutoff || timestamp <= 0L || size < 0L || name.isBlank()) continue
                val sender = entry.optString("senderName", entry.optString("source", "Perangkat"))
                val recipient = entry.optString("recipientName", "")
                val oldStatus = entry.optString("status", "Selesai")
                val status = if (oldStatus == "Mengirim" || oldStatus == "Menerima") "Terputus" else oldStatus
                val alreadyActive = activeItems.any {
                    it.name == name && it.timestamp == timestamp &&
                        it.senderName == sender && it.recipientName == recipient
                }
                if (!alreadyActive) {
                    receivedFiles.add(EShareReceivedFile(
                        name,
                        size,
                        entry.optString("mime", ""),
                        null,
                        entry.optString("source", sender),
                        entry.optBoolean("outgoing", false),
                        id = transferIdCounter.incrementAndGet(),
                        status = status,
                        progress = if (status == "Selesai") 100 else 0,
                        timestamp = timestamp,
                        senderName = sender,
                        recipientName = recipient
                    ))
                }
            }
            receivedFiles.addAll(activeItems)
        }
        persistSharingHistory()
    }

    private fun expireHistoryFileAccess(peerName: String? = null) {
        synchronized(receivedFiles) {
            receivedFiles.forEach { item ->
                if (peerName.isNullOrBlank() ||
                    item.senderName == peerName || item.recipientName == peerName) {
                    item.uri = null
                }
            }
        }
        persistSharingHistory()
    }

    private fun refreshReceivedFiles() {
        // History/UI refresh is secondary to the socket protocol. A local
        // persistence or rendering failure must never abort an active receive callback.
        try {
            persistSharingHistory()
        } catch (e: Exception) {
            Log.e("eShare-History", "Gagal memperbarui riwayat; transfer tetap dilanjutkan.", e)
            EShareDiagnosticLog.record("history", "History refresh failed; transfer continues", e)
        }
        try {
            if (sharingSession?.isConnected() == true || isSharingAreaHost()) showSharingAreaPage()
        } catch (e: Exception) {
            Log.e("eShare-UI", "Gagal memperbarui tampilan Sharing Area; transfer tetap dilanjutkan.", e)
            EShareDiagnosticLog.record("receive-ui", "Sharing Area refresh failed; transfer continues", e)
        }
    }

    private fun openReceivedFile(item: EShareReceivedFile) {
        if (item.outgoing) {
            setStatus("File ini dikirim dari perangkat Anda. Buka file aslinya melalui File Manager.")
            return
        }
        if (item.status != "Selesai") {
            setStatus("File belum tersimpan dengan lengkap dan tidak dapat dibuka dari riwayat.")
            return
        }
        // URI MediaStore bersifat sementara untuk sesi penerimaan. Riwayat tetap
        // dapat membuka file melalui lokasi Download/eShare setelah peer terputus.
        val receiveDirectory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "eShare"
        )
        val safeName = File(item.name).name
        val target = File(receiveDirectory, safeName)
        if (target.canonicalFile.parentFile != receiveDirectory.canonicalFile ||
            !target.isFile || !target.canRead()) {
            setStatus("File tidak ditemukan di Download/eShare. Buka File Manager eShare untuk memeriksa penyimpanan.")
            openFileManager()
            return
        }
        sendSelectionMode = false
        managerDirectory = target.parentFile ?: Environment.getExternalStorageDirectory()
        managerSearchQuery = ""
        managerSearchVisible = false
        managerQuickFilter = null
        selectedManagerFiles.clear()
        showFileManager()
        screenHost.post {
            if (target.exists() && target.canRead()) openManagerFile(target)
            else setStatus("File sudah tidak tersedia di Download/eShare.")
        }
    }

    private fun setStatus(message: String) {
        runOnUiThread {
            if (::statusText.isInitialized) statusText.text = message
            receiveWaitText?.text = message
            Log.i("eShare-UI", message)
        }
    }

    private fun setProgress(percent: Int, message: String) {
        currentTransferPercent = percent.coerceIn(0, 100)
        if (message.isBlank()) currentTransferSpeed = 0.0
        runOnUiThread {
            val targetPercent = percent.coerceIn(0, 100)
            if (::progressBar.isInitialized) progressBar.progress = targetPercent
            if (::progressText.isInitialized && message.isNotBlank()) progressText.text = message
            if (::progressContainer.isInitialized) progressContainer.visibility = if (sending || message.isNotBlank()) View.VISIBLE else View.GONE
            orbitProgressAnimator?.cancel()
            orbitProgressAnimator = null
            orbitRingView?.let { ring ->
                if (orbitActivityStarted) {
                    orbitProgressAnimator = ValueAnimator.ofInt(ring.progressValue, targetPercent).apply {
                        duration = 240L
                        interpolator = DecelerateInterpolator()
                        addUpdateListener { animation ->
                            ring.progressValue = animation.animatedValue as Int
                            orbitPercentText?.text = "${animation.animatedValue as Int}%"
                        }
                        start()
                    }
                } else {
                    ring.progressValue = targetPercent
                }
            }
            orbitPercentText?.text = "${targetPercent}%"
            orbitSpeedText?.text = if (currentTransferSpeed > 0.0) String.format(Locale.US, "%.2f MB/s", currentTransferSpeed / (1024.0 * 1024.0)).replace('.', ',') else "0,00 MB/s"
            if (message.isBlank()) sharingSpeedText?.text = "0,0 MB/s"
        }
    }

    // ---------- Terima: hotspot + server ----------

    private fun startReceive() {
        if (isSharingAreaActive()) {
            setStatus("HP ini sudah berada di Sharing Area.")
            return
        }
        if (sending) {
            setStatus("Pengiriman masih berlangsung. Tunggu sampai selesai sebelum beralih ke mode penerima.")
            return
        }
        if (hotspotReservation != null || receiving || startingReceive) {
            setStatus("Sharing Area sudah aktif atau sedang disiapkan.")
            return
        }
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            prepareReceiveStart()
        } else {
            permissionLauncher.launch(arrayOf(permission))
        }
    }

    // Lepaskan request Wi-Fi dari mode pengirim terlebih dahulu. Android/OEM
    // memerlukan jeda singkat sebelum radio dapat berpindah dari STA ke SoftAP.
    private fun prepareReceiveStart() {
        if (startingReceive || hotspotReservation != null || receiving || appRuntime.p2pController.activeLink != null) return
        startingReceive = true
        currentInvitePayload = ""
        releaseSenderResources()
        setStatus("Menyiapkan koneksi lokal untuk Sharing Area...")
        // Kembalikan layar radar lama selama SoftAP dan QR sedang disiapkan.
        showReceiveQrPage("Menyiapkan jaringan dan QR undangan")
        Handler(Looper.getMainLooper()).postDelayed({
            if (startingReceive && hotspotReservation == null && !receiving) {
                startReceiveInternal(retry = 0)
            }
        }, 1800)
    }

    private fun startReceiveInternal(retry: Int) {
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            startingReceive = false
            setStatus("Buka eShare di layar depan, lalu tekan Buat Area lagi agar Android mengizinkan hotspot lokal.")
            return
        }
        val preparationMessage = if (retry == 0) "Membuat Sharing Area Wi-Fi Direct..." else
            "Menyiapkan ulang Sharing Area Wi-Fi Direct (${retry + 1}/3)..."
        setStatus(preparationMessage)
        receiveWaitText?.text = preparationMessage
        appRuntime.p2pController.createGroup(object : EShareP2pController.Listener {
            override fun onState(message: String) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        setStatus(message)
                        receiveWaitText?.text = message
                    }
                }
            }

            override fun onConnected(link: EShareP2pController.Link) {
                if (!link.isGroupOwner) {
                    appRuntime.p2pController.stop()
                    onFailed("UNEXPECTED_P2P_ROLE", "Perangkat ini tidak menjadi Group Owner. Coba buat Sharing Area lagi.")
                    return
                }
                localDeviceLabel = localDeviceIdentity()
                val payload = runCatching {
                    EShareP2pInvitePayload.build(link.ssid, link.passphrase, PORT)
                }.getOrElse {
                    appRuntime.p2pController.stop()
                    onFailed("P2P_INVITE_INVALID", it.message ?: "QR undangan Wi-Fi Direct tidak valid.")
                    return
                }
                hostRuntime.publishInvite(
                    EShareHostRuntime.HostInvite(link.ssid, link.passphrase, 1, payload)
                )
                setStatus("Wi-Fi Direct aktif (${link.bandLabel}). Menyiapkan server Sharing Area...")
                if (!hostRuntime.startP2p(
                        link.groupOwnerAddress,
                        createSessionListener(),
                        localDeviceLabel,
                        PORT,
                        link.frequencyMhz
                    )
                ) {
                    appRuntime.p2pController.stop()
                    onFailed("P2P_SERVER_BUSY", "Server Sharing Area sedang digunakan. Hentikan sesi lama lalu coba lagi.")
                }
            }

            override fun onFailed(code: String, message: String) {
                startingReceive = false
                appRuntime.p2pController.stop()
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        stopReceiveQrAnimation()
                        showDashboard()
                        setStatus(message)
                    }
                }
                EShareDiagnosticLog.record("p2p-host", "${code}: ${message}")
            }
        })
        requestNotificationPermissionIfNeeded()
    }

    private fun updateReceiveQr(ssid: String, pass: String, securityType: Int, attempt: Int) {
        if (hotspotReservation == null) return
        if (!receiving || serverSocket?.isClosed != false) {
            if (attempt < 12 && hotspotReservation != null) {
                setStatus("Menyiapkan server Sharing Area...")
                receiveWaitText?.text = "Menyiapkan server Sharing Area..."
                Handler(Looper.getMainLooper()).postDelayed({
                    updateReceiveQr(ssid, pass, securityType, attempt + 1)
                }, 700)
            } else {
                setStatus("Server Sharing Area belum siap. Batalkan area lalu coba lagi.")
            }
            return
        }
        val candidate = findLocalIpCandidate()
        val ip = candidate?.first
        val score = candidate?.second ?: -1
        // Interface AP kadang belum muncul 600ms setelah hotspot nyala.
        // Kalau yang ketemu baru IP Wi-Fi biasa (skor rendah), tunggu dulu
        // daripada QR membawa IP yang tidak bisa dihubungi pengirim.
        if ((ip == null && attempt < 10) || (score < 80 && attempt < 6)) {
            setStatus("Hotspot aktif, menunggu IP hotspot...")
            receiveWaitText?.text = "Menunggu jaringan hotspot siap..."
            Handler(Looper.getMainLooper()).postDelayed({
                updateReceiveQr(ssid, pass, securityType, attempt + 1)
            }, 700)
            return
        }
        val finalIp = ip ?: "192.168.43.1"
        Log.i("eShare-WiFi", "QR IP=$finalIp score=$score attempt=$attempt")
        val payload = EShareInvitePayload.build(ssid, pass, finalIp, PORT, securityType)
        currentInvitePayload = payload
        currentReceiveSsid = ssid
        currentReceivePassword = pass
        currentReceiveSecurityType = securityType
        hostRuntime.publishInvite(EShareHostRuntime.HostInvite(ssid, pass, securityType, payload))
        runOnUiThread {
            currentReceivePassword = pass
            // Keep the Sharing Area radar alive after QR generation. Rebuild the
            // page so the QR appears as a centered overlay above the animated radar.
            if (receiving && hotspotReservation != null && currentInvitePayload == payload) {
                showSharingAreaPage()
            }
        }
        setStatus("Sharing Area dibuat. Menunggu perangkat bergabung.")
    }

    private fun displaySharingDeviceName(rawName: String): String {
        val clean = rawName.substringBefore(" · ").trim().ifBlank { "Perangkat" }
        return if (clean.startsWith("samsung ", ignoreCase = true)) "Samsung " + clean.substringAfter(' ').trim() else clean
    }

    private fun showSharingFileDetails(item: EShareReceivedFile) {
        val date = java.text.SimpleDateFormat("dd MMM yyyy • HH:mm:ss", Locale.getDefault()).format(java.util.Date(item.timestamp))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(eshareDp(18), eshareDp(8), eshareDp(18), eshareDp(8))
        }
        fun detailLine(label: String, value: String) {
            details.addView(eshareUiLabel(label.uppercase(Locale.getDefault()), 9f, Color.parseColor("#7F998C"), true))
            details.addView(eshareUiLabel(value.ifBlank { "—" }, 12f, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = eshareDp(3); bottomMargin = eshareDp(10) }
            })
        }
        detailLine("Ukuran", eshareFormatBytes(item.size))
        detailLine("Jenis file", item.mime)
        detailLine("Status", item.status)
        detailLine("Dari", displaySharingDeviceName(item.senderName))
        detailLine("Ke", displaySharingDeviceName(item.recipientName))
        detailLine("Waktu transfer", date)
        val builder = AlertDialog.Builder(this).setTitle(item.name).setView(ScrollView(this).apply { addView(details) })
        if (!item.outgoing && item.status == "Selesai") {
            builder.setNegativeButton("Tutup", null)
                .setPositiveButton("Buka file") { _, _ -> openReceivedFile(item) }
        } else {
            builder.setPositiveButton("Tutup", null)
        }
        builder.show()
    }

    private fun animateReceiveQrReveal() {
        val frame = receiveQrFrame ?: return
        val image = qrImage
        qrRevealAnimator?.cancel()
        frame.animate().cancel()
        image.animate().cancel()

        // Reveal the QR card only after its bitmap is ready; radar animators remain untouched.
        image.alpha = 1f
        image.scaleX = 1f
        image.scaleY = 1f
        image.visibility = View.VISIBLE
        frame.alpha = 0f
        frame.scaleX = 0.86f
        frame.scaleY = 0.86f
        frame.visibility = View.VISIBLE

        qrRevealAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 680L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val progress = animator.animatedValue as Float
                frame.alpha = progress.coerceIn(0f, 1f)
                val scale = 0.86f + (0.14f * progress)
                frame.scaleX = scale
                frame.scaleY = scale
            }
            start()
        }
    }

    private fun stopReceiveQrAnimation() {
        qrRevealAnimator?.cancel()
        qrRevealAnimator = null
        receiveQrFrame?.animate()?.cancel()
        receiveQrFrame?.alpha = 0f
        receiveQrFrame?.scaleX = 0.86f
        receiveQrFrame?.scaleY = 0.86f
        receiveQrFrame?.visibility = View.INVISIBLE
        qrPulseAnimator?.cancel()
        qrPulseAnimator = null
        receiveRadarAnimators.forEach { it.cancel() }
        receiveRadarAnimators.clear()
        receiveWaitAnimator?.cancel()
        receiveWaitAnimator = null
        receiveWaitText?.alpha = 1f
        receiveWaitDots.forEach { dot ->
            dot.animate().cancel()
            dot.translationY = 0f
            dot.alpha = 0.45f
        }
        receiveWaitDots.clear()
        receiveRadarRings.forEach { ring ->
            ring.animate().cancel()
            ring.scaleX = 1f
            ring.scaleY = 1f
            ring.alpha = 0.38f
        }
        receiveRadarRings.clear()
        receiveRadarSweep?.rotation = 0f
        receiveRadarSweep = null
        receiveQrFrame = null
    }

    private fun findLocalIpCandidate(): Pair<String, Int>? {
        data class Candidate(val score: Int, val ip: String)
        val candidates = mutableListOf<Candidate>()
        try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in Collections.list(iface.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val score = EShareLocalIpCandidatePolicy.score(iface.name, ip) ?: continue
                        candidates.add(Candidate(score, ip))
                    }
                }
            }
        } catch (e: Exception) {
            return null
        }
        return candidates.maxByOrNull { it.score }?.let { Pair(it.ip, it.score) }
    }

    private fun startServer(reservation: WifiManager.LocalOnlyHotspotReservation) {
        if (receiving || hostRuntime.isStarting) return
        if (!hostRuntime.start(reservation, createSessionListener(), localDeviceLabel, PORT)) {
            setStatus("Sharing Area sedang disiapkan. Tunggu sebentar.")
        }
    }

    private fun broadcastSharingEvent(event: String, deviceName: String) {
        if (!receiving) return
        hostSessions.filter { it.isConnected() }.forEach { peer ->
            try { peer.sendSharingEvent(event, deviceName) } catch (e: Exception) {
                Log.w("eShare-Members", "Gagal menyiarkan event $event", e)
            }
        }
    }

    @Synchronized
    private fun publishSharingMembers() {
        if (!receiving) return
        // Snapshot dibuat dan dipublikasikan secara serial agar callback dari
        // beberapa peer tidak saling menimpa dengan daftar anggota yang usang.
        val activePeers = hostSessions.filter { it.isConnected() && hostSessions.contains(it) }
        val members = ArrayList<SharingSession.PeerInfo>()
        members.add(SharingSession.PeerInfo("host", localDeviceLabel))
        activePeers.forEach { peer ->
            val id = peer.remotePeerId.ifBlank { peer.peerId }
            val name = peer.remotePeerName.ifBlank { "Perangkat" }
            members.add(SharingSession.PeerInfo(id, name))
        }
        sharingMembers.clear()
        sharingMembers.addAll(members)
        activePeers.forEach { peer ->
            try {
                if (hostSessions.contains(peer) && peer.isConnected()) peer.sendMembers(members)
            } catch (e: Exception) {
                Log.w("eShare-Members", "Gagal memperbarui daftar anggota", e)
            }
        }
        runOnUiThread {
            if (!isFinishing && !isDestroyed && receiving) showSharingAreaPage()
        }
    }

    private fun attachOutgoingTransferObserver() {
        attachedOutgoingTransferObserver?.let(outgoingTransferRuntime::detach)
        val observer = object : EShareOutgoingTransferRuntime.Observer {
            override fun onSendingChanged(sendingNow: Boolean) {
                sending = sendingNow || connectionAttemptActive
                if (!sendingNow && ::progressContainer.isInitialized) {
                    runOnUiThread { progressContainer.visibility = View.GONE }
                }
            }

            override fun onOutgoingProgress(item: EShareReceivedFile, percent: Int, message: String) {
                currentTransferPercent = percent
                updateTransferTile(item)
                refreshFloatingTransferPill()
                setProgress(percent, message)
            }

            override fun onOutgoingItemsChanged() {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) refreshReceivedFiles()
                }
            }

            override fun onOutgoingStatus(message: String) {
                setStatus(message)
                if (message.startsWith("Penerima sudah menyimpan")) setProgress(100, "")
                else setProgress(0, "")
            }

            override fun onOutgoingFinished(result: EShareOutgoingTransferRuntime.Result) {
                refreshFloatingTransferPill()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (!result.success && !outgoingTransferRuntime.acknowledgeFailureResult(result)) {
                        return@runOnUiThread
                    }
                    pendingSendBatchId = result.nextBatchId
                    retrySendTargetPeerId = result.targetPeerId
                    retrySendDirectSession = result.directSession
                    if (!result.success) {
                        synchronized(selectedUris) {
                            selectedUris.clear()
                            selectedUris.addAll(result.restoredUris)
                        }
                        updateFileText()
                    } else {
                        retrySendTargetPeerId = null
                        retrySendDirectSession = null
                    }
                    sending = connectionAttemptActive
                }
            }
        }
        attachedOutgoingTransferObserver = observer
        outgoingTransferRuntime.attach(observer)
    }

    private fun attachHostRuntimeObserver() {
        val observer = object : EShareHostRuntime.Observer {
            override fun onHostStarted() {
                if (sharingSessionStartedAt == 0L) sharingSessionStartedAt = System.currentTimeMillis()
                hostRuntime.invite?.let { invite ->
                    currentReceiveSsid = invite.ssid
                    currentReceivePassword = invite.password
                    currentReceiveSecurityType = invite.securityType
                    currentInvitePayload = invite.payload
                    startingReceive = false
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && receiving) {
                        setStatus("Sharing Area dibuat. Menunggu perangkat bergabung.")
                        appRuntime.updateForegroundTask("host", "Sharing Area aktif • menunggu perangkat bergabung")
                        showSharingAreaPage()
                    }
                }
            }

            override fun onHostFailed(message: String) {
                startingReceive = false
                appRuntime.p2pController.stop()
                hostRuntime.stop()
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        stopReceiveQrAnimation()
                        showDashboard()
                        setStatus(message)
                    }
                }
            }

            override fun onHotspotReady(ssid: String, password: String, securityType: Int) {
                startingReceive = false
                localDeviceLabel = localDeviceIdentity()
                val reservation = hostRuntime.hotspotReservation ?: return
                startServer(reservation)
                Handler(Looper.getMainLooper()).postDelayed({
                    updateReceiveQr(ssid, password, securityType, attempt = 0)
                }, 600)
            }

            override fun onHotspotStopped() {
                startingReceive = false
                if (receiving || currentInvitePayload.isNotEmpty()) stopReceive(showStatus = false)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        stopReceiveQrAnimation()
                        showDashboard()
                        setStatus("Hotspot lokal berhenti. Buat Sharing Area baru untuk menerima file lagi.")
                    }
                }
            }

            override fun onHotspotFailed(reason: Int, retry: Int) {
                Log.e("eShare-WiFi", "LocalOnlyHotspot failed reason=$reason, " +
                    "lifecycle=${lifecycle.currentState}, callbackActive=${networkCallback != null}, " +
                    "socketActive=${senderSocket?.isConnected == true && senderSocket?.isClosed == false}")
                if (reason == WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE &&
                    retry < 2 && startingReceive) {
                    setStatus("Radio Wi-Fi masih berpindah dari mode pengirim. Mencoba menyalakan hotspot lagi otomatis...")
                    Handler(Looper.getMainLooper()).postDelayed({
                        if (startingReceive && hotspotReservation == null && !receiving) {
                            hostRuntime.requestHotspot(retry + 1)
                        }
                    }, 2000)
                } else {
                    startingReceive = false
                    val reasonText = when (reason) {
                        WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE -> "Mode Wi-Fi masih dipakai mode lain."
                        WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL -> "Tidak ada kanal Wi-Fi yang tersedia."
                        WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED -> "Hotspot dibatasi oleh kebijakan perangkat."
                        else -> "Terjadi kesalahan sistem Wi-Fi."
                    }
                    val failureMessage = "Gagal menyalakan hotspot lokal (kode $reason): $reasonText " +
                        "Tutup hotspot/tethering atau Wi-Fi Direct lain jika memang aktif, lalu coba lagi."
                    runOnUiThread {
                        stopReceiveQrAnimation()
                        showDashboard()
                        setStatus(failureMessage)
                    }
                }
            }
        }
        attachedHostRuntimeObserver = observer
        hostRuntime.attach(observer)
    }

    private fun createSessionListener(expectedJoinGeneration: Long? = null): SharingSession.Listener {
        attachedIncomingTransferObserver?.let(incomingTransferRuntime::detach)
        val transferObserver = object : EShareIncomingTransferRuntime.Observer {
            override fun onIncomingStarted(item: EShareReceivedFile) {
                currentTransferPercent = 0
                refreshReceivedFiles()
            }

            override fun onIncomingProgress(
                item: EShareReceivedFile,
                percent: Int,
                speed: Double,
                receivedBytes: Long,
                totalBytes: Long
            ) {
                item.progress = percent
                item.speed = speed
                updateTransferTile(item)
                val remainingBytes = (totalBytes - receivedBytes).coerceAtLeast(0L)
                val etaSeconds = if (speed > 0.0) (remainingBytes / speed).toLong().coerceAtLeast(0L) else -1L
                val etaLabel = when {
                    etaSeconds < 0L -> "Menghitung sisa waktu..."
                    etaSeconds >= 3600L -> "Sisa ~${etaSeconds / 3600}j ${(etaSeconds % 3600) / 60}m"
                    etaSeconds >= 60L -> "Sisa ~${etaSeconds / 60} menit"
                    else -> "Sisa ~${etaSeconds} detik"
                }
                setProgress(
                    percent,
                    "Menerima ${item.name} • $percent% • ${eshareFormatBytes(receivedBytes)} / ${eshareFormatBytes(totalBytes)}\n${etaLabel} • ${eshareFormatSpeed(speed)}"
                )
            }

            override fun onIncomingChanged(item: EShareReceivedFile) {
                refreshFloatingTransferPill()
                refreshReceivedFiles()
            }

            override fun onIncomingStateChanged() {
                if (receiving) publishSharingMembers()
                refreshReceivedFiles()
            }
        }
        attachedIncomingTransferObserver = transferObserver
        incomingTransferRuntime.attach(transferObserver)
        val listener = object : SharingSession.Listener {
            override fun onPeerIdentity(session: SharingSession, peerId: String, displayName: String) {
                if (receiving) {
                    // Identitas yang terlambat dari socket yang sudah dilepas
                    // tidak boleh memicu publikasi ulang daftar anggota.
                    if (!hostSessions.contains(session) || !session.isConnected()) return
                    publishSharingMembers()
                    val connectedCount = hostSessions.count { it.isConnected() }
                    appRuntime.updateForegroundTask(
                        "host",
                        if (connectedCount > 0) "Sharing Area aktif • $connectedCount perangkat terhubung"
                        else "Sharing Area aktif • menunggu perangkat bergabung"
                    )
                } else {
                    // Abaikan identitas dari socket lama yang terlambat menyelesaikan handshake.
                    if (sharingSession !== session) return
                    lastConnectedHostName = displayName.ifBlank { "Perangkat host" }
                    sharingMembers.clear()
                    sharingMembers.add(SharingSession.PeerInfo("host", displayName))
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (!receiving && sharingSession !== session) return@runOnUiThread
                    showSharingAreaPage()
                }
            }

            override fun onMembersChanged(session: SharingSession, members: List<SharingSession.PeerInfo>) {
                // Paket anggota dari koneksi lama tidak boleh menimpa daftar koneksi baru.
                if (!receiving && sharingSession !== session) return
                sharingMembers.clear()
                sharingMembers.addAll(members.filter { it.id != session.localPeerId })
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (!receiving && sharingSession !== session) return@runOnUiThread
                    showSharingAreaPage()
                }
            }

            override fun onSharingEvent(session: SharingSession, event: String, deviceName: String) {
                // Event dari socket pengirim yang sudah diganti tidak boleh mengubah UI sesi baru.
                if (!receiving && sharingSession !== session) return
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (!receiving && sharingSession !== session) return@runOnUiThread
                    when (event) {
                        "JOIN" -> showSharingEventPill("Anggota", deviceName, "bergabung")
                        "PEER_EXIT" -> showSharingEventPill("Anggota", deviceName, "keluar")
                        "HOST_EXIT" -> {
                            hostExitEventReceived = true
                            showSharingEventPill("Host", deviceName, "keluar")
                        }
                    }
                }
            }

            override fun onConnected(session: SharingSession) {
                // A handshake can finish after the user has started/cancelled another
                // join attempt. Never let that stale socket replace the active session.
                if (!receiving && expectedJoinGeneration != null &&
                    expectedJoinGeneration != joinAttemptGeneration) {
                    EShareDiagnosticLog.record(
                        "session",
                        "Ignoring stale connection callback generation=$expectedJoinGeneration current=$joinAttemptGeneration"
                    )
                    return
                }
                if (receiving) {
                    hostSessions.add(session)
                    val joinedName = session.remotePeerName.ifBlank { "Perangkat" }
                    broadcastSharingEvent("JOIN", joinedName)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && receiving &&
                            hostSessions.contains(session) && session.isConnected()) {
                            showSharingEventPill("Anggota", joinedName, "bergabung")
                        }
                    }
                } else if (sharingSessionStartedAt == 0L) sharingSessionStartedAt = System.currentTimeMillis()
                sharingSession = session
                suppressDisconnectPopup = false
                hostExitEventReceived = false
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (!receiving && expectedJoinGeneration != null &&
                        (expectedJoinGeneration != joinAttemptGeneration || sharingSession !== session)) {
                        return@runOnUiThread
                    }
                    showSharingAreaPage()
                    setStatus("Sharing Area terhubung. Kedua HP sekarang bisa saling kirim dan menerima file.")
                }
            }

            override fun onIncomingFileFrom(
                session: SharingSession,
                name: String, mime: String, size: Long, input: DataInputStream
            ) {
                incomingTransferRuntime.handleIncomingFileFrom(session, name, mime, size, input)
            }

            override fun onIncomingFile(
                name: String, mime: String, size: Long, input: DataInputStream
            ) {
                incomingTransferRuntime.handleIncomingFile(
                    name, mime, size, input,
                    "Perangkat", localDeviceLabel, System.currentTimeMillis()
                )
            }

            override fun onIncomingBatchFailedFrom(session: SharingSession, fileCount: Int, error: String) {
                setProgress(0, "")
                setStatus("Pengiriman ke penerima gagal: $error")
                EShareDiagnosticLog.record("relay-failed", "Targeted relay failed: $error")
            }

            override fun onIncomingBatchCompleteFrom(session: SharingSession, fileCount: Int, totalBytes: Long) {
                if (receiving && session.incomingTargetPeerId != "host") {
                    setProgress(100, "")
                    setStatus("File berhasil diteruskan ke perangkat tujuan.")
                    EShareDiagnosticLog.record("relay", "Targeted batch relayed count=$fileCount bytes=$totalBytes")
                    return
                }
                onIncomingBatchComplete(fileCount, totalBytes)
            }

            override fun onIncomingBatchComplete(fileCount: Int, totalBytes: Long) {
                setProgress(100, "")
                EShareDiagnosticLog.record("receive", "Batch persisted count=$fileCount bytes=$totalBytes")
                setStatus("File diterima dan tersimpan. Sharing Area tetap aktif.")
                refreshReceivedFiles()
            }

            override fun onPeerDisconnected(session: SharingSession, cause: Throwable?) {
                hostSessions.remove(session)
                // Saat host menutup area, HOST_EXIT sudah dikirim sebelum socket
                // diputus. Jangan mengirim PEER_EXIT tambahan untuk tiap anggota.
                if (receiving && suppressDisconnectPopup) return
                if (receiving) broadcastSharingEvent("PEER_EXIT", session.remotePeerName)
                if (sharingSession === session) {
                    sharingSession = hostSessions.firstOrNull { it.isConnected() }
                } else if (!receiving) {
                    // Callback disconnect dari socket lama tidak boleh memutus join baru,
                    // menghapus antrean baru, atau membatalkan NetworkCallback aktif.
                    return
                }
                val remainingHostPeers = hostSessions.count { it.isConnected() }
                if (receiving) {
                    expireHistoryFileAccess(session.remotePeerName)
                    publishSharingMembers()
                    setStatus("Sharing Area aktif • $remainingHostPeers perangkat terhubung")
                    appRuntime.updateForegroundTask(
                        "host",
                        if (remainingHostPeers > 0) "Sharing Area aktif • $remainingHostPeers perangkat terhubung"
                        else "Sharing Area aktif • menunggu perangkat bergabung"
                    )
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            showSharingAreaPage()
                            showSharingEventPill("Anggota", session.remotePeerName, "keluar")
                        }
                    }
                    // Host tetap aktif meskipun anggota terakhir keluar.
                    // Jangan jalankan handler disconnect milik mode pengirim:
                    // hotspot/server masih hidup dan siap menerima anggota baru.
                    return
                }
                if (sharingSession != null) return
                onDisconnected(cause)
            }

            override fun onHostAcceptFailed(cause: Throwable) {
                EShareDiagnosticLog.record("host-accept", "Host stopped accepting new peer connections", cause)
                Log.e("eShare-Session", "Host accept loop failed", cause)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && receiving) {
                        setStatus("Server tidak bisa menerima anggota baru. Buat Sharing Area baru untuk melanjutkan.")
                    }
                }
            }

            override fun onDisconnected(cause: Throwable?) {
                sharingSession = null
                if (!receiving) sharingSessionStartedAt = 0L
                Log.w("eShare-Session", "Sharing session disconnected; preserving transfer history. cause=${cause?.javaClass?.simpleName}: ${cause?.message}")
                EShareDiagnosticLog.record("disconnect", "Sharing session disconnected", cause)
                unregisterNetworkCallback()
                // Hapus daftar penerima dari sesi lama agar tidak bisa dipilih setelah putus.
                if (!receiving) sharingMembers.clear()
                // Simpan catatan 30 hari, tetapi cabut akses buka file dari kartu riwayat.
                expireHistoryFileAccess()
                selectedUris.clear()
                selectedManagerFiles.clear()
                autoSendAfterInitialJoin = false
                // Jangan lepaskan kunci transfer saat worker masih menangani socket
                // yang terputus. Worker sendiri membersihkan sending di blok finally.
                if (activeSendSession == null) sending = connectionAttemptActive
                if (suppressDisconnectPopup || isFinishing || isDestroyed) return
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showSharingAreaDisconnected()
                        if (!receiving && !hostExitEventReceived) showSharingEventPill("Host", lastConnectedHostName, "keluar")
                    }
                }
            }
        }
        attachedSessionListener = listener
        appRuntime.sessionListenerBridge.attach(listener)
        return appRuntime.sessionListenerBridge
    }

    private fun showSharingEventPill(role: String, rawName: String, action: String) {
        if (!::screenHost.isInitialized || isFinishing || isDestroyed) return
        val deviceName = displaySharingDeviceName(rawName)
        val pill = TextView(this).apply {
            text = "$role • $deviceName $action"
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.create(plusJakartaTypeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(eshareDp(18), eshareDp(11), eshareDp(18), eshareDp(11))
            background = eshareRounded(Color.parseColor("#E91A2923"), 24, Color.parseColor("#3A5A4B"))
            elevation = eshareDp(12).toFloat()
            tag = "eshare-sharing-exit-pill"
            alpha = 0f
            scaleX = 0.88f
            scaleY = 0.88f
        }
        // Tempelkan ke decor root Activity, bukan screenHost yang dihapus setiap render halaman.
        val overlayHost = (window.decorView as? FrameLayout) ?: screenHost
        overlayHost.findViewWithTag<View>("eshare-sharing-exit-pill")?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
        }
        val statusBarTop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else eshareDp(24)
        } else eshareDp(24)
        val params = FrameLayout.LayoutParams(
            minOf(eshareDp(340), resources.displayMetrics.widthPixels - eshareDp(32)),
            eshareDp(46),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = statusBarTop + eshareDp(8) }
        overlayHost.addView(pill, params)
        pill.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220L).start()
        pill.postDelayed({
            if (pill.parent === overlayHost) {
                pill.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180L)
                    .withEndAction { (pill.parent as? android.view.ViewGroup)?.removeView(pill) }
                    .start()
            }
        }, 2800L)
    }

    private fun showSharingAreaDisconnected() {
        // Kontrol koneksi berada di header agar riwayat chat tidak tertutup dialog.
        showSharingAreaPage()
    }

    private fun <T> receiveStorageCall(
        label: String,
        timeoutMs: Long = 15_000L,
        lateResultCleanup: ((T) -> Unit)? = null,
        operation: () -> T
    ): T = EShareTimedStorageCall.call(label, timeoutMs, lateResultCleanup, operation)

    private fun rememberPendingReceiveUri(uri: Uri) =
        incomingTransferRuntime.pendingRecovery.remember(uri)

    private fun forgetPendingReceiveUri(uri: Uri) =
        incomingTransferRuntime.pendingRecovery.forget(uri)

    private fun deleteFailedPendingReceive(uri: Uri) =
        incomingTransferRuntime.pendingRecovery.deleteFailed(uri)

    private fun cleanupInterruptedPendingReceives() =
        incomingTransferRuntime.pendingRecovery.cleanup()

    private val stagingRecovery by lazy(LazyThreadSafetyMode.NONE) {
        EShareStagingRecovery(applicationContext)
    }

    private fun registerManagerStaging(file: File): Boolean =
        stagingRecovery.register(file)

    private fun unregisterManagerStaging(file: File) =
        stagingRecovery.unregister(file)

    private fun cleanupInterruptedManagerStaging() {
        stagingRecovery.cleanup(::deleteManagerFile)
    }

    private fun receiveOneFile(
        input: DataInputStream,
        name: String,
        size: Long,
        mime: String,
        onProgress: ((Int, Double) -> Unit)? = null
    ): Pair<Uri, String> {
        val safeName = EShareIncomingFilePolicy.safeDisplayName(name)
        return incomingTransferRuntime.fileWriter.receive(input, safeName, size, mime, onProgress) { percent, received, total, speed ->
            setProgress(
                percent,
                "Menerima $safeName • $percent% • ${eshareFormatBytes(received)} / ${eshareFormatBytes(total)}\\nTulis & terima: ${eshareFormatSpeed(speed)}"
            )
        }
    }

    private fun stopReceive(showStatus: Boolean) {
        suppressDisconnectPopup = true
        startingReceive = false
        val hostName = localDeviceLabel.ifBlank { "Host" }
        broadcastSharingEvent("HOST_EXIT", hostName)
        hostRuntime.stop()
        appRuntime.p2pController.stop()
        sharingSession = null
        sharingSessionStartedAt = 0L
        inviteCardExpanded = false
        currentInvitePayload = ""
        expireHistoryFileAccess()
        if (::qrImage.isInitialized) {
            runOnUiThread { qrImage.visibility = View.GONE }
        }
        if (showStatus) setStatus("Sharing Area ditutup.")
    }

    // ---------- Kirim: scan QR + join + socket ----------

    private fun scanQr() {
        if (!::screenHost.isInitialized) return
        if (screenHost.childCount == 0 || !::statusText.isInitialized || statusText.text.toString().isBlank()) {
            showQrScannerPage()
        }
        try {
            val options = GmsBarcodeScannerOptions.Builder()                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build()
            val scanner = GmsBarcodeScanning.getClient(this, options)
            scanner.startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue ?: ""
                    val p2pInvite = EShareP2pInvitePayload.parse(raw)
                    val invite = EShareInvitePayload.parse(raw)
                    if (p2pInvite != null) {
                        scannedP2pInvite = p2pInvite
                        scannedSsid = p2pInvite.ssid
                        scannedPassword = p2pInvite.passphrase
                        scannedIp = ""
                        scannedSecurityType = -1
                        scannerPageOpen = false
                        setStatus("QR Wi-Fi Direct terbaca. Menghubungkan ke Sharing Area...")
                        connectToSharingArea()
                    } else if (invite != null) {
                        scannedP2pInvite = null
                        scannedSsid = invite.ssid
                        scannedPassword = invite.password
                        scannedIp = invite.host
                        scannedSecurityType = invite.securityType
                        scannerPageOpen = false
                        setStatus("QR terbaca. Menghubungkan ke Sharing Area...")
                        connectToSharingArea()
                    } else {
                        autoSendAfterInitialJoin = false
                        setStatus("QR itu bukan undangan eShare. Scan QR dari Host Sharing Area.")
                    }
                }
                .addOnCanceledListener {
                    autoSendAfterInitialJoin = false
                    setStatus("Scan dibatalkan.")
                }
                .addOnFailureListener { e ->
                    autoSendAfterInitialJoin = false
                    setStatus("Scan gagal: ${e.message}. Coba pindai QR eShare lagi.")
                }        } catch (e: Exception) {
            autoSendAfterInitialJoin = false
            setStatus("Scanner tidak tersedia: ${e.message}.")
        }
    }


    private fun updateFileText() {
        if (selectedUris.isEmpty()) return
        // Jangan memanggil DocumentsProvider dari UI thread. Nama URI cukup untuk
        // identifikasi antrean; ukuran dan MIME diambil di worker saat tombol Kirim.
        val lines = selectedUris.map { uri ->
            uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "file.bin" } ?: "file.bin"
        }
        Log.d("eShare-Files", "Selected files: ${lines.joinToString("; ")}")
    }

    private fun beginJoinArea() {
        autoSendAfterInitialJoin = false
        if (sharingSession?.isConnected() == true) {
            showSharingAreaPage()
            return
        }
        showQrScannerPage("Menyiapkan pemindai QR Sharing Area...")
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifiManager.isWifiEnabled) {
            pendingScanAfterWifi = true
            setStatus("Wi-Fi belum aktif. Aktifkan Wi-Fi; eShare akan membuka pemindai QR otomatis.")
            try { startActivity(Intent(Settings.Panel.ACTION_WIFI)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            return
        }
        showQrScannerPage("Memindai QR Sharing Area...")
        scanQr()
    }

    private fun sendFiles() {
        if (selectedUris.isEmpty()) {
            setStatus("Pilih file dulu bro.")
            return
        }
        if (sharingSession?.isConnected() == true) {
            doSendOnSession()
            return
        }
        val ssid = scannedSsid
        val pass = scannedPassword
        val ip = scannedIp
        val p2pInvite = scannedP2pInvite
        if (p2pInvite == null && (ssid.isEmpty() || ip.isEmpty() || (pass.isEmpty() && scannedSecurityType != 0))) {
            setStatus("Scan QR perangkat di Sharing Area terlebih dahulu.")
            return
        }
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifiManager.isWifiEnabled) {
            pendingSendAfterWifi = true
            setStatus("Wi-Fi HP pengirim mati. Aktifkan Wi-Fi melalui panel Android; eShare akan melanjutkan otomatis saat kembali.")
            try {
                startActivity(Intent(Settings.Panel.ACTION_WIFI))
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                } catch (e: Exception) {
                    pendingSendAfterWifi = false
                    setStatus("Tidak bisa membuka pengaturan Wi-Fi: ${e.message}")
                }
            }
            return
        }
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            sendPermissionLauncher.launch(arrayOf(permission))
            return
        }

        // Urutan percobaan join mengikuti tipe keamanan dari QR.
        // Kalau percobaan pertama gagal, otomatis coba tipe satunya.
        // Satu QR = satu permintaan koneksi Android. Jangan mencoba beberapa
        // security mode berantai karena setiap request dapat memicu dialog sistem baru.
        if (p2pInvite != null) {
            connectToSharingArea()
            return
        }
        val attempts = listOf(when (scannedSecurityType) {
            0 -> "OPEN"
            1 -> "WPA2"
            2 -> "WPA2" // transition mode juga menerima klien WPA2
            3 -> "WPA3"
            4, 5 -> "OWE"
            else -> "WPA2"
        })
        setProgress(0, "")
        tryJoin(ssid, pass, ip, attempts, index = 0)
    }

    // IP di QR bisa basi atau salah ambil interface. Gateway dan DHCP server
    // dari jaringan hotspot yang baru di-join adalah IP HP penerima yang
    // sebenarnya, jadi itu dicoba duluan sebelum IP QR.
    private fun candidateHostIps(network: Network, qrIp: String): List<String> {
        val connectivityManager =
            getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        var gateway: String? = null
        var dhcpServer: String? = null
        var ownIp: String? = null
        for (i in 0 until 10) {
            val linkProperties = try {
                connectivityManager.getLinkProperties(network)
            } catch (_: Exception) {
                null
            }
            if (linkProperties != null) {
                gateway = linkProperties.routes
                    .firstOrNull {
                        it.isDefaultRoute && it.gateway?.let { gateway ->
                            gateway.hostAddress != "0.0.0.0"
                        } == true
                    }
                    ?.gateway?.hostAddress
                dhcpServer = if (Build.VERSION.SDK_INT >= 30) {
                    linkProperties.dhcpServerAddress?.hostAddress
                } else {
                    null
                }
                ownIp = linkProperties.linkAddresses
                    .firstOrNull { it.address is Inet4Address }
                    ?.address?.hostAddress
                if (gateway != null || dhcpServer != null) break
            }
            try { Thread.sleep(300) } catch (_: Exception) {}
        }
        fun subnetOne(ip: String?): String? {
            val parts = ip?.split(".") ?: return null
            if (parts.size != 4) return null
            return parts[0] + "." + parts[1] + "." + parts[2] + ".1"
        }
        val candidates = listOfNotNull(
            gateway, dhcpServer, qrIp, subnetOne(ownIp), subnetOne(qrIp)
        ).filter {
            it.isNotBlank() && it.contains(".") && it != ownIp && it != "0.0.0.0"
        }.distinct()
        Log.i(
            "eShare-WiFi",
            "Host candidates=$candidates ownIp=$ownIp qrIp=$qrIp gateway=$gateway dhcp=$dhcpServer"
        )
        return if (candidates.isEmpty()) listOf(qrIp) else candidates
    }

    private fun tryJoin(ssid: String, pass: String, ip: String, attempts: List<String>, index: Int) {
        unregisterNetworkCallback()
        val attemptGeneration = joinAttemptGeneration
        connectionAttemptActive = true
        sending = true
        sendStarted = false
        val attempt = attempts[index]
        setStatus("Menghubungkan ke hotspot penerima, percobaan ${index + 1}/${attempts.size} " +
            "($attempt)... Setujui permintaan koneksi Wi-Fi Android jika muncul.")

        val builder = WifiNetworkSpecifier.Builder().setSsid(ssid)
        when (attempt) {
            "WPA3" -> builder.setWpa3Passphrase(pass)
            "WPA2" -> builder.setWpa2Passphrase(pass)
            "OWE" -> builder.setIsEnhancedOpen(true)
            "OPEN" -> builder.setIsEnhancedOpen(false)
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(builder.build())
            .build()

        val connectivityManager =
            getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (attemptGeneration != joinAttemptGeneration || networkCallback !== this) return
                if (sendStarted) return
                val capabilities = connectivityManager.getNetworkCapabilities(network)
                val wifiTransport = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                val wifiInfo = capabilities?.transportInfo as? android.net.wifi.WifiInfo
                val actualSsid = wifiInfo?.ssid?.trim('"')
                val expectedNetwork = EShareWifiJoinPolicy.isExpectedNetwork(
                    wifiTransport, actualSsid, ssid
                )
                if (!expectedNetwork) {
                    Log.e("eShare-WiFi", "Rejected network: wifi=$wifiTransport, expectedSsid=$ssid, actualSsid=$actualSsid, attempt=$attempt")
                    try { connectivityManager.unregisterNetworkCallback(this) } catch (_: Exception) {}
                    if (networkCallback === this) networkCallback = null
                    if (index + 1 < attempts.size) {
                        tryJoin(ssid, pass, ip, attempts, index + 1)
                    } else {
                        connectionAttemptActive = false
                        sending = false
                        setStatus("Android memberi jaringan yang bukan hotspot eShare atau SSID tidak cocok. Pastikan QR berasal dari sesi penerima yang masih aktif, lalu scan ulang.")
                    }
                    return
                }
                sendStarted = true
                Log.i("eShare-WiFi", "Validated receiver network: ssid=$actualSsid, security=$attempt, wifi=$wifiTransport")
                setStatus("Hotspot terverifikasi. Membuka sesi Sharing Area...")
                Thread {
                    try {
                        localDeviceLabel = localDeviceIdentity()
                        val candidates = candidateHostIps(network, ip)
                        var session: SharingSession? = null
                        var lastError: Exception? = null
                        for (candidateIp in candidates) {
                            try {
                                setStatus("Membuka sesi Sharing Area ke $candidateIp...")
                                session = SharingSession.join(
                                    network, candidateIp, PORT, createSessionListener(attemptGeneration),
                                    localDeviceLabel
                                )
                                scannedIp = candidateIp
                                break
                            } catch (e: Exception) {
                                lastError = e
                                Log.e("eShare-WiFi", "Join ke $candidateIp gagal: ${e.message}")
                            }
                        }
                        if (session == null) {
                            throw IOException(
                                "Tidak bisa connect ke penerima, sudah dicoba " +
                                    candidates.joinToString() +
                                    ". Terakhir: ${lastError?.message}"
                            )
                        }
                        if (attemptGeneration != joinAttemptGeneration || isFinishing || isDestroyed) {
                            session.disconnect()
                            return@Thread
                        }
                        sharingSession = session
                        runOnUiThread {
                            showSharingAreaPage()
                            setStatus("Berhasil bergabung ke Sharing Area. Kedua HP bisa saling kirim dan menerima.")
                            requestNotificationPermissionIfNeeded()
                        }
                        connectionAttemptActive = false
                        sending = false
                        if (autoSendAfterInitialJoin && selectedUris.isNotEmpty()) { autoSendAfterInitialJoin = false; chooseTransferRecipient() }
                    } catch (e: Exception) {
                        if (attemptGeneration == joinAttemptGeneration) {
                            connectionAttemptActive = false
                            sending = false
                            unregisterNetworkCallback()
                            runOnUiThread { setStatus("Gagal masuk Sharing Area: ${e.message}") }
                        }
                    }
                }.start()
            }

            override fun onUnavailable() {
                if (attemptGeneration != joinAttemptGeneration || networkCallback !== this) return
                if (sendStarted) return
                if (index + 1 < attempts.size) {
                    setStatus("Join via $attempt gagal, coba ${attempts[index + 1]}...")
                    tryJoin(ssid, pass, ip, attempts, index + 1)
                } else {
                    connectionAttemptActive = false
                    sending = false
                    unregisterNetworkCallback()
                    setStatus("Android tidak berhasil bergabung ke hotspot '$ssid'. Pastikan QR masih aktif dan izinkan popup koneksi Wi-Fi Android. Coba scan QR ulang.")
                }
            }
        }
        networkCallback = callback
        try {
            connectivityManager.requestNetwork(request, callback, 45_000)
        } catch (e: Exception) {
            // requestNetwork dapat gagal secara sinkron setelah callback dipasang.
            // Cabut callback dan invalidasi generasi agar callback terlambat diabaikan.
            unregisterNetworkCallback()
            connectionAttemptActive = false
            sending = false
            setStatus("Gagal request jaringan Wi-Fi ($attempt): ${e.message}")
        }
    }

    private fun requestActiveSendCancellation() {
        // Per-transfer token tidak pernah di-reset; provider open yang terlambat
        // tetap mengetahui bahwa operasi asalnya sudah dibatalkan.
        sendCancelled = true
        val activeSession = outgoingTransferRuntime.cancel()
        if (activeSession === sharingSession) sharingSession = null
    }

    private fun cancelActiveSend() {
        if (!sending) return
        requestActiveSendCancellation()
        showSharingAreaPage()
        setStatus("Pengiriman dibatalkan. Menutup sesi transfer...")
    }

    private fun hasAnyTransferPeer(): Boolean =
        if (receiving) hostSessions.any { it.isConnected() } else sharingSession?.isConnected() == true

    private fun chooseTransferRecipient() {
        if (receiving) {
            val peers = hostSessions.filter { it.isConnected() }.toList()
            if (peers.isEmpty()) {
                setStatus("Belum ada perangkat aktif untuk menerima file.")
                return
            }
            // Jika hanya ada satu penerima, langsung kirim tanpa dialog pilihan.
            if (peers.size == 1) {
                val target = peers.first()
                if (target.isConnected()) doSendOnSession(directSession = target)
                else setStatus("Perangkat tujuan sudah terputus. Coba lagi.")
                return
            }
            val labels = peers.map { it.remotePeerName.ifBlank { "Perangkat" } }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Kirim ke perangkat")
                .setItems(labels) { _, which ->
                    val target = peers.getOrNull(which)
                    if (target != null && target.isConnected()) doSendOnSession(directSession = target)
                    else setStatus("Perangkat tujuan sudah terputus. Pilih penerima lagi.")
                }
                .setNegativeButton("Batal", null)
                .show()
        } else {
            val members = sharingMembers.filter { it.id.isNotBlank() }.toList()
            if (members.isEmpty()) {
                setStatus("Daftar anggota belum diterima. Tunggu sebentar lalu coba lagi.")
                return
            }
            // Daftar anggota di HP yang bergabung sudah mengecualikan HP sendiri.
            if (members.size == 1) {
                val target = members.first()
                if (sharingSession?.isConnected() == true) {
                    doSendOnSession(targetPeerId = target.id)
                } else {
                    setStatus("Koneksi pengirim terputus. Sambungkan ulang Sharing Area.")
                }
                return
            }
            val labels = members.map { if (it.id == "host") "${it.name} (pemilik area)" else it.name }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Kirim ke perangkat")
                .setItems(labels) { _, which ->
                    val target = members.getOrNull(which)
                    val active = sharingSession
                    if (target != null && active?.isConnected() == true) {
                        doSendOnSession(targetPeerId = target.id)
                    } else {
                        setStatus("Koneksi pengirim terputus. Sambungkan ulang Sharing Area.")
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }
    }

    private fun doSendOnSession(targetPeerId: String? = null, directSession: SharingSession? = null) {
        if (sending || outgoingTransferRuntime.isSending) return
        val session = directSession ?: sharingSession
        if (session == null || !session.isConnected()) {
            setStatus("Sharing Area belum terhubung. Scan QR perangkat lain terlebih dahulu.")
            return
        }
        // Snapshot antrean sebelum worker mengambil alih. Runtime aplikasi
        // menjaga worker dan stream tetap hidup saat Activity dibuat ulang.
        val urisToSend = selectedUris.toList()
        if (urisToSend.isEmpty()) return
        val transferTimestamp = System.currentTimeMillis()
        val transferBatchId = pendingSendBatchId
        val recipientName = directSession?.remotePeerName?.takeIf { it.isNotBlank() }
            ?: sharingMembers.firstOrNull { it.id == (targetPeerId ?: "host") }?.name
            ?: "Perangkat tujuan"
        selectedUris.clear()
        autoSendAfterInitialJoin = false
        sendCancelled = false
        sending = true
        setProgress(0, "Menyalin ${urisToSend.size} file...")
        showSharingAreaPage()

        val started = outgoingTransferRuntime.start(
            EShareOutgoingTransferRuntime.Request(
                session = session,
                uris = urisToSend,
                targetPeerId = targetPeerId,
                senderName = localDeviceLabel,
                recipientName = recipientName,
                transferTimestamp = transferTimestamp,
                batchId = transferBatchId,
                directSession = directSession != null
            )
        )
        if (!started) {
            sending = connectionAttemptActive
            selectedUris.clear()
            selectedUris.addAll(urisToSend)
            setProgress(0, "")
            setStatus("Pengiriman belum dapat dimulai. Periksa koneksi Sharing Area lalu coba lagi.")
        } else {
            requestNotificationPermissionIfNeeded()
        }
    }

    private fun connectToSharingArea() {
        val ssid = scannedSsid
        val pass = scannedPassword
        val ip = scannedIp
        val p2pInvite = scannedP2pInvite
        if (p2pInvite == null && (ssid.isEmpty() || ip.isEmpty() || (pass.isEmpty() && scannedSecurityType != 0))) {
            setStatus("QR tidak lengkap. Scan QR Sharing Area lagi.")
            return
        }
        if (sharingSession?.isConnected() == true) return
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifiManager.isWifiEnabled) {
            pendingJoinAfterWifi = true
            setStatus("Aktifkan Wi-Fi untuk menyambungkan kembali ke Sharing Area.")
            try { startActivity(Intent(Settings.Panel.ACTION_WIFI)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            return
        }
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES
            else Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            pendingJoinAfterPermission = true
            sendPermissionLauncher.launch(arrayOf(permission))
            return
        }
        if (p2pInvite != null) {
            joinP2pArea(p2pInvite)
            return
        }
        joinNetworkOnly(ssid, pass, ip)
    }

    private fun joinP2pArea(invite: EShareP2pInvitePayload.Invite) {
        unregisterNetworkCallback()
        val attemptGeneration = ++joinAttemptGeneration
        connectionAttemptActive = true
        sending = true
        sendStarted = false
        setStatus("Menghubungkan ke Sharing Area Wi-Fi Direct...")
        appRuntime.p2pController.join(invite, object : EShareP2pController.Listener {
            override fun onState(message: String) {
                if (attemptGeneration == joinAttemptGeneration) setStatus(message)
            }

            override fun onConnected(link: EShareP2pController.Link) {
                if (attemptGeneration != joinAttemptGeneration) return
                if (link.isGroupOwner) {
                    onFailed("P2P_WRONG_ROLE", "Perangkat ini terhubung sebagai Group Owner, bukan pengirim.")
                    return
                }
                setStatus("Wi-Fi Direct terhubung (${link.bandLabel}). Membuka jalur transfer...")
                Thread {
                    try {
                        localDeviceLabel = localDeviceIdentity()
                        val session = SharingSession.joinP2p(
                            link.groupOwnerAddress,
                            invite.port,
                            createSessionListener(attemptGeneration),
                            localDeviceLabel
                        )
                        if (attemptGeneration != joinAttemptGeneration || isFinishing || isDestroyed) {
                            session.disconnect()
                            return@Thread
                        }
                        sharingSession = session
                        scannedIp = link.groupOwnerAddress.hostAddress ?: ""
                        runOnUiThread {
                            showSharingAreaPage()
                            setStatus("Berhasil bergabung ke Sharing Area. Kedua HP bisa saling kirim dan menerima.")
                            requestNotificationPermissionIfNeeded()
                        }
                        connectionAttemptActive = false
                        sending = false
                        if (autoSendAfterInitialJoin && selectedUris.isNotEmpty()) {
                            autoSendAfterInitialJoin = false
                            chooseTransferRecipient()
                        }
                    } catch (error: Exception) {
                        if (attemptGeneration == joinAttemptGeneration) {
                            connectionAttemptActive = false
                            sending = false
                            appRuntime.p2pController.stop()
                            runOnUiThread {
                                setStatus("Gagal membuka koneksi Wi-Fi Direct: ${error.message}")
                            }
                        }
                    }
                }.start()
            }

            override fun onFailed(code: String, message: String) {
                if (attemptGeneration != joinAttemptGeneration) return
                connectionAttemptActive = false
                sending = false
                appRuntime.p2pController.stop()
                sharingSession?.disconnect()
                sharingSession = null
                runOnUiThread { setStatus(message) }
                EShareDiagnosticLog.record("p2p-join", "${code}: ${message}")
            }
        })
    }

    private fun joinNetworkOnly(ssid: String, pass: String, ip: String) {
        // QR sudah membawa tipe keamanan hotspot. Gunakan satu request saja:
        // fallback berantai membuat Android memunculkan dialog join berulang.
        val attempts = EShareWifiJoinPolicy.attemptsFor(scannedSecurityType)
        tryJoin(ssid, pass, ip, attempts, 0)
    }

    // Satu pintu cleanup untuk semua resource mode pengirim sebelum mode penerima dimulai.
    private fun releaseSenderResources() {
        try { senderSocket?.close() } catch (_: Exception) {}
        senderSocket = null
        sharingSession?.disconnect()
        sharingSession = null
        unregisterNetworkCallback()
        try {
            val connectivityManager =
                getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            connectivityManager.bindProcessToNetwork(null)
        } catch (_: Exception) {}
        sendStarted = false
    }

    private fun unregisterNetworkCallback() {
        joinAttemptGeneration++
        val callback = networkCallback ?: return
        networkCallback = null
        try {
            val connectivityManager =
                getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            connectivityManager.unregisterNetworkCallback(callback)
        } catch (_: Exception) {}
    }

    // ---------- Util ----------

    private fun makeQrBitmap(payload: String): Bitmap {
        val size = 720
        val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

}