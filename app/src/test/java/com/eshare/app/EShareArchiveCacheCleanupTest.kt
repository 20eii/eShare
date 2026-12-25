package com.eshare.app

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EShareArchiveCacheCleanupTest {

    @Test
    fun expiredQueuedArchiveIsPreservedWhileUnqueuedArchiveIsRemoved() {
        val cache = Files.createTempDirectory("eshare-archive-cleanup").toFile()
        try {
            val directory = File(cache, "manager-send").apply { mkdirs() }
            val queued = File(directory, "eShare-folder-queued.zip").apply { writeText("queued") }
            val stale = File(directory, "eShare-folder-stale.zip").apply { writeText("stale") }
            val now = System.currentTimeMillis()
            queued.setLastModified(now - FOUR_DAYS_MS)
            stale.setLastModified(now - FOUR_DAYS_MS)

            EShareArchiveCacheCleanup.cleanupSendArchives(cache, now) { path ->
                path == queued.canonicalPath
            }

            assertTrue("queued retry archive must survive age cleanup", queued.exists())
            assertFalse("unreferenced stale archive should be removed", stale.exists())
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun cachePressureNeverDeletesQueuedArchive() {
        val cache = Files.createTempDirectory("eshare-archive-budget").toFile()
        try {
            val directory = File(cache, "manager-send").apply { mkdirs() }
            val queued = File(directory, "eShare-folder-large.zip").apply {
                parentFile?.mkdirs()
                setLength(MAX_CACHE_BYTES + 1L)
            }
            val expendable = File(directory, "eShare-folder-old.zip").apply {
                writeText("temporary")
                setLastModified(System.currentTimeMillis() - 1_000L)
            }

            EShareArchiveCacheCleanup.cleanupSendArchives(cache) { path ->
                path == queued.canonicalPath
            }

            assertTrue("queued archive must survive cache pressure", queued.exists())
            assertFalse("unreferenced archive should be evicted first", expendable.exists())
        } finally {
            cache.deleteRecursively()
        }
    }

    private companion object {
        const val MAX_CACHE_BYTES = 500L * 1024L * 1024L
        const val FOUR_DAYS_MS = 4L * 24L * 60L * 60L * 1000L
    }
}
