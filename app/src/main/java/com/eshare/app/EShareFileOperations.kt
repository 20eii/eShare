package com.eshare.app

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * File Manager copy operations. Files are copied to a private sibling staging
 * path and only published after the complete copy has been verified.
 */
internal object EShareFileOperations {
    fun copyStaged(
        source: File,
        target: File,
        pathExists: (File) -> Boolean,
        registerStaging: (File) -> Boolean,
        unregisterStaging: (File) -> Unit,
        deleteStaging: (File) -> Boolean,
        onBytesCopied: ((Long) -> Unit)? = null
    ): Boolean {
        val parent = target.absoluteFile.parentFile ?: return false
        if (!parent.isDirectory || pathExists(target)) return false

        val staging = File(parent, ".${target.name}.eshare-part-${java.util.UUID.randomUUID()}")
        if (!registerStaging(staging)) return false
        val visited = HashSet<String>()

        fun copyNode(from: File, to: File): Boolean {
            return try {
                val fromPath = from.toPath()
                if (!Files.exists(fromPath, LinkOption.NOFOLLOW_LINKS)) return false
                if (Files.isSymbolicLink(fromPath)) return false
                val canonical = from.canonicalPath
                if (!visited.add(canonical)) return false
                if (from.isDirectory) {
                    if (!to.mkdir()) return false
                    val children = from.listFiles() ?: return false
                    for (child in children) {
                        if (!copyNode(child, File(to, child.name))) return false
                    }
                    true
                } else if (from.isFile) {
                    from.inputStream().buffered().use { input ->
                        to.outputStream().buffered().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                onBytesCopied?.invoke(read.toLong())
                            }
                            output.flush()
                        }
                    }
                    to.isFile && to.length() == from.length()
                } else false
            } catch (_: Exception) {
                false
            }
        }

        val copied = try {
            copyNode(source, staging)
        } catch (_: Exception) {
            false
        }
        if (!copied) {
            if (deleteStaging(staging)) unregisterStaging(staging)
            return false
        }

        return try {
            // No REPLACE_EXISTING: a concurrently-created destination is preserved.
            Files.move(staging.toPath(), target.toPath())
            val published = pathExists(target) && !pathExists(staging)
            if (published) unregisterStaging(staging)
            published
        } catch (_: Exception) {
            if (deleteStaging(staging)) unregisterStaging(staging)
            false
        }
    }
}
