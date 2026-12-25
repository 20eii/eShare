package com.eshare.app

import java.io.File

/**
 * Keeps incoming file metadata normalization and basic size validation independent
 * from Activity, storage provider, and transfer UI concerns.
 */
internal object EShareIncomingFilePolicy {

    fun safeDisplayName(name: String): String =
        File(name).name.ifBlank { "file.bin" }

    fun requireValidSize(size: Long) {
        require(size >= 0L) { "Ukuran file tidak valid." }
    }
}
