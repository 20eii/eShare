package com.eshare.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps active eShare host and file-transfer work in Android's foreground-service
 * execution class. The actual sockets and streams remain owned by Application runtimes.
 */
internal class EShareForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val message = intent?.getStringExtra(EXTRA_MESSAGE)
            ?.takeIf { it.isNotBlank() } ?: "Menjaga koneksi dan transfer tetap aktif"
        val notification = buildNotification(message)
        val serviceTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else 0

        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceTypes)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.eshare_ic_notification_orbit)
            .setContentTitle("eShare sedang aktif")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            // Android menampilkan indikator aktivitas bergerak pada notifikasi aktif;
            // identitas visualnya memakai orbit eShare, bukan ikon upload generik.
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
    }
}
