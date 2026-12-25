package com.eshare.app

import java.io.IOException

/**
 * Validates incoming batch framing metadata without changing the wire format.
 */
internal object EShareIncomingFramePolicy {

    fun requireValidFileCount(count: Int, maxFiles: Int) {
        if (count !in 1..maxFiles) throw IOException("Jumlah file tidak valid: $count")
    }

    fun requireValidFileSize(size: Long) {
        if (size < 0L) throw IOException("Ukuran file tidak valid: $size byte.")
    }

    fun requireWithinBatchLimit(total: Long, size: Long) {
        if (total < 0L || size < 0L || size > Long.MAX_VALUE - total) {
            throw IOException("Total ukuran batch melampaui kapasitas pencatatan.")
        }
    }

    fun addToBatchTotal(total: Long, size: Long): Long =
        if (Long.MAX_VALUE - total < size) Long.MAX_VALUE else total + size
}
