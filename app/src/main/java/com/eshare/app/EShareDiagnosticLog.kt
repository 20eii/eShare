package com.eshare.app

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal object EShareDiagnosticLog {
    private const val PREFS = "eshare_diagnostics"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_CHARS = 48_000
    private const val FLUSH_DELAY_MS = 250L
    private val lock = Any()
    private val pendingEntries = ConcurrentLinkedQueue<String>()
    private val flushScheduled = AtomicBoolean(false)
    private val writer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "eShare-diagnostic-writer").apply { isDaemon = true }
    }
    @Volatile private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        record("app", "Diagnostic journal initialized")
    }

    /**
     * Keep diagnostics off the transfer reader/writer threads. Previously every
     * sample synchronously read, concatenated and rewrote the complete journal
     * in SharedPreferences, adding disk and string-copy work to the TCP hot path.
     */
    fun record(event: String, detail: String, error: Throwable? = null) {
        if (appContext == null) return
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val stack = error?.let { throwable ->
            "\n${throwable.javaClass.name}: ${throwable.message ?: "(no message)"}\n" +
                throwable.stackTrace.take(18).joinToString("\n") { frame -> "  at $frame" }
        }.orEmpty()
        pendingEntries.add("[$timestamp] [$event] $detail$stack\n")
        scheduleFlush()
    }

    private fun scheduleFlush() {
        if (flushScheduled.compareAndSet(false, true)) {
            writer.schedule({ flushPending() }, FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
        }
    }

    private fun flushPending() {
        synchronized(lock) {
            val batch = StringBuilder()
            while (true) {
                val entry = pendingEntries.poll() ?: break
                batch.append(entry)
            }
            val context = appContext
            if (batch.isNotEmpty() && context != null) {
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val combined = prefs.getString(KEY_ENTRIES, "").orEmpty() + batch
                val bounded = if (combined.length > MAX_CHARS) combined.takeLast(MAX_CHARS) else combined
                prefs.edit().putString(KEY_ENTRIES, bounded).apply()
            }
            flushScheduled.set(false)
            if (pendingEntries.isNotEmpty()) scheduleFlush()
        }
    }

    fun buildReport(context: Context): String {
        // Include the most recent samples even if their debounce window has not elapsed.
        flushPending()
        val app = context.applicationContext
        val entries = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ENTRIES, "").orEmpty()
        val generated = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("eShare diagnostic report")
            appendLine("App: ${app.packageName}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Generated: $generated")
            appendLine()
            appendLine("=== EVENT LOG ===")
            append(if (entries.isBlank()) "Belum ada log." else entries)
        }
    }

    fun clear(context: Context) {
        flushPending()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_ENTRIES).apply()
        record("app", "Diagnostic journal cleared")
    }
}
