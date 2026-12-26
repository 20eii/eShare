package com.eshare.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps active eShare host and file-transfer work in Android's foreground-service
 * execution class. The actual sockets and streams remain owned by Application runtimes.
 */
internal class EShareForegroundService : Service() {

    private val notificationHandler = Handler(Looper.getMainLooper())
    private var activeMessage = "Menjaga koneksi dan transfer tetap aktif"
    private var pulseBright = true
    private var orbitRotation = 0f
    private var pulseRunning = false

    private val notificationPulse = object : Runnable {
        override fun run() {
            if (!pulseRunning) return
            pulseBright = !pulseBright
            orbitRotation = (orbitRotation + 45f) % 360f
            try {
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(activeMessage))
            } catch (_: SecurityException) {
                // Keep the foreground service alive if notification updates are restricted.
            }
            notificationHandler.postDelayed(this, PULSE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopNotificationPulse()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        activeMessage = intent?.getStringExtra(EXTRA_MESSAGE)
            ?.takeIf { it.isNotBlank() } ?: "Menjaga koneksi dan transfer tetap aktif"
        val notification = buildNotification(activeMessage)
        val serviceTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else 0

        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceTypes)
        startNotificationPulse()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopNotificationPulse()
        super.onDestroy()
    }

    private fun startNotificationPulse() {
        if (pulseRunning) return
        pulseRunning = true
        notificationHandler.postDelayed(notificationPulse, PULSE_INTERVAL_MS)
    }

    private fun stopNotificationPulse() {
        pulseRunning = false
        notificationHandler.removeCallbacks(notificationPulse)
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val content = RemoteViews(packageName, R.layout.eshare_notification_active).apply {
            setTextViewText(R.id.notification_title, "eShare sedang aktif")
            setTextViewText(R.id.notification_message, message)
            setFloat(R.id.notification_orbit_icon, "setRotation", orbitRotation)
            setInt(
                R.id.notification_activity_dot,
                "setImageAlpha",
                if (pulseBright) 255 else 112
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.eshare_ic_notification_orbit)
            .setContentTitle("eShare sedang aktif")
            .setContentText(message)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(content)
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setProgress(0, 0, true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Aktivitas berbagi file",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menampilkan status Sharing Area dan transfer file yang sedang berjalan."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_STOP = "com.eshare.app.action.STOP_FOREGROUND"
        const val EXTRA_MESSAGE = "com.eshare.app.extra.FOREGROUND_MESSAGE"
        private const val CHANNEL_ID = "eshare_active_transfer"
        private const val NOTIFICATION_ID = 5881
        private const val PULSE_INTERVAL_MS = 1_200L
    }
}
