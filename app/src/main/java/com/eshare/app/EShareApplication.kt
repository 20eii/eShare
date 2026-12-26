package com.eshare.app

import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-scoped owner for live peer sessions. Activity instances only expose
 * the current state to their UI; recreating a screen does not replace this owner.
 */
internal class EShareApplication : Application() {
    val sessionRegistry = EShareSessionRegistry<SharingSession>()
    val outgoingSendControl = EShareOutgoingSendControl()
    val hostRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { EShareHostRuntime(this, sessionRegistry) }
    val p2pController by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { EShareP2pController(this) }
    val outgoingTransferRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareOutgoingTransferRuntime(
            this,
            outgoingSendControl,
            incomingTransferRuntime.receivedFiles,
            incomingTransferRuntime.transferIdCounter
        )
    }
    val incomingTransferRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareIncomingTransferRuntime(this, sessionRegistry)
    }
    val sessionListenerBridge by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EShareSessionListenerBridge(
            incomingFileHandler = { name, mime, size, input ->
                incomingTransferRuntime.handleIncomingFile(
                    name, mime, size, input, "Perangkat", "Perangkat", System.currentTimeMillis()
                )
            },
            incomingFileFromHandler = { session, name, mime, size, input ->
                incomingTransferRuntime.handleIncomingFileFrom(session, name, mime, size, input)
            },
            hostSessions = sessionRegistry.hostSessions,
            application = this
        )
    }
    private val foregroundTasks = ConcurrentHashMap<String, String>()
    private var lastForegroundNotificationAt = 0L

    /**
     * A task key is independently owned by its runtime, so concurrent host,
     * send and receive work cannot stop the foreground service prematurely.
     */
    @Synchronized
    fun setForegroundTask(key: String, message: String) {
        foregroundTasks[key] = message
        refreshForegroundService()
    }

    @Synchronized
    fun updateForegroundTask(key: String, message: String) {
        if (!foregroundTasks.containsKey(key)) return
        foregroundTasks[key] = message
        val now = SystemClock.elapsedRealtime()
        // Progress callbacks can arrive many times per second; coalesce notification
        // updates to keep Android's notification pipeline responsive.
        if (now - lastForegroundNotificationAt >= 750L) {
            lastForegroundNotificationAt = now
            refreshForegroundService()
        }
    }

    @Synchronized
    fun clearForegroundTask(key: String) {
        foregroundTasks.remove(key)
        refreshForegroundService()
    }

    private fun refreshForegroundService() {
        val intent = Intent(this, EShareForegroundService::class.java)
        if (foregroundTasks.isEmpty()) {
            // stopService() is allowed while the app is backgrounded; starting a
            // regular service just to stop the FGS can be rejected on Android 8+.
            runCatching { stopService(intent) }.onFailure {
                EShareDiagnosticLog.record("foreground-service", "Unable to stop foreground service", it)
            }
        } else {
            val priority = mapOf("incoming" to 0, "outgoing" to 1, "host" to 2)
            val liveMessage = foregroundTasks.entries
                .sortedWith(compareBy<Map.Entry<String, String>> { priority[it.key.substringBefore(':')] ?: 3 }
                    .thenBy { it.key })
                .map { it.value.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)
                .joinToString("\n")
                .ifBlank { "Menjaga koneksi dan transfer tetap aktif" }
            intent.putExtra(EShareForegroundService.EXTRA_MESSAGE, liveMessage)
            runCatching { ContextCompat.startForegroundService(this, intent) }.onFailure {
                EShareDiagnosticLog.record("foreground-service", "Unable to start foreground service", it)
            }
        }
    }

}

/**
 * Thread-safe registry shared by every Activity instance in this process.
 * The primary joined session and host peer set have one process-level owner.
 */
internal class EShareSessionRegistry<T : Any> {
    @Volatile
    var primarySession: T? = null

    val hostSessions: MutableSet<T> = ConcurrentHashMap.newKeySet()
}
