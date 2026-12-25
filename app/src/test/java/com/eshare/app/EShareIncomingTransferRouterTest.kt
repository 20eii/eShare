package com.eshare.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream

class EShareIncomingTransferRouterTest {

    @Test
    fun completedDuplicateIsDrainedAndNotDispatched() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 99)))
        var dispatched = false
        var released = false
        var duplicateNotified = false

        EShareIncomingTransferRouter.route(
            input = input,
            byteCount = 3L,
            relayRequired = false,
            bufferSize = 2,
            claim = { true },
            release = { released = true },
            onCompletedDuplicate = { duplicateNotified = true },
            relay = { _: (OutputStream) -> Unit -> dispatched = true },
            receiveLocally = { dispatched = true }
        )

        assertEquals(99, input.read())
        assertEquals(false, dispatched)
        assertEquals(false, released)
        assertEquals(true, duplicateNotified)
    }

    @Test
    fun inFlightDuplicateIsDrainedBeforeRejectingBatch() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 99)))
        var released = false

        assertThrows(IOException::class.java) {
            EShareIncomingTransferRouter.route(
                input = input,
                byteCount = 3L,
                relayRequired = false,
                claim = { null },
                release = { released = true },
                relay = { _: (OutputStream) -> Unit -> },
                receiveLocally = {}
            )
        }

        assertEquals(99, input.read())
        assertEquals(false, released)
    }

    @Test
    fun localReceiveReleasesClaimAfterCompletion() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(99)))
        var received = false
        var released = false

        EShareIncomingTransferRouter.route(
            input = input,
            byteCount = 0L,
            relayRequired = false,
            claim = { false },
            release = { released = true },
            relay = { _: (OutputStream) -> Unit -> },
            receiveLocally = { received = true }
        )

        assertEquals(true, received)
        assertEquals(true, released)
        assertEquals(99, input.read())
    }

    @Test
    fun failedLocalReceiveStillReleasesClaim() {
        val input = DataInputStream(ByteArrayInputStream(byteArrayOf(99)))
        var released = false

        assertThrows(IOException::class.java) {
            EShareIncomingTransferRouter.route(
                input = input,
                byteCount = 0L,
                relayRequired = false,
                claim = { false },
                release = { released = true },
                relay = { _: (OutputStream) -> Unit -> },
                receiveLocally = { throw IOException("storage failed") }
            )
        }

        assertEquals(true, released)
        assertEquals(99, input.read())
    }
}
