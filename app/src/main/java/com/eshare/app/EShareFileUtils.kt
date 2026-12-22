package com.eshare.app

import java.io.File
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

fun eshareIsHiddenEntry(file: File): Boolean {
    if (file.name.startsWith(".")) return true
    val uuidPattern = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )
    return uuidPattern.matches(file.name)
}

// Statistik folder: jumlah file + total ukuran, dihitung di background dan di-cache.
object EShareFolderStats {
    private val cache = ConcurrentHashMap<String, Pair<Int, Long>>()
    private val loading: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val executor = Executors.newSingleThreadExecutor()

    fun cached(path: String): Pair<Int, Long>? = cache[path]

    fun cachedSize(path: String): Long = cache[path]?.second ?: 0L

    fun text(stats: Pair<Int, Long>): String {
        val countText = if (stats.first >= 30000) "30.000+"
        else String.format(Locale.US, "%,d", stats.first).replace(',', '.')
        return "$countText item • ${eshareFormatBytes(stats.second)}"
    }

    fun request(file: File, onReady: (Pair<Int, Long>) -> Unit) {
        val key = file.absolutePath
        cache[key]?.let {
            onReady(it)
            return
        }
        if (!loading.add(key)) return
        executor.execute {
            val stats = compute(file)
            cache[key] = stats
            loading.remove(key)
            onReady(stats)
        }
    }

    private fun compute(folder: File): Pair<Int, Long> {
        var count = 0
        var total = 0L
        val stack = mutableListOf(folder)
        while (stack.isNotEmpty() && count < 30000) {
            val current = stack.removeAt(stack.lastIndex)
            val children = try {
                current.listFiles()
            } catch (_: Exception) {
                null
            } ?: continue
            for (child in children) {
                if (count >= 30000) break
                try {
                    if (child.isDirectory) {
                        stack.add(child)
                    } else if (child.isFile) {
                        count++
                        total += child.length()
                    }
                } catch (_: Exception) {
                }
            }
        }
        return Pair(count, total)
    }
}

fun eshareManagerSortComparator(sortMode: Int): Comparator<File> {
    return when (sortMode) {
        1 -> compareBy<File>({ !it.isDirectory }, { -it.lastModified() })
        2 -> compareBy<File>(
            { !it.isDirectory },
            { -(if (it.isDirectory) EShareFolderStats.cachedSize(it.absolutePath) else it.length()) }
        )
        3 -> compareBy<File>(
            { !it.isDirectory },
            { it.extension.lowercase(Locale.US) },
            { it.name.lowercase(Locale.US) }
        )
        else -> compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.US) })
    }
}

fun eshareManagerSortName(sortMode: Int): String = when (sortMode) {
    1 -> "Terbaru"
    2 -> "Ukuran"
    3 -> "Jenis file"
    else -> "Nama"
}


/**
 * Katalog file untuk chip kategori di root File Manager.
 * Pemindaian dilakukan di background, mencakup seluruh penyimpanan bersama,
 * dan melewati Android/data serta Android/obb yang dibatasi Android.
 */
object EShareFileCatalog {
    private data class CachedCatalog(
        val createdAt: Long,
        val categories: Map<String, List<File>>
    )
    private val cache = ConcurrentHashMap<String, CachedCatalog>()
    private val pending = HashMap<String, MutableList<() -> Unit>>()
    private val pendingLock = Any()
    private val executor = Executors.newSingleThreadExecutor()
    private const val CACHE_TTL_MS = 20_000L

    private val audio = setOf(
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus",
        "amr", "aiff", "aif", "mid", "midi", "wma", "3ga"
    )
    private val photo = setOf(
        "jpg", "jpeg", "jpe", "png", "webp", "gif", "bmp", "heic",
        "heif", "avif", "tif", "tiff", "dng", "raw", "cr2", "nef",
        "arw", "rw2", "orf", "pef", "srw", "jxl"
    )
    private val video = setOf(
        "mp4", "m4v", "mkv", "mov", "3gp", "3g2", "webm", "avi",
        "wmv", "flv", "mpg", "mpeg", "m2v", "ts", "mts", "m2ts",
        "vob", "ogv", "asf"
    )
    private val apk = setOf("apk", "aab", "apks", "xapk")
    private val archive = setOf(
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz",
        "zst", "lz", "lzma", "lz4", "cab", "img", "dmg",
        "war", "ear", "cpio"
    )
    private val documents = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "csv", "ppt", "pptx",
        "odt", "ods", "odp", "rtf", "epub"
    )
    private val codeFiles = setOf("kt", "xml", "html", "java", "jar", "json")

    fun categoryOf(file: File): String? {
        if (!file.isFile) return null
        val ext = file.extension.lowercase(Locale.US)
        if (ext in audio) return "AUDIO"
        if (ext in photo) return "PHOTO"
        if (ext in video) return "VIDEO"
        if (ext in apk) return "APK"
        if (ext == "iso") return "ARCHIVE"
        if (ext == "txt") return "FILE"
        if (ext in archive || file.name.lowercase(Locale.US).endsWith(".tar.gz") ||
            file.name.lowercase(Locale.US).endsWith(".tar.bz2") ||
            file.name.lowercase(Locale.US).endsWith(".tar.xz")) return "ARCHIVE"
        if (ext in documents) return "DOCS"
        if (ext in codeFiles) return "FILE"

        val mime = try {
            java.net.URLConnection.guessContentTypeFromName(file.name)?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        }.orEmpty()
        return when {
            mime.startsWith("audio/") -> "AUDIO"
            mime.startsWith("image/") -> "PHOTO"
            mime.startsWith("video/") -> "VIDEO"
            mime in setOf("application/zip", "application/x-rar-compressed",
                "application/x-7z-compressed", "application/x-tar",
                "application/gzip", "application/x-bzip2") -> "ARCHIVE"
            mime.startsWith("text/") || mime in setOf(
                "application/pdf", "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-powerpoint",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            ) -> "DOCS"
            else -> "OTHER"
        }
    }

    private fun key(root: File) = root.absolutePath

    fun cached(root: File, category: String): List<File>? {
        val entry = cache[key(root)] ?: return null
        if (System.currentTimeMillis() - entry.createdAt > CACHE_TTL_MS) return null
        return entry.categories[category] ?: emptyList()
    }

    /**
     * Satu traversal untuk seluruh kategori. Permintaan kategori lain saat scan
     * berjalan ikut menunggu hasil yang sama, bukan memulai traversal kedua.
     */
    fun request(root: File, category: String, onReady: () -> Unit) {
        cached(root, category)?.let {
            onReady()
            return
        }
        val rootKey = key(root)
        var shouldStart = false
        synchronized(pendingLock) {
            val callbacks = pending[rootKey]
            if (callbacks != null) {
                callbacks.add(onReady)
            } else {
                pending[rootKey] = mutableListOf(onReady)
                shouldStart = true
            }
        }
        if (!shouldStart) return
        executor.execute {
            val result = scanAll(root)
            cache[rootKey] = CachedCatalog(System.currentTimeMillis(), result)
            val callbacks = synchronized(pendingLock) { pending.remove(rootKey).orEmpty() }
            callbacks.forEach { callback -> try { callback() } catch (_: Exception) {} }
        }
    }

    fun invalidate() {
        cache.clear()
    }

    private fun scanAll(root: File): Map<String, List<File>> {
        val results = mutableMapOf<String, MutableList<File>>()
        val stack = ArrayDeque<File>()
        val visited = HashSet<String>()
        stack.addLast(root)

        while (stack.isNotEmpty()) {
            val directory = stack.removeLast()
            val canonical = try { directory.canonicalPath } catch (_: Exception) {
                directory.absolutePath
            }
            if (!visited.add(canonical)) continue
            val children = try { directory.listFiles() } catch (_: SecurityException) { null }
                ?: continue
            for (child in children) {
                try {
                    val name = child.name
                    if (directory.absolutePath == File(root, "Android").absolutePath &&
                        (name.equals("data", true) || name.equals("obb", true))) continue
                    if (child.isDirectory) {
                        if (child.canRead()) stack.addLast(child)
                    } else if (child.isFile && child.canRead()) {
                        categoryOf(child)?.let { category ->
                            results.getOrPut(category) { mutableListOf() }.add(child)
                        }
                        // TXT tetap dokumen, tetapi juga tersedia di kategori File
                        // agar bisa dibuka cepat saat mengedit kode/konfigurasi.
                        if (child.extension.equals("txt", true)) {
                            results.getOrPut("FILE") { mutableListOf() }.add(child)
                        }
                    }
                } catch (_: SecurityException) {
                } catch (_: Exception) {
                }
            }
        }

        val comparator = compareBy<File>({ it.name.lowercase(Locale.US) })
        val docs = results["DOCS"].orEmpty()
        val docRank = mapOf(
            "pdf" to 0, "doc" to 1, "docx" to 1,
            "xls" to 2, "xlsx" to 2, "csv" to 2,
            "ppt" to 3, "pptx" to 3
        )
        results["DOCS"] = docs.sortedWith(
            compareBy<File>({ docRank[it.extension.lowercase(Locale.US)] ?: 4 })
                .then(comparator)
        ).toMutableList()
        val archiveRank = listOf(
            ".zip", ".rar", ".7z", ".tar", ".tar.gz", ".tgz",
            ".tar.bz2", ".tar.xz", ".gz", ".iso"
        )
        results["ARCHIVE"] = results["ARCHIVE"].orEmpty().sortedWith(
            compareBy<File>({ file ->
                val lower = file.name.lowercase(Locale.US)
                archiveRank.indexOfFirst { lower.endsWith(it) }.let { if (it < 0) archiveRank.size else it }
            }).then(comparator)
        ).toMutableList()
        return results.mapValues { it.value.toList() }
    }
}
