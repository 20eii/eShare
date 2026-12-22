package com.eshare.app

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object EShareDiagnosticLog {
    private const val PREFS = "eshare_diagnostics"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_CHARS = 48_000
    private val lock = Any()
    @Volatile private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        record("app", "Diagnostic journal initialized")
    }

    fun record(event: String, detail: String, error: Throwable? = null) {
        val context = appContext ?: return
        val timestamp = synchronized(lock) { SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date()) }
        val stack = error?.let { throwable ->
            "\n${throwable.javaClass.name}: ${throwable.message ?: "(no message)"}\n" +
                throwable.stackTrace.take(18).joinToString("\n") { frame -> "  at $frame" }
        }.orEmpty()
        val line = "[$timestamp] [$event] $detail$stack\n"
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val combined = prefs.getString(KEY_ENTRIES, "").orEmpty() + line
            val bounded = if (combined.length > MAX_CHARS) combined.takeLast(MAX_CHARS) else combined
            prefs.edit().putString(KEY_ENTRIES, bounded).apply()
        }
    }

    fun buildReport(context: Context): String {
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
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_ENTRIES).apply()
        record("app", "Diagnostic journal cleared")
    }
}
