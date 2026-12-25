package com.eshare.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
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
}
