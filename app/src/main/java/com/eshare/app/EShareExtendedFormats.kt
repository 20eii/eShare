package com.eshare.app
import android.text.Html
import java.io.File
import java.util.zip.ZipFile
internal object EShareExtendedFormats {
 fun readOffice(file: File): String {
  ZipFile(file).use { zip ->
   if (file.extension.equals("xlsx", true)) {
    val shared = readSharedStrings(zip)
    val sheets = zip.entries().asSequence()
     .filter { it.name.matches(Regex("xl/worksheets/sheet[0-9]+\\.xml")) }
     .sortedBy { it.name.substringAfter("sheet").substringBefore(".").toIntOrNull() ?: 0 }
     .toList()
    if (sheets.isEmpty()) return "Lembar kerja XLSX tidak ditemukan atau file rusak."
    return sheets.mapIndexed { index, entry ->
     val rows = zip.getInputStream(entry).use { input ->
      val parser = android.util.Xml.newPullParser()
      parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
      parser.setInput(input, "UTF-8")
      val outputRows = mutableListOf<String>()
      var rowValues: MutableList<String>? = null
      var cellType = ""
      var cellValue = StringBuilder()
      var inCell = false
      var inValue = false
      var inInlineText = false
      var event = parser.eventType
      while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
       when (event) {
        org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
         "row" -> rowValues = mutableListOf()
         "c" -> {
          inCell = true
          cellType = parser.getAttributeValue(null, "t").orEmpty()
          cellValue = StringBuilder()
         }
         "v" -> if (inCell) inValue = true
         "t" -> if (inCell && cellType == "inlineStr") inInlineText = true
        }
        org.xmlpull.v1.XmlPullParser.TEXT,
        org.xmlpull.v1.XmlPullParser.CDSECT -> {
         if (inCell && (inValue || inInlineText)) cellValue.append(parser.text)
        }
        org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
         "v" -> inValue = false
         "t" -> inInlineText = false
         "c" -> {
          val raw = cellValue.toString()
          val value = when (cellType) {
           "s" -> shared.getOrNull(raw.toIntOrNull() ?: -1).orEmpty()
           "inlineStr" -> raw
           "b" -> if (raw == "1") "TRUE" else "FALSE"
           else -> raw
          }
          rowValues?.add(value)
          inCell = false
          inValue = false
          inInlineText = false
         }
         "row" -> {
          outputRows.add(rowValues.orEmpty().joinToString("  |  "))
          rowValues = null
         }
        }
       }
       event = parser.next()
      }
      outputRows
     }
     "Sheet " + (index + 1) + "\n" + rows.joinToString("\n")
    }.joinToString("\n\n").trim().ifBlank { "Spreadsheet tidak berisi data yang dapat ditampilkan." }
   }
   val targets = when (file.extension.lowercase()) {
    "docx" -> listOf("word/document.xml")
    "pptx" -> zip.entries().asSequence()
     .filter { it.name.matches(Regex("ppt/slides/slide[0-9]+\\.xml")) }
     .sortedBy { it.name.substringAfter("slide").substringBefore(".").toIntOrNull() ?: 0 }
     .map { it.name }.toList()
    else -> emptyList()
   }
   if (targets.isEmpty()) return "Format Office lama perlu aplikasi Office eksternal."
   val chunks = targets.mapNotNull { name ->
    zip.getEntry(name)?.let { entry ->
     zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
   }
   if (chunks.isEmpty()) return "Konten dokumen tidak ditemukan atau file rusak."
   return chunks.joinToString("\n\n") { xmlToText(it) }.trim()
    .ifBlank { "Dokumen tidak berisi teks yang dapat ditampilkan." }
  }
 }

 private fun readSharedStrings(zip: ZipFile): List<String> {
  val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
  return zip.getInputStream(entry).use { input ->
   val parser = android.util.Xml.newPullParser()
   parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
   parser.setInput(input, "UTF-8")
   val values = mutableListOf<String>()
   var insideString = false
   var insideText = false
   var current = StringBuilder()
   var event = parser.eventType
   while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
    when (event) {
     org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
      "si" -> {
       insideString = true
       current = StringBuilder()
      }
      "t" -> if (insideString) insideText = true
     }
     org.xmlpull.v1.XmlPullParser.TEXT,
     org.xmlpull.v1.XmlPullParser.CDSECT -> if (insideString && insideText) current.append(parser.text)
     org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
      "t" -> insideText = false
      "si" -> {
       values.add(current.toString())
       insideString = false
       insideText = false
      }
     }
    }
    event = parser.next()
   }
   values
  }
 }
 fun readTarListing(file: File): String {
  val buffered = java.io.BufferedInputStream(file.inputStream())
  val input: java.io.InputStream = if (file.name.lowercase().endsWith(".gz") || file.name.lowercase().endsWith(".tgz"))
   java.util.zip.GZIPInputStream(buffered) else buffered
  input.use { stream ->
   val header = ByteArray(512)
   val entries = mutableListOf<String>()
   while (true) {
    var offset = 0
    while (offset < 512) {
     val count = stream.read(header, offset, 512 - offset)
     if (count < 0) break
     offset += count
    }
    if (offset == 0 || offset < 512 || header.all { it == 0.toByte() }) break
    fun field(start: Int, length: Int): String = String(header, start, length, Charsets.UTF_8).trimEnd('\u0000', ' ')
    val name = field(0, 100)
    val prefix = field(345, 155)
    val fullName = if (prefix.isBlank()) name else prefix + "/" + name
    val size = field(124, 12).trim().toLongOrNull(8)?.coerceAtLeast(0L) ?: 0L
    val type = header[156].toInt().toChar()
    if (fullName.isNotBlank()) entries.add((if (type == '5') "[Folder] " else "[File]   ") + fullName + if (type == '5') "" else "  •  " + size + " byte")
    var remaining = ((size + 511L) / 512L) * 512L
    while (remaining > 0) {
     val skipped = stream.skip(remaining)
     if (skipped <= 0) {
      if (stream.read() < 0) break
      remaining--
     } else remaining -= skipped
    }
   }
   return entries.joinToString("\n").ifBlank { "Arsip TAR kosong atau formatnya tidak valid." }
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
