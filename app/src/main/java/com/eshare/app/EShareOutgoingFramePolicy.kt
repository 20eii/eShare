package com.eshare.app

/**
 * Validates outgoing batch metadata before any bytes are written to the session.
 * Keeps caller-facing validation exceptions and messages stable.
 */
internal object EShareOutgoingFramePolicy {

    fun requireValidFiles(files: List<SharingSession.OutgoingFile>, maxFiles: Int) {
        require(files.isNotEmpty()) { "Pilih minimal satu file." }
        require(files.size <= maxFiles) { "Terlalu banyak file dalam satu batch." }
        var totalBytes = 0L
        files.forEach { file ->
            require(file.size in 0L..EShareIncomingFramePolicy.MAX_BATCH_BYTES) {
                "Ukuran file tidak valid atau melebihi batas transfer: ${file.name}"
            }
            require(file.size <= EShareIncomingFramePolicy.MAX_BATCH_BYTES - totalBytes) {
                "Total batch melebihi batas transfer 2 GiB."
            }
            totalBytes += file.size
        }
    }

    fun loggedTotalBytes(files: List<SharingSession.OutgoingFile>): Long =
        files.fold(0L) { total, file ->
            val size = file.size
            if (Long.MAX_VALUE - total < size) Long.MAX_VALUE else total + size
        }
}
