package com.eshare.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class EShareOutgoingSendControlTest {

    private class FakeSession : EShareOutgoingSession {
        var disconnected = false
        override fun disconnect() {
            disconnected = true
        }
    }

    private class TrackedInput : ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
        @Volatile var closed = false
        val closedLatch = CountDownLatch(1)
        override fun close() {
            closed = true
            closedLatch.countDown()
            super.close()
        }
    }

    @Test
    fun cancellationSignalsTokenClosesSourceAndDisconnectsSession() {
        val control = EShareOutgoingSendControl()
        val session = FakeSession()
        val token = AtomicBoolean(false)
        val source = TrackedInput()
        val workerInterrupted = AtomicBoolean(false)
        val worker = Thread {
            try {
                CountDownLatch(1).await()
            } catch (_: InterruptedException) {
                workerInterrupted.set(true)
            }
        }
        worker.start()

        control.begin(session, token)
        control.attachWorker(worker)
        assertTrue(control.attachSource(source))

        assertSame(session, control.cancel())
        assertTrue(token.get())
        assertTrue(source.closedLatch.await(1, TimeUnit.SECONDS))
        assertTrue(session.disconnected)
        worker.join(1_000)
        assertTrue(workerInterrupted.get())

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
