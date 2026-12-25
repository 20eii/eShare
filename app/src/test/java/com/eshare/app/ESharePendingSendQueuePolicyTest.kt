package com.eshare.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ESharePendingSendQueuePolicyTest {

    @Test
    fun restoresWholeQueueWhenEveryUriIsReadable() {
        val saved = listOf("content://provider/one", "content://provider/two")

        val result = ESharePendingSendQueue.restoreUrisAtomically(saved) { true }

        assertEquals(saved, result.uris)
        assertEquals(0, result.unavailableCount)
    }

    @Test
    fun rejectsWholeQueueWhenAnyUriIsNoLongerReadable() {
        val saved = listOf("content://provider/one", "content://provider/two")

        val result = ESharePendingSendQueue.restoreUrisAtomically(saved) {
            it != "content://provider/two"
        }

        assertEquals(emptyList<String>(), result.uris)
        assertEquals(1, result.unavailableCount)
    }

    @Test
    fun doesNotPartiallyRestoreWhenEveryUriIsUnavailable() {
        val saved = listOf("content://provider/one", "content://provider/two")

        val result = ESharePendingSendQueue.restoreUrisAtomically(saved) { false }

        assertEquals(emptyList<String>(), result.uris)
        assertEquals(2, result.unavailableCount)
    }
}
