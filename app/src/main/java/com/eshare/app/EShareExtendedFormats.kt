package com.eshare.app
import android.text.Html
import java.io.File
import java.util.zip.ZipFile
internal object EShareExtendedFormats {
 fun readOffice(file: File): String {
  ZipFile(file).use { zip ->
   val targets = when (file.extension.lowercase()) {
    "docx" -> listOf("word/document.xml")
    "xlsx" -> listOf("xl/sharedStrings.xml", "xl/worksheets/sheet1.xml")
    "pptx" -> zip.entries().asSequence().filter { it.name.matches(Regex("ppt/slides/slide[0-9]+\\.xml")) }.sortedBy { it.name.substringAfter("slide").substringBefore(".").toIntOrNull() ?: 0 }.map { it.name }.toList()
    else -> emptyList()
   }
   if (targets.isEmpty()) return "Format Office lama perlu aplikasi Office eksternal."
   val chunks = targets.mapNotNull { name -> zip.getEntry(name)?.let { e -> zip.getInputStream(e).bufferedReader(Charsets.UTF_8).use { it.readText() } } }
   if (chunks.isEmpty()) return "Konten dokumen tidak ditemukan atau file rusak."
   return chunks.joinToString("\n\n") { xmlToText(it) }.trim().ifBlank { "Dokumen tidak berisi teks yang dapat ditampilkan." }
  }
 }
 fun readEpub(file: File): String {
  ZipFile(file).use { zip ->
   val container = zip.getEntry("META-INF/container.xml") ?: return "Struktur EPUB tidak valid: container.xml tidak ditemukan."
   val containerXml = zip.getInputStream(container).bufferedReader().use { it.readText() }
   val opfPath = Regex("full-path=\"([^\"]+)\"").find(containerXml)?.groupValues?.get(1) ?: return "Daftar isi EPUB tidak ditemukan."
   val opf = zip.getEntry(opfPath) ?: return "Metadata EPUB tidak dapat dibaca."
   val opfXml = zip.getInputStream(opf).bufferedReader().use { it.readText() }
   val manifest = Regex("<item\\b([^>]+)>", RegexOption.IGNORE_CASE).findAll(opfXml).mapNotNull { m ->
    val attrs = m.groupValues[1]
    val id = Regex("\\bid=\"([^\"]+)\"").find(attrs)?.groupValues?.get(1)
    val href = Regex("\\bhref=\"([^\"]+)\"").find(attrs)?.groupValues?.get(1)
    if (id != null && href != null) id to href else null
   }.toMap()
   val spine = Regex("<itemref\\b[^>]*\\bidref=\"([^\"]+)\"[^>]*/?>", RegexOption.IGNORE_CASE).findAll(opfXml).mapNotNull { manifest[it.groupValues[1]] }.toList()
   val base = opfPath.substringBeforeLast("/", "")
   val paths = if (spine.isNotEmpty()) spine else manifest.values.toList()
   val text = paths.mapNotNull { href ->
    val entryPath = listOf(base, href).filter { it.isNotBlank() }.joinToString("/")
    val e = zip.getEntry(entryPath) ?: zip.getEntry(href) ?: return@mapNotNull null
    zip.getInputStream(e).bufferedReader(Charsets.UTF_8).use { it.readText() }
   }.map { htmlToText(it) }.filter { it.isNotBlank() }
   return text.joinToString("\n\n").ifBlank { "Bab EPUB tidak berisi teks yang dapat ditampilkan." }
  }
 }
 fun inspectPackage(file: File): String {
  ZipFile(file).use { zip ->
   val entries = zip.entries().asSequence().toList()
   val apks = entries.filter { it.name.endsWith(".apk", true) }
   val obb = entries.filter { it.name.contains("obb/", true) }
   return buildString {
    appendLine("Nama: ${file.name}")
    appendLine("Ukuran: ${file.length()} byte")
    appendLine("Isi arsip: ${entries.size} item")
    appendLine("File APK: ${apks.size}")
    if (obb.isNotEmpty()) appendLine("Data OBB: ${obb.size}")
    appendLine()
    appendLine("Daftar APK:")
    if (apks.isEmpty()) appendLine("Tidak ada file APK di dalam paket.") else apks.take(40).forEach { appendLine("• ${it.name}") }
    if (apks.size > 40) appendLine("… dan ${apks.size - 40} APK lainnya")
    appendLine()
    when (file.extension.lowercase()) {
     "aab" -> append("AAB tidak dapat dipasang langsung. Perlu dibuat APK menggunakan bundletool.")
     "apks" -> append("APKS dapat berisi beberapa split APK. Gunakan installer split yang kompatibel.")
     "xapk" -> append("XAPK dapat berisi APK dan data OBB. Gunakan installer XAPK yang kompatibel.")
    }
   }
  }
 }
 private fun xmlToText(xml: String): String = htmlToText(xml.replace(Regex("<[^>]+>"), " "))
 private fun htmlToText(source: String): String {
  val noCode = source.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
  val withBreaks = noCode.replace(Regex("(?i)</(p|div|h[1-6]|li|tr|br|section|article)>"), "\n")
  val plain = Html.fromHtml(withBreaks, Html.FROM_HTML_MODE_LEGACY).toString()
  return plain.replace(Regex("[ \\t]+"), " ").replace(Regex(" *\\n *"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
 }
}
