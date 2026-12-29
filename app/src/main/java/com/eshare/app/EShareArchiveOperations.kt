package com.eshare.app

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CancellationException

/** ZIP work separated from Activity/UI orchestration. */
internal object EShareArchiveOperations {
    data class ExtractionResult(val extracted: Int, val failed: Int, val lastError: String, val cancelled: Boolean = false)

    private fun checkCancellation(isCancelled: () -> Boolean) {
        if (isCancelled() || Thread.currentThread().isInterrupted) {
            throw CancellationException("Operasi arsip dibatalkan.")
        }
    }

    private fun cancelAndAwait(monitor: net.lingala.zip4j.progress.ProgressMonitor) {
        monitor.setCancelAllTasks(true)
        val interruptedBeforeWait = Thread.interrupted()
        var interruptedDuringWait = false
        while (monitor.state == net.lingala.zip4j.progress.ProgressMonitor.State.BUSY) {
            try {
                Thread.sleep(25L)
            } catch (_: InterruptedException) {
                interruptedDuringWait = true
            }
        }
        if (interruptedBeforeWait || interruptedDuringWait) Thread.currentThread().interrupt()
    }

    fun compress(
        items: List<File>,
        archive: File,
        password: String,
        level: Int,
        registerStaging: (File) -> Boolean,
        unregisterStaging: (File) -> Unit,
        deleteStaging: (File) -> Boolean,
        pathExists: (File) -> Boolean,
        onProgress: (Int, String) -> Unit,
        isCancelled: () -> Boolean = { false }
    ) {
        val parent = archive.absoluteFile.parentFile
            ?: throw IOException("Folder tujuan arsip tidak tersedia.")
        val staging = File(parent, ".${archive.name}.eshare-part-${java.util.UUID.randomUUID()}")
        var registered = false
        try {
            checkCancellation(isCancelled)
            if (items.isEmpty()) throw IOException("Tidak ada item untuk dikompres.")
            if (pathExists(archive)) throw IOException("Nama arsip sudah digunakan.")
            if (!registerStaging(staging)) throw IOException("Jurnal pemulihan arsip sementara gagal disimpan.")
            registered = true
            val zip = if (password.isNotEmpty())
                net.lingala.zip4j.ZipFile(staging, password.toCharArray())
            else net.lingala.zip4j.ZipFile(staging)
            zip.setRunInThread(true)
            items.forEachIndexed { index, source ->
                checkCancellation(isCancelled)
                if (!source.exists() || !source.canRead())
                    throw IOException("Sumber tidak bisa dibaca: ${source.name}")
                val sourcePath = source.canonicalPath
                val archivePath = archive.canonicalPath
                if (sourcePath == archivePath || archivePath.startsWith(sourcePath + File.separator))
                    throw IOException("Arsip tidak boleh dibuat di dalam sumber yang sedang dikompres.")
                val parameters = net.lingala.zip4j.model.ZipParameters().apply {
                    compressionMethod = if (level == 0)
                        net.lingala.zip4j.model.enums.CompressionMethod.STORE
                    else net.lingala.zip4j.model.enums.CompressionMethod.DEFLATE
                    compressionLevel = when (level) {
                        1 -> net.lingala.zip4j.model.enums.CompressionLevel.FAST
                        2 -> net.lingala.zip4j.model.enums.CompressionLevel.NORMAL
                        else -> net.lingala.zip4j.model.enums.CompressionLevel.MAXIMUM
                    }
                    if (password.isNotEmpty()) {
                        isEncryptFiles = true
                        encryptionMethod = net.lingala.zip4j.model.enums.EncryptionMethod.AES
                        aesKeyStrength = net.lingala.zip4j.model.enums.AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                if (source.isDirectory) zip.addFolder(source, parameters)
                else {
                    parameters.fileNameInZip = source.name
                    zip.addFile(source, parameters)
                }
                val monitor = zip.progressMonitor
                while (monitor.state == net.lingala.zip4j.progress.ProgressMonitor.State.BUSY) {
                    if (isCancelled() || Thread.currentThread().isInterrupted) {
                        cancelAndAwait(monitor)
                        throw CancellationException("Operasi kompresi dibatalkan.")
                    }
                    val itemPercent = monitor.percentDone.coerceIn(0, 99)
                    val overallPercent = ((index * 100L + itemPercent) / items.size).toInt().coerceIn(0, 99)
                    onProgress(overallPercent, "Mengompres ${source.name} • ${itemPercent}%")
                    try { Thread.sleep(100L) } catch (e: InterruptedException) {
                        cancelAndAwait(monitor)
                        Thread.currentThread().interrupt()
                        throw CancellationException("Operasi kompresi dibatalkan.")
                    }
                }
                checkCancellation(isCancelled)
                if (monitor.result == net.lingala.zip4j.progress.ProgressMonitor.Result.ERROR)
                    throw IOException(monitor.exception?.message ?: "Kompresi arsip gagal.")
                onProgress((((index + 1) * 100L) / items.size).toInt().coerceAtMost(99), "Selesai: ${source.name}")
            }
            checkCancellation(isCancelled)
            if (!staging.isFile || staging.length() <= 0L)
                throw IOException("Arsip sementara kosong atau tidak terbentuk.")
            Files.move(staging.toPath(), archive.toPath())
            unregisterStaging(staging)
            registered = false
        } catch (e: Exception) {
            if (deleteStaging(staging) && registered) unregisterStaging(staging)
            throw e
        }
    }

    fun extract(
        archives: List<File>,
        destinationRoot: File,
        password: String,
        registerStaging: (File) -> Boolean,
        unregisterStaging: (File) -> Unit,
        deleteStaging: (File) -> Boolean,
        pathExists: (File) -> Boolean,
        onProgress: (Int, String) -> Unit,
        isCancelled: () -> Boolean = { false }
    ): ExtractionResult {
        var extracted = 0
        var failed = 0
        var lastError = ""
        var cancelled = false
        for ((archiveIndex, archive) in archives.withIndex()) {
            if (isCancelled() || Thread.currentThread().isInterrupted) {
                cancelled = true
                break
            }
            val folderName = archive.nameWithoutExtension.ifBlank { "Hasil Ekstrak" }
            var destination = File(destinationRoot, folderName)
            var staging: File? = null
            try {
                var suffix = 1
                while (pathExists(destination) && suffix < 10000) {
                    checkCancellation(isCancelled)
                    destination = File(destinationRoot, "$folderName ($suffix)")
                    suffix++
                }
                if (pathExists(destination))
                    throw IOException("Folder tujuan gagal dibuat atau nama sudah digunakan.")
                val stagingFolder = File(
                    destinationRoot,
                    ".${folderName}.eshare-extract-part-${java.util.UUID.randomUUID()}"
                )
                staging = stagingFolder
                if (!registerStaging(stagingFolder))
                    throw IOException("Jurnal pemulihan folder sementara gagal disimpan.")
                if (!stagingFolder.mkdir()) {
                    unregisterStaging(stagingFolder)
                    throw IOException("Folder sementara ekstraksi gagal dibuat.")
                }
                val zip = if (password.isNotEmpty())
                    net.lingala.zip4j.ZipFile(archive, password.toCharArray())
                else net.lingala.zip4j.ZipFile(archive)
                EShareArchiveValidator.validate(zip, staging)
                checkCancellation(isCancelled)
                zip.setRunInThread(true)
                zip.extractAll(staging.absolutePath)
                val monitor = zip.progressMonitor
                while (monitor.state == net.lingala.zip4j.progress.ProgressMonitor.State.BUSY) {
                    if (isCancelled() || Thread.currentThread().isInterrupted) {
                        cancelAndAwait(monitor)
                        throw CancellationException("Operasi ekstraksi dibatalkan.")
                    }
                    val archivePercent = monitor.percentDone.coerceIn(0, 99)
                    val overallPercent = ((archiveIndex * 100L + archivePercent) / archives.size).toInt().coerceIn(0, 99)
                    onProgress(overallPercent, "Mengekstrak ${archive.name} • ${archivePercent}%")
                    try { Thread.sleep(100L) } catch (e: InterruptedException) {
                        cancelAndAwait(monitor)
                        Thread.currentThread().interrupt()
                        throw CancellationException("Operasi ekstraksi dibatalkan.")
                    }
                }
                checkCancellation(isCancelled)
                if (monitor.result == net.lingala.zip4j.progress.ProgressMonitor.Result.ERROR)
                    throw IOException(monitor.exception?.message ?: "Ekstraksi arsip gagal.")
                val completedStaging = staging ?: throw IOException("Folder sementara ekstraksi tidak tersedia.")
                Files.move(completedStaging.toPath(), destination.toPath())
                staging = null
                unregisterStaging(completedStaging)
                extracted++
                val completedPercent = (((archiveIndex + 1) * 100L) / archives.size).toInt().coerceAtMost(99)
                onProgress(completedPercent, "Selesai: ${archive.name}")
            } catch (e: CancellationException) {
                cancelled = true
                staging?.let { if (deleteStaging(it)) unregisterStaging(it) }
                break
            } catch (e: InterruptedException) {
                cancelled = true
                staging?.let { if (deleteStaging(it)) unregisterStaging(it) }
                Thread.currentThread().interrupt()
                break
            } catch (e: Exception) {
                failed++
                lastError = e.message ?: e.javaClass.simpleName
                staging?.let { if (deleteStaging(it)) unregisterStaging(it) }
                android.util.Log.e("eShare-FileManager", "ZIP extraction failed: ${archive.name}", e)
            }
        }
        return ExtractionResult(extracted, failed, lastError, cancelled)
    }
}