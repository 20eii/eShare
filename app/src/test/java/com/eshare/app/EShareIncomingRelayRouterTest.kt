package com.eshare.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream

class EShareIncomingRelayRouterTest {

    @Test
    fun successfulRelayConsumesExactlyOnePayload() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 99)))
        val output = ByteArrayOutputStream()

        EShareIncomingRelayRouter.route(input, 4L, bufferSize = 2) { writePayload ->
            writePayload(output)
        }

        assertArrayEquals(byteArrayOf(1, 2, 3, 4), output.toByteArray())
        assertEquals(99, input.read())
    }

    @Test
    fun failedTargetDrainsUnconsumedPayloadAndPreservesNextFrame() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5, 99)))

        assertThrows(SharingSession.TargetRouteException::class.java) {
            EShareIncomingRelayRouter.route(input, 5L, bufferSize = 2) {
                throw IOException("target unavailable")
            }
        }

        assertEquals(99, input.read())
    }

    @Test
    fun outputFailureDrainsOnlyBytesNotYetReadFromSource() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5, 99)))
        val failingOutput = object : OutputStream() {
            override fun write(value: Int) {
                throw IOException("target write failed")
            }

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                throw IOException("target write failed")
            }
        }

        assertThrows(SharingSession.TargetRouteException::class.java) {
            EShareIncomingRelayRouter.route(input, 5L, bufferSize = 2) { writePayload ->
                writePayload(failingOutput)
            }
        }

        assertEquals(99, input.read())
    }

    @Test
    fun rejectsNegativePayloadSizeBeforeCallingTarget() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(99)))
        var called = false

        assertThrows(IllegalArgumentException::class.java) {
            EShareIncomingRelayRouter.route(input, -1L) {
                called = true
            }
        }

        assertEquals(false, called)
        assertEquals(99, input.read())
    }
}
