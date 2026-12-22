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
    private data class CachedFiles(val createdAt: Long, val files: List<File>)
    private val cache = ConcurrentHashMap<String, CachedFiles>()
    private val loading = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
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
        "zst", "lz", "lzma", "lz4", "cab", "iso", "img", "dmg",
        "jar", "war", "ear", "cpio"
    )
    private val documents = setOf(
        "pdf", "doc", "docx", "dot", "dotx", "odt", "rtf", "txt",
        "md", "markdown", "tex", "wps", "pages", "xls", "xlsx",
        "xlsm", "xlsb", "ods", "csv", "tsv", "ppt", "pptx",
        "pps", "ppsx", "odp", "key", "epub", "mobi", "azw",
        "azw3", "html", "htm", "xml", "json", "log"
    )

    fun categoryOf(file: File): String? {
        if (!file.isFile) return null
        val ext = file.extension.lowercase(Locale.US)
        if (ext in audio) return "AUDIO"
        if (ext in photo) return "PHOTO"
        if (ext in video) return "VIDEO"
        if (ext in apk) return "APK"
        if (ext in archive) return "ARCHIVE"
        if (ext in documents) return "DOCS"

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
            // Semua ekstensi lain tetap masuk katalog Dokumen/Lainnya,
            // agar tidak ada file lokal yang hilang dari enam kategori utama.
            else -> "DOCS"
        }
    }

    private fun key(root: File, category: String) =
        root.absolutePath + "|" + category

    fun cached(root: File, category: String): List<File>? {
        val entry = cache[key(root, category)] ?: return null
        return if (System.currentTimeMillis() - entry.createdAt <= CACHE_TTL_MS) entry.files else null
    }

    fun request(root: File, category: String, onReady: () -> Unit) {
        val cacheKey = key(root, category)
        if (cached(root, category) != null) {
            onReady()
            return
        }
        if (!loading.add(cacheKey)) return
        executor.execute {
            val results = scan(root, category)
            cache[cacheKey] = CachedFiles(System.currentTimeMillis(), results)
            loading.remove(cacheKey)
            onReady()
        }
    }

    fun invalidate() {
        cache.clear()
    }

    private fun scan(root: File, category: String): List<File> {
        val results = ArrayList<File>()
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
                    // Android membatasi akses aplikasi biasa ke dua direktori ini.
                    if (directory.absolutePath == File(root, "Android").absolutePath &&
                        (name.equals("data", true) || name.equals("obb", true))) continue

                    if (child.isDirectory) {
                        if (child.canRead()) stack.addLast(child)
                    } else if (child.isFile && child.canRead() && categoryOf(child) == category) {
                        results.add(child)
                    }
                } catch (_: SecurityException) {
                } catch (_: Exception) {
                }
            }
        }
        return results
    }
}
