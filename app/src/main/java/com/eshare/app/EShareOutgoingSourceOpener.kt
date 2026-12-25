package com.eshare.app

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Opens outgoing file sources without blocking the transfer worker indefinitely
 * inside a third-party ContentProvider.
 *
 * Uses application context so this component never retains an Activity.
 */
internal class EShareOutgoingSourceOpener(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    @Throws(IOException::class)
    fun open(uri: Uri, displayName: String, cancelled: AtomicBoolean): InputStream {
        if (cancelled.get()) throw IOException("Pengiriman dibatalkan.")
        if (uri.scheme == "file") {
            return FileInputStream(File(uri.path ?: throw IOException("Lokasi file tidak valid.")))
        }

        val openTask = FutureTask<InputStream?> {
            val opened = resolver.openInputStream(uri)
            // A provider may return after the caller timed out or cancelled.
            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                runCatching { opened?.close() }
                throw IOException("Pembukaan file dibatalkan.")
            }
            opened
        }
        Thread(openTask, "eShare-Source-Open").apply {
            isDaemon = true
            start()
        }
        return try {
            openTask.get(30, TimeUnit.SECONDS)
                ?: throw IOException("Tidak bisa membaca file $displayName")
        } catch (error: TimeoutException) {
            openTask.cancel(true)
            throw IOException(
                "Penyedia file terlalu lama membuka $displayName. Coba salin file ke penyimpanan lokal.",
                error
            )
        } catch (error: InterruptedException) {
            openTask.cancel(true)
            Thread.currentThread().interrupt()
            throw IOException("Pembukaan file dibatalkan.", error)
        } catch (error: ExecutionException) {
            throw IOException(
                "Gagal membuka file $displayName: ${error.cause?.message ?: error.message}",
                error.cause ?: error
            )
        }
    }
}
