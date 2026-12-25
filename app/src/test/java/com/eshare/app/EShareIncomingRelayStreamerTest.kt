package com.eshare.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream

class EShareIncomingRelayStreamerTest {

    @Test
    fun copiesOnlyAnnouncedBytesAndLeavesFollowingFrameUntouched() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5, 6)))
        val output = ByteArrayOutputStream()

        val copied = EShareIncomingRelayStreamer.copyExactly(input, output, 4L, bufferSize = 3)

        assertEquals(4L, copied)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), output.toByteArray())
        assertEquals(5, input.read())
        assertEquals(6, input.read())
    }

    @Test
    fun reportsBytesConsumedWhenRelayOutputFails() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5, 6)))
        val failingOutput = object : OutputStream() {
            override fun write(value: Int) {
                throw IOException("receiver write failed")
            }

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                throw IOException("receiver write failed")
            }
        }

        val failure = assertThrows(EShareIncomingRelayStreamer.CopyException::class.java) {
            EShareIncomingRelayStreamer.copyExactly(input, failingOutput, 6L, bufferSize = 3)
        }

        assertEquals(3L, failure.bytesRead)
        assertEquals(4, input.read())
    }

    @Test
    fun truncatedRelayPayloadReportsEofAndConsumedByteCount() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(7, 8)))
        val output = ByteArrayOutputStream()

        val failure = assertThrows(EShareIncomingRelayStreamer.CopyException::class.java) {
            EShareIncomingRelayStreamer.copyExactly(input, output, 3L, bufferSize = 2)
        }

        assertEquals(2L, failure.bytesRead)
        assertEquals(EOFException::class.java, failure.cause?.javaClass)
        assertArrayEquals(byteArrayOf(7, 8), output.toByteArray())
    }

    @Test
    fun drainsExactlyRemainingPayloadBytes() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(9, 8, 7, 6, 5)))

        assertEquals(3L, EShareIncomingRelayStreamer.drainExactly(input, 3L, bufferSize = 2))
        assertEquals(6, input.read())
        assertEquals(5, input.read())
    }

    @Test
    fun acceptsZeroByteRelayWithoutReading() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(42)))
        val output = ByteArrayOutputStream()

        assertEquals(0L, EShareIncomingRelayStreamer.copyExactly(input, output, 0L))
        assertEquals(0, output.size())
        assertEquals(42, input.read())
    }
}
