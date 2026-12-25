package com.eshare.app

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EShareSessionListenerBridgeTest {
    @Test
    fun forwardsCallbacksToCurrentActivityListener() {
        val bridge = EShareSessionListenerBridge()
        val listener = RecordingListener()
        bridge.attach(listener)

        bridge.onIncomingFile(
            "sample.bin",
            "application/octet-stream",
            3L,
            DataInputStream(ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        )
        bridge.onIncomingBatchComplete(1, 3L)

        assertEquals(1, listener.incomingFiles)
        assertEquals(1, listener.completedBatches)
    }

    @Test
    fun detachedListenerDoesNotReceiveCallbacks() {
        val bridge = EShareSessionListenerBridge()
        val oldListener = RecordingListener()
        val newListener = RecordingListener()
        bridge.attach(oldListener)
        bridge.detach(oldListener)
        bridge.attach(newListener)

        bridge.onIncomingBatchComplete(1, 10L)

        assertEquals(0, oldListener.completedBatches)
        assertEquals(1, newListener.completedBatches)
    }

    @Test
    fun staleActivityDetachDoesNotClearNewListener() {
        val bridge = EShareSessionListenerBridge()
        val oldListener = RecordingListener()
        val currentListener = RecordingListener()
        bridge.attach(oldListener)
        bridge.attach(currentListener)
        bridge.detach(oldListener)

        bridge.onIncomingBatchComplete(1, 5L)

        assertEquals(0, oldListener.completedBatches)
        assertEquals(1, currentListener.completedBatches)
    }

    @Test
    fun configuredIncomingHandlerProcessesPayloadWithoutActivityListener() {
        val payload = byteArrayOf(4, 8, 15, 16, 23, 42)
        val input = DataInputStream(ByteArrayInputStream(payload))
        var handledName = ""
        var handledBytes = 0L
        val bridge = EShareSessionListenerBridge(
            incomingFileHandler = { name, _, size, stream ->
                handledName = name
                handledBytes = size
                val buffer = ByteArray(size.toInt())
                stream.readFully(buffer)
                assertTrue(buffer.contentEquals(payload))
            }
        )

        bridge.onIncomingFile(
            "background.bin",
            "application/octet-stream",
            payload.size.toLong(),
            input
        )

        assertEquals("background.bin", handledName)
        assertEquals(payload.size.toLong(), handledBytes)
        assertEquals(0, input.available())
    }

    @Test
    fun detachedIncomingPayloadIsDrainedBeforeBatchRejection() {
        val bridge = EShareSessionListenerBridge()
        val payload = byteArrayOf(10, 20, 30, 40)
        val input = DataInputStream(ByteArrayInputStream(payload))
        var rejected = false

        try {
            bridge.onIncomingFile("sample.bin", "application/octet-stream", payload.size.toLong(), input)
        } catch (error: IOException) {
            rejected = error.message?.contains("dibuat ulang") == true
        }

        assertTrue(rejected)
        assertEquals(0, input.available())
    }

    private class RecordingListener : SharingSession.Listener {
        var incomingFiles = 0
        var completedBatches = 0

        override fun onConnected(session: SharingSession) = Unit

        override fun onIncomingFile(
            name: String,
            mime: String,
            size: Long,
            input: DataInputStream
        ) {
            incomingFiles++
            var remaining = size
            val buffer = ByteArray(1024)
            while (remaining > 0L) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) throw IOException("Unexpected end of payload")
                if (read > 0) remaining -= read
            }
        }

        override fun onIncomingBatchComplete(fileCount: Int, totalBytes: Long) {
            completedBatches++
        }

        override fun onDisconnected(cause: Throwable?) = Unit
    }
}
