package com.eshare.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class EShareLargeTransferPolicyTest {

    private val fiveGiB = 5L * 1024L * 1024L * 1024L

    @Test
    fun incomingAcceptsSingleFiveGiBFile() {
        EShareIncomingFramePolicy.requireValidFileSize(fiveGiB)
        EShareIncomingFramePolicy.requireWithinBatchLimit(0L, fiveGiB)
    }

    @Test
    fun incomingAcceptsBatchLargerThanTwoGiB() {
        val firstFile = fiveGiB
        val secondFile = 4L * 1024L * 1024L * 1024L

        EShareIncomingFramePolicy.requireWithinBatchLimit(0L, firstFile)
        EShareIncomingFramePolicy.requireWithinBatchLimit(firstFile, secondFile)
        assertEquals(9L * 1024L * 1024L * 1024L,
            EShareIncomingFramePolicy.addToBatchTotal(firstFile, secondFile))
    }

    @Test
    fun incomingRejectsNegativeSizeAndLongOverflow() {
        assertThrows(IOException::class.java) {
            EShareIncomingFramePolicy.requireValidFileSize(-1L)
        }
        assertThrows(IOException::class.java) {
            EShareIncomingFramePolicy.requireWithinBatchLimit(Long.MAX_VALUE - 10L, 11L)
        }
    }

    @Test
    fun outgoingAcceptsFiveGiBFileAndLargeBatch() {
        val files = listOf(
            SharingSession.OutgoingFile("disk.iso", "application/x-iso9660-image", fiveGiB) {},
            SharingSession.OutgoingFile("backup.iso", "application/x-iso9660-image", fiveGiB) {}
        )

        EShareOutgoingFramePolicy.requireValidFiles(files, maxFiles = 100)
        assertEquals(10L * 1024L * 1024L * 1024L,
            EShareOutgoingFramePolicy.loggedTotalBytes(files))
    }

    @Test
    fun outgoingRejectsNegativeSizeAndLongOverflow() {
        val negative = listOf(SharingSession.OutgoingFile("bad.bin", "", -1L) {})
        val overflow = listOf(
            SharingSession.OutgoingFile("large-a.bin", "", Long.MAX_VALUE) {},
            SharingSession.OutgoingFile("large-b.bin", "", 1L) {}
        )

        assertThrows(IllegalArgumentException::class.java) {
            EShareOutgoingFramePolicy.requireValidFiles(negative, maxFiles = 100)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EShareOutgoingFramePolicy.requireValidFiles(overflow, maxFiles = 100)
        }
    }
}
