package com.eshare.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Reads outgoing file metadata without retaining an Activity.
 * Provider queries run on a bounded daemon task so a broken DocumentsProvider
 * cannot block the sender worker indefinitely.
 */
internal class EShareOutgoingFileMetadataReader(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    fun read(uri: Uri): EShareFileInfo {
        // File manager menghasilkan file:// URI. ContentResolver tidak selalu
        // menyediakan metadata untuk skema ini, sehingga baca langsung dari File.
        if (uri.scheme == "file") {
            val file = File(uri.path ?: throw IOException("Lokasi file tidak valid."))
            if (!file.isFile || !file.canRead()) {
                throw IOException("File tidak dapat dibaca: ${file.name}")
            }
            val mime = java.net.URLConnection.guessContentTypeFromName(file.name) ?: ""
            return EShareFileInfo(file.name, file.length(), mime)
        }

        val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "file.bin" } ?: "file.bin"
        // Metadata dari DocumentsProvider/Cloud provider tidak boleh menggantung
        // worker pengiriman tanpa batas. Jalankan query + getType di daemon terpisah.
        val metadataTask = java.util.concurrent.FutureTask {
            var name = fallbackName
            var size = -1L
            try {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("eShare-Files", "Cannot query metadata for $uri", e)
            }
            val mime = try { resolver.getType(uri) ?: "" } catch (e: Exception) {
                android.util.Log.w("eShare-Files", "Cannot read MIME type for $uri", e)
                ""
            }
            Triple(name, size, mime)
        }
        Thread(metadataTask, "eShare-File-Metadata").apply {
            isDaemon = true
            start()
        }
        val metadata = try {
            metadataTask.get(15, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            metadataTask.cancel(true)
            throw IOException("Penyedia file terlalu lama membaca informasi file. Coba pilih file lokal.", e)
        } catch (e: InterruptedException) {
            metadataTask.cancel(true)
            Thread.currentThread().interrupt()
            throw IOException("Pemeriksaan informasi file dibatalkan.", e)
        }
        return EShareFileInfo(metadata.first, metadata.second, metadata.third)
    }
}
