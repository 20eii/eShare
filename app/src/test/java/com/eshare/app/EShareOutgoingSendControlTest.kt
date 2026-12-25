package com.eshare.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

class EShareOutgoingSendControlTest {

    private class FakeSession : EShareOutgoingSession {
        var disconnected = false
        override fun disconnect() {
            disconnected = true
        }
    }

    private class TrackedInput : ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
        var closed = false
        override fun close() {
            closed = true
            super.close()
        }
    }

    @Test
    fun cancellationSignalsTokenClosesSourceAndDisconnectsSession() {
        val control = EShareOutgoingSendControl()
        val session = FakeSession()
        val token = AtomicBoolean(false)
        val source = TrackedInput()
        val worker = Thread {}

        control.begin(session, token)
        control.attachWorker(worker)
        assertTrue(control.attachSource(source))

        assertSame(session, control.cancel())
        assertTrue(token.get())
        assertTrue(source.closed)
        assertTrue(session.disconnected)
        assertTrue(worker.isInterrupted)

        control.finish(token)
        assertNull(control.session)
        assertNull(control.sourceStream)
        assertNull(control.workerThread)
        assertNull(control.cancellation)
    }

    @Test
    fun sourceOpenedAfterCancellationIsClosedImmediately() {
        val control = EShareOutgoingSendControl()
        val session = FakeSession()
        val token = AtomicBoolean(false)
        control.begin(session, token)
        control.cancel()

        val lateSource = TrackedInput()
        assertFalse(control.attachSource(lateSource))
        assertTrue(lateSource.closed)
        control.finish(token)
    }
}
