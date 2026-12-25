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
    /**
     * Removes expired or excess retry archives, but never removes an archive
     * still referenced by the persistent outgoing queue. Pending files remain
     * available across process death and are not subject to the cache budget.
     */
    fun cleanupSendArchives(
        cacheDir: File,
        now: Long = System.currentTimeMillis(),
        isArchivePending: (String) -> Boolean
    ): Boolean {
        val directory = File(cacheDir, "manager-send")
        if (!directory.isDirectory) return false

        val maxAgeMs = 3L * 24L * 60L * 60L * 1000L
        val maxCacheBytes = 500L * 1024L * 1024L
        fun archives() = directory.listFiles()?.filter { file ->
            file.isFile && file.name.startsWith("eShare-folder-") &&
                file.extension.equals("zip", ignoreCase = true)
        } ?: emptyList()

        var removedAny = false
        fun removeArchive(file: File): Boolean {
            val canonicalPath = runCatching { file.canonicalPath }.getOrNull()
                ?: return false
            if (isArchivePending(canonicalPath)) return false
            if (!file.delete()) return false
            removedAny = true
            return true
        }

        archives().sortedBy { it.lastModified() }.forEach { file ->
            val modified = file.lastModified()
            if (modified > 0L && now - modified >= maxAgeMs) removeArchive(file)
        }

        var totalBytes = archives().sumOf { it.length() }
        if (totalBytes > maxCacheBytes) {
            for (file in archives().sortedBy { it.lastModified() }) {
                if (totalBytes <= maxCacheBytes) break
                val size = file.length()
                if (removeArchive(file)) {
                    totalBytes = (totalBytes - size).coerceAtLeast(0L)
                }
            }
        }

        if (directory.isDirectory && directory.listFiles().isNullOrEmpty()) {
            runCatching { directory.delete() }
        }
        return removedAny
    }

}
