package com.eshare.app

import java.util.Locale

fun eshareFileKindLabel(name: String): String {
    return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
        "jpg", "jpeg", "png", "webp", "gif", "heic" -> "IMG"
        "mp4", "mkv", "mov", "3gp" -> "VID"
        "mp3", "m4a", "wav", "flac" -> "AUD"
        "apk", "aab", "xapk" -> "APK"
        "zip", "rar", "7z", "tar" -> "ZIP"
        "pdf" -> "PDF"
        "doc", "docx" -> "DOC"
        "xls", "xlsx" -> "XLS"
        "ppt", "pptx" -> "PPT"
        "txt" -> "TXT"
        else -> "FILE"
    }
}

fun eshareTransferStatusText(item: EShareReceivedFile): String {
    val base = "${item.status} ${item.progress}%"
    return if (item.speed > 0.0) "$base • ${eshareFormatSpeed(item.speed)}" else base
}

fun eshareFormatSpeed(bytesPerSecond: Double): String =
    String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))

fun eshareFormatDuration(seconds: Long): String {
    if (seconds < 60) return "${seconds}s"
    val minutes = seconds / 60
    val remainingSeconds = seconds % 60
    return if (minutes < 60) "${minutes}m ${remainingSeconds}s"
    else "${minutes / 60}j ${minutes % 60}m"
}

fun eshareFormatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.GERMANY, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.GERMANY, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.GERMANY, "%.2f GB", gb)
}
