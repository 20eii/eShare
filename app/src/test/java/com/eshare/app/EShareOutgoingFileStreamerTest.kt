package com.eshare.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

class EShareOutgoingFileStreamerTest {

    @Test
    fun writesExactlyAnnouncedByteCountAndReportsProgress() {
        val payload = ByteArray(150_000) { (it % 251).toByte() }
        val input = ByteArrayInputStream(payload + byteArrayOf(9, 8, 7))
        val output = ByteArrayOutputStream()
        val byteCounts = mutableListOf<Int>()
        val progress = mutableListOf<Long>()

        EShareOutgoingFileStreamer().write(
            input, output, payload.size.toLong(), "disk.iso", AtomicBoolean(false),
            onBytesSent = { byteCounts += it },
            onProgress = { progress += it }
        )

        assertArrayEquals(payload, output.toByteArray())
        assertEquals(payload.size.toLong(), byteCounts.sumOf { it.toLong() })
        assertEquals(payload.size.toLong(), progress.last())
    }

    @Test
    fun reportsNonNegativeSourceAndOutputStageTimings() {
        val payload = ByteArray(32_768) { (it % 239).toByte() }
        var metrics: Triple<Long, Long, Long>? = null

        EShareOutgoingFileStreamer().write(
            input = ByteArrayInputStream(payload),
            output = ByteArrayOutputStream(),
            expectedBytes = payload.size.toLong(),
            displayName = "metrics.bin",
            cancelled = AtomicBoolean(false),
            onBytesSent = {},
            onProgress = {},
            onStageMetrics = { readNanos, writeNanos, totalNanos ->
                metrics = Triple(readNanos, writeNanos, totalNanos)
            }
        )

        val measured = metrics ?: throw AssertionError("Stage metrics callback was not invoked")
        assertEquals(true, measured.first >= 0L)
        assertEquals(true, measured.second >= 0L)
        assertEquals(true, measured.third >= 0L)
    }

    @Test
    fun rejectsSourceThatEndsBeforeAnnouncedSize() {
        val output = ByteArrayOutputStream()
        assertThrows(EOFException::class.java) {
            EShareOutgoingFileStreamer().write(
                ByteArrayInputStream(byteArrayOf(1, 2, 3)), output, 4L,
                "short.bin", AtomicBoolean(false), {}, {}
            )
        }
        assertArrayEquals(byteArrayOf(1, 2, 3), output.toByteArray())
    }

    @Test
    fun stopsBeforeReadingWhenTransferIsCancelled() {
        val output = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            EShareOutgoingFileStreamer().write(
                ByteArrayInputStream(byteArrayOf(1, 2, 3)), output, 3L,
                "cancel.bin", AtomicBoolean(true), {}, {}
            )
        }
        assertEquals(0, output.size())
    }

    @Test
    fun acceptsZeroByteFileWithoutReadingSource() {
        val output = ByteArrayOutputStream()
        var progressCalls = 0
        EShareOutgoingFileStreamer().write(
            ByteArrayInputStream(byteArrayOf(1)), output, 0L,
            "empty.bin", AtomicBoolean(false), {}, { progressCalls++ }
        )
        assertEquals(0, output.size())
        assertEquals(0, progressCalls)
    }

    @Test
    fun streamsFiveGiBWithoutIntTruncation() {
        val expectedBytes = 5L * 1024L * 1024L * 1024L
        val input = object : InputStream() {
            private var remaining = expectedBytes

            override fun read(): Int {
                if (remaining <= 0L) return -1
                remaining--
                return 0
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (remaining <= 0L) return -1
                val count = minOf(length.toLong(), remaining).toInt()
                remaining -= count
                return count
            }
        }
        val output = object : OutputStream() {
            var writtenBytes = 0L
                private set

            override fun write(value: Int) {
                writtenBytes++
            }

            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                writtenBytes += length.toLong()
            }
        }
        var sentBytes = 0L
        var finalProgress = 0L

        EShareOutgoingFileStreamer().write(
            input = input,
            output = output,
            expectedBytes = expectedBytes,
            displayName = "large-test.iso",
            cancelled = AtomicBoolean(false),
            onBytesSent = { sentBytes += it.toLong() },
            onProgress = { finalProgress = it }
        )

        assertEquals(expectedBytes, output.writtenBytes)
        assertEquals(expectedBytes, sentBytes)
        assertEquals(expectedBytes, finalProgress)
    }
}
