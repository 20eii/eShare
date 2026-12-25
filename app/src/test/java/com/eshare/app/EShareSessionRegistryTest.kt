package com.eshare.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EShareSessionRegistryTest {
    @Test
    fun primarySessionIsSharedByRegistryReferences() {
        val applicationOwner = EShareSessionRegistry<String>()
        val activityView = applicationOwner
        val session = "joined-session"

        activityView.primarySession = session

        assertSame(session, applicationOwner.primarySession)
    }

    @Test
    fun hostPeersRemainInSharedRegistryUntilExplicitlyRemoved() {
        val applicationOwner = EShareSessionRegistry<String>()
        val firstActivityView = applicationOwner
        val secondActivityView = applicationOwner

        firstActivityView.hostSessions.add("peer-a")
        firstActivityView.hostSessions.add("peer-b")

        assertEquals(setOf("peer-a", "peer-b"), secondActivityView.hostSessions.toSet())
        secondActivityView.hostSessions.remove("peer-a")
        assertEquals(setOf("peer-b"), applicationOwner.hostSessions.toSet())
    }

    @Test
    fun hostPeerRegistrySupportsConcurrentSetOperations() {
        val registry = EShareSessionRegistry<Int>()
        val workers = (0 until 4).map { offset ->
            Thread {
                repeat(250) { index -> registry.hostSessions.add(offset * 250 + index) }
            }.apply { start() }
        }

        workers.forEach { it.join() }

        assertEquals(1_000, registry.hostSessions.size)
        assertTrue(registry.hostSessions.contains(999))
    }
}
