package com.eshare.app

import java.io.IOException

/**
 * Validates incoming batch framing metadata without changing the wire format.
 */
internal object EShareIncomingFramePolicy {

    const val MAX_BATCH_BYTES = 2L * 1024L * 1024L * 1024L

    fun requireValidFileCount(count: Int, maxFiles: Int) {
        if (count !in 1..maxFiles) throw IOException("Jumlah file tidak valid: $count")
    }

    fun requireValidFileSize(size: Long) {
        if (size < 0L || size > MAX_BATCH_BYTES) {
            throw IOException("Ukuran file melewati batas transfer: $size byte.")
        }
    }

    fun requireWithinBatchLimit(total: Long, size: Long) {
        if (total < 0L || size < 0L || size > MAX_BATCH_BYTES - total) {
            throw IOException("Total batch melebihi batas transfer 2 GiB.")
        }
    }

    fun addToBatchTotal(total: Long, size: Long): Long =
        if (Long.MAX_VALUE - total < size) Long.MAX_VALUE else total + size
}
