package com.eshare.app

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream

/**
 * Copies exactly the announced number of bytes while relaying a received file.
 * The counter is Long so large files are not constrained by Int-sized lengths.
 */
internal object EShareIncomingRelayStreamer {

    class CopyException(
        val bytesRead: Long,
        cause: IOException
    ) : IOException(cause.message, cause)

    fun copyExactly(
        input: DataInputStream,
        output: OutputStream,
        byteCount: Long,
        bufferSize: Int = 64 * 1024
    ): Long {
        require(byteCount >= 0L) { "byteCount must not be negative" }
        require(bufferSize > 0) { "bufferSize must be positive" }
        val buffer = ByteArray(bufferSize)
        var copied = 0L
        try {
            while (copied < byteCount) {
                val requested = minOf(buffer.size.toLong(), byteCount - copied).toInt()
                val read = input.read(buffer, 0, requested)
                if (read < 0) throw EOFException("Koneksi pengirim putus saat relay.")
                if (read == 0) continue
                copied += read
                output.write(buffer, 0, read)
            }
            return copied
        } catch (error: IOException) {
            throw CopyException(copied, error)
        }
    }

    fun drainExactly(
        input: DataInputStream,
        byteCount: Long,
        bufferSize: Int = 64 * 1024
    ): Long {
        require(byteCount >= 0L) { "byteCount must not be negative" }
        require(bufferSize > 0) { "bufferSize must be positive" }
        val buffer = ByteArray(bufferSize)
        var drained = 0L
        while (drained < byteCount) {
            val requested = minOf(buffer.size.toLong(), byteCount - drained).toInt()
            val read = input.read(buffer, 0, requested)
            if (read < 0) throw EOFException("Koneksi pengirim putus saat menguras payload relay.")
            if (read == 0) continue
            drained += read
        }
        return drained
    }
}
