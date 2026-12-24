package com.eshare.app

import java.io.File

/**
 * Cleanup policy for temporary archives created by File Manager sharing.
 * Keep the grace period so a target app can finish reading a FileProvider URI.
 */
internal object EShareArchiveCacheCleanup {
    fun cleanupShareArchives(cacheDir: File, now: Long = System.currentTimeMillis()) {
        val directory = File(cacheDir, "manager-share")
        if (!directory.isDirectory) return

        val cutoff = now - 7L * 24L * 60L * 60L * 1000L
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("eShare-share-") &&
                file.extension.equals("zip", ignoreCase = true) &&
                file.lastModified() in 1L until cutoff) {
                runCatching { file.delete() }
            }
        }

        if (directory.isDirectory && directory.listFiles().isNullOrEmpty()) {
            runCatching { directory.delete() }
        }
    }
}
