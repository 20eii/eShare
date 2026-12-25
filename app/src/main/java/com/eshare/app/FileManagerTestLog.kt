package com.eshare.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local File Manager QA checklist. Results and notes stay on this device
 * until the user explicitly shares the report.
 */
internal object FileManagerTestLog {
    private const val PREFS = "eshare_file_manager_test"
    private const val KEY_NOTES = "notes"
    private val tests = listOf(
        "Grid 4 — tap semua ikon, termasuk area antar-kolom",
        "Grid 2 — tap item dan scroll naik/turun",
        "List — swipe ke kanan untuk memilih file",
        "List — tap nama/ikon untuk membuka file atau folder",
        "List — tekan lama untuk masuk mode seleksi",
        "Refresh — tidak ada tap susulan atau ghost touch",
        "Scroll cepat — item tidak tertukar, lompat, atau bertumpuk",
        "Hapus file — tidak ada ghost touch setelah dialog progres ditutup",
        "Seleksi tengah/bawah — posisi scroll tidak meloncat ke atas",
        "Chip filter ujung — posisi horizontal tetap setelah memilih",
        "Salin/tempel — layar File Manager tetap terbuka dan progres bertambah",
        "Long press APK/ZIP — hanya satu menu, tanpa bottom bar ganda"
    )
    private val statuses = listOf("Belum dites", "LULUS", "BUG")

    fun show(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        panel.addView(TextView(context).apply {
            text = "Checklist pengujian File Manager"
            textSize = 17f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        panel.addView(TextView(context).apply {
            text = "Jalankan tiap tes di HP. Pilih LULUS atau BUG, lalu tulis detail jika ada masalah."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(5), 0, dp(12))
        })

        val scroll = ScrollView(context).apply {
            isFillViewport = false
            layoutParams = LinearLayout.LayoutParams(-1, dp(370))
        }
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val spinners = mutableListOf<Spinner>()
        tests.forEachIndexed { index, title ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(9), 0, dp(8))
            }
            row.addView(TextView(context).apply {
                text = "${index + 1}. $title"
                textSize = 13f
                setTextColor(Color.WHITE)
            })
            val spinner = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, statuses)
                val saved = prefs.getString("status_$index", statuses[0]) ?: statuses[0]
                setSelection(statuses.indexOf(saved).coerceAtLeast(0), false)
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                        prefs.edit().putString("status_$index", statuses[position]).apply()
                    }
                }
            }
            spinners += spinner
            row.addView(spinner)
            list.addView(row)
            if (index != tests.lastIndex) {
                list.addView(View(context).apply {
                    setBackgroundColor(Color.rgb(55, 68, 61))
                    layoutParams = LinearLayout.LayoutParams(-1, dp(1))
                })
            }
        }
        scroll.addView(list)
        panel.addView(scroll)

        panel.addView(TextView(context).apply {
            text = "Catatan bug / kondisi HP"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(5))
        })
        val notes = EditText(context).apply {
            setText(prefs.getString(KEY_NOTES, "").orEmpty())
            hint = "Contoh: Grid 4, ikon kolom kanan membuka file sebelah..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            textSize = 13f
            gravity = Gravity.TOP or Gravity.START
            minLines = 3
            maxLines = 5
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.rgb(28, 39, 33))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    prefs.edit().putString(KEY_NOTES, s?.toString().orEmpty()).apply()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        panel.addView(notes)

        val dialog = AlertDialog.Builder(context)
            .setView(panel)
            .setNegativeButton("Tutup", null)
            .setNeutralButton("Reset", null)
            .setPositiveButton("Bagikan log", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                prefs.edit().putString(KEY_NOTES, notes.text.toString()).apply()
                val report = buildReport(context, prefs)
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "eShare — Hasil Tes File Manager")
                    putExtra(Intent.EXTRA_TEXT, report)
                }, "Kirim log tes"))
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle("Reset hasil tes?")
                    .setMessage("Semua status dan catatan tes akan dikosongkan.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Reset") { _, _ ->
                        prefs.edit().clear().apply()
                        dialog.dismiss()
                        show(context)
                    }
                    .show()
            }
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.background_dark)
    }

    private fun buildReport(context: Context, prefs: android.content.SharedPreferences): String {
        val passed = tests.count { prefs.getString("status_${tests.indexOf(it)}", statuses[0]) == "LULUS" }
        val failed = tests.count { prefs.getString("status_${tests.indexOf(it)}", statuses[0]) == "BUG" }
        return buildString {
            appendLine("eShare — HASIL TES FILE MANAGER")
            appendLine("Versi: ${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "tidak diketahui"}")
            appendLine("Perangkat: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Waktu laporan: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
            appendLine("Ringkasan: $passed LULUS • $failed BUG • ${tests.size - passed - failed} belum dites")
            appendLine()
            tests.forEachIndexed { index, title ->
                val status = prefs.getString("status_$index", statuses[0]) ?: statuses[0]
                appendLine("${index + 1}. [$status] $title")
            }
            appendLine()
            appendLine("CATATAN:")
            appendLine(prefs.getString(KEY_NOTES, "").orEmpty().ifBlank { "(tidak ada)" })
        }
    }
}
