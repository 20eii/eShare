package com.eshare.app

import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.IOException

/**
 * Validates archive metadata and canonical output paths before extraction.
 * Kept independent from Activity/UI state so the policy is reusable and testable.
 */
internal object EShareArchiveValidator {
    private const val MAX_ENTRIES = 10_000
    private const val MAX_ENTRY_BYTES = 512L * 1024L * 1024L
    private const val MAX_TOTAL_BYTES = 2L * 1024L * 1024L * 1024L
    private const val MAX_COMPRESSION_RATIO = 200.0

    @Throws(IOException::class)
    fun validate(zip: ZipFile, destination: File) {
        val headers = zip.fileHeaders
        if (headers.size > MAX_ENTRIES) {
            throw IOException("Arsip berisi terlalu banyak item (maksimal $MAX_ENTRIES).")
        }

        val rootPath = destination.canonicalPath + File.separator
        val outputPaths = HashSet<String>()
        var totalUncompressedBytes = 0L

        headers.forEach { header ->
            val entryName = header.fileName
            if (entryName.isBlank() || entryName.startsWith("/") ||
                entryName.contains('\\') ||
                entryName.any { it.code < 0x20 } ||
                entryName.split('/').any { it == ".." }) {
                throw IOException("Arsip berisi jalur file yang tidak aman.")
            }

            val uncompressedBytes = header.uncompressedSize
            val compressedBytes = header.compressedSize
            if (uncompressedBytes < 0L || compressedBytes < 0L) {
                throw IOException("Ukuran item arsip tidak valid.")
            }
            if (!header.isDirectory && uncompressedBytes > MAX_ENTRY_BYTES) {
                throw IOException("Satu file di dalam arsip melebihi batas 512 MB.")
            }
            if (uncompressedBytes > MAX_TOTAL_BYTES - totalUncompressedBytes) {
                throw IOException("Total isi arsip melebihi batas 2 GB.")
            }
            totalUncompressedBytes += uncompressedBytes

            if (uncompressedBytes > 0L && compressedBytes == 0L) {
                throw IOException("Ukuran kompresi item arsip tidak valid.")
            }
            if (compressedBytes > 0L &&
                uncompressedBytes.toDouble() / compressedBytes.toDouble() > MAX_COMPRESSION_RATIO) {
                throw IOException("Rasio kompresi arsip terlalu tinggi.")
            }

            val outputPath = File(destination, entryName).canonicalPath
            if (!outputPath.startsWith(rootPath)) {
                throw IOException("Arsip berisi jalur file yang tidak aman.")
            }
            if (!outputPaths.add(outputPath)) {
                throw IOException("Arsip berisi nama tujuan yang duplikat.")
            }
        }
    }
}
