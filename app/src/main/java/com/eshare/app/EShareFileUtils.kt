package com.eshare.app

import android.content.ContentResolver
import android.provider.MediaStore
import java.io.File
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicLong

object EShareDirectoryCache {
    private data class Snapshot(val modified: Long, val checkedAt: Long, val entries: List<File>)
    private val cache = ConcurrentHashMap<String, Snapshot>()
    private const val CACHE_TTL_MS = 750L

    fun list(directory: File): List<File> {
        val key = try { directory.canonicalPath } catch (_: Exception) { directory.absolutePath }
        val now = android.os.SystemClock.elapsedRealtime()
        val modified = directory.lastModified()
        cache[key]?.takeIf {
            it.modified == modified && now - it.checkedAt <= CACHE_TTL_MS &&
                directory.isDirectory && directory.canRead()
        }?.let { return it.entries }
        val entries = try {
            if (!directory.isDirectory || !directory.canRead()) emptyList()
            else directory.listFiles()?.filter { child ->
                child.canRead() && !try {
                    java.nio.file.Files.isSymbolicLink(child.toPath())
                } catch (_: Exception) { true }
            }?.toList() ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
        cache[key] = Snapshot(directory.lastModified(), now, entries)
        return entries
    }

    fun invalidate(path: String? = null) {
        if (path == null) {
            cache.clear()
        } else {
            cache.remove(path)
            try { cache.remove(File(path).canonicalPath) } catch (_: Exception) {}
        }
    }
}

fun eshareIsHiddenEntry(file: File): Boolean {
    if (file.name.startsWith(".")) return true
    val uuidPattern = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )
    return uuidPattern.matches(file.name)
}

// Statistik folder dihitung di background, dibatasi per folder, dan disimpan sampai ada invalidasi.
object EShareFolderStats {
    private val cache = ConcurrentHashMap<String, Pair<Int, Long>>()
    private val loading: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val callbacks = ConcurrentHashMap<String, java.util.concurrent.CopyOnWriteArrayList<(Pair<Int, Long>) -> Unit>>()
    private val globalGeneration = AtomicLong(0L)
    private val keyGenerations = ConcurrentHashMap<String, AtomicLong>()
    private val executor = Executors.newFixedThreadPool(2)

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
        callbacks.computeIfAbsent(key) { java.util.concurrent.CopyOnWriteArrayList() }.add(onReady)
        if (!loading.add(key)) return
        val globalToken = globalGeneration.get()
        val keyToken = keyGenerations.computeIfAbsent(key) { AtomicLong(0L) }.get()
        executor.execute {
            val stats = compute(file)
            val isCurrent = globalGeneration.get() == globalToken &&
                (keyGenerations[key]?.get() ?: 0L) == keyToken
            val listeners = if (isCurrent) {
                cache[key] = stats
                callbacks.remove(key).orEmpty()
            } else emptyList()
            if (isCurrent) loading.remove(key)
            listeners.forEach { callback -> try { callback(stats) } catch (_: Exception) {} }
        }
    }

    fun invalidate(path: String? = null) {
        if (path == null) {
            globalGeneration.incrementAndGet()
            cache.clear()
            callbacks.clear()
            loading.clear()
        } else {
            keyGenerations.computeIfAbsent(path) { AtomicLong(0L) }.incrementAndGet()
            cache.remove(path)
            callbacks.remove(path)
            loading.remove(path)
        }
    }

    private fun compute(folder: File): Pair<Int, Long> {
        var count = 0
        var total = 0L
        val stack = ArrayDeque<File>()
        val visited = HashSet<String>()
        stack.addLast(folder)
        while (stack.isNotEmpty() && count < 30000 && !Thread.currentThread().isInterrupted) {
            val current = stack.removeLast()
            try {
                if (java.nio.file.Files.isSymbolicLink(current.toPath())) continue
            } catch (_: Exception) { continue }
            val canonical = try { current.canonicalPath } catch (_: Exception) { current.absolutePath }
            if (!visited.add(canonical)) continue
            val children = try { current.listFiles() } catch (_: Exception) { null } ?: continue
            for (child in children) {
                if (count >= 30000 || Thread.currentThread().isInterrupted) break
                try {
                    if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                    if (child.isDirectory) stack.addLast(child)
                    else if (child.isFile) {
                        count++
                        total += child.length().coerceAtLeast(0L)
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
 * Katalog kategori File Manager.
 * Audio/Photo/Video memakai MediaStore; kategori non-media memakai satu index
 * rekursif bersama yang dibangun sekali di background dan dipakai lintas kategori.
 */
object EShareFileCatalog {
    private val cache = ConcurrentHashMap<String, ConcurrentHashMap<String, List<File>>>()
    private val indexExecutor = Executors.newSingleThreadExecutor()
    private val mediaExecutor = Executors.newFixedThreadPool(2)
    private val pendingLock = Any()
    private val pending = HashMap<String, MutableList<() -> Unit>>()
    private val mediaPending = HashMap<String, MutableList<() -> Unit>>()
    private val indexJobs = ConcurrentHashMap<String, Future<*>>()
    private val generation = AtomicLong(0L)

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

    private fun rootKey(root: File) = root.absolutePath

    fun cached(root: File, category: String): List<File>? =
        cache[rootKey(root)]?.get(category)

    fun request(root: File, category: String, resolver: ContentResolver, onReady: () -> Unit) {
        val key = rootKey(root)
        val requestGeneration = generation.get()
        cached(root, category)?.let {
            onReady()
            return
        }

        if (category == "AUDIO" || category == "PHOTO" || category == "VIDEO") {
            val mediaKey = "$key|$category"
            synchronized(pendingLock) {
                if (cached(root, category) != null) {
                    onReady()
                    return
                }
                val callbacks = mediaPending[mediaKey]
                if (callbacks != null) callbacks.add(onReady)
                else {
                    mediaPending[mediaKey] = mutableListOf(onReady)
                    mediaExecutor.execute {
                        val result = queryMedia(resolver, category)
                        val ready = synchronized(pendingLock) {
                            if (generation.get() == requestGeneration) {
                                cache.getOrPut(key) { ConcurrentHashMap() }[category] = result
                                mediaPending.remove(mediaKey).orEmpty()
                            } else emptyList()
                        }
                        ready.forEach { callback -> try { callback() } catch (_: Exception) {} }
                    }
                }
            }
            return
        }

        var startIndex = false
        synchronized(pendingLock) {
            if (cached(root, category) != null) {
                onReady()
                return
            }
            val callbacks = pending[key]
            if (callbacks != null) callbacks.add(onReady)
            else {
                pending[key] = mutableListOf(onReady)
                startIndex = true
            }
        }
        if (!startIndex) return

        val task = FutureTask<Unit>({
            val result = scanNonMedia(root)
            val callbacks = synchronized(pendingLock) {
                if (!Thread.currentThread().isInterrupted && generation.get() == requestGeneration) {
                    cache.getOrPut(key) { ConcurrentHashMap() }.putAll(result)
                    pending.remove(key).orEmpty()
                } else emptyList()
            }
            callbacks.forEach { callback -> try { callback() } catch (_: Exception) {} }
            indexJobs.remove(key)
            Unit
        })
        indexJobs[key] = task
        indexExecutor.execute(task)
    }

    private fun queryMedia(resolver: ContentResolver, category: String): List<File> {
        val collection = when (category) {
            "AUDIO" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            "PHOTO" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(MediaStore.MediaColumns.DATA)
        val selection = when {
            android.os.Build.VERSION.SDK_INT >= 30 ->
                "${MediaStore.MediaColumns.IS_PENDING}=0 AND ${MediaStore.MediaColumns.IS_TRASHED}=0"
            android.os.Build.VERSION.SDK_INT >= 29 ->
                "${MediaStore.MediaColumns.IS_PENDING}=0"
            else -> null
        }
        val files = ArrayList<File>()
        try {
            resolver.query(
                collection,
                projection,
                selection,
                null,
                "${MediaStore.MediaColumns.DISPLAY_NAME} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val pathIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (pathIndex >= 0) {
                    while (cursor.moveToNext() && !Thread.currentThread().isInterrupted) {
                        val path = cursor.getString(pathIndex) ?: continue
                        if (path.isNotBlank()) files.add(File(path))
                    }
                }
            }
        } catch (_: Exception) {
        }
        return files
    }

    fun invalidate() {
        synchronized(pendingLock) {
            generation.incrementAndGet()
            pending.clear()
            mediaPending.clear()
            cache.clear()
        }
        indexJobs.values.forEach { it.cancel(true) }
        indexJobs.clear()
    }

    private fun scanNonMedia(root: File): Map<String, List<File>> {
        val results = mutableMapOf<String, MutableList<File>>()
        val stack = ArrayDeque<File>()
        val visited = HashSet<String>()
        stack.addLast(root)

        while (stack.isNotEmpty() && !Thread.currentThread().isInterrupted) {
            val directory = stack.removeLast()
            val canonical = try { directory.canonicalPath } catch (_: Exception) { directory.absolutePath }
            if (!visited.add(canonical)) continue
            val children = try { directory.listFiles() } catch (_: SecurityException) { null } ?: continue
            for (child in children) {
                if (Thread.currentThread().isInterrupted) break
                try {
                    val name = child.name
                    if (directory.absolutePath == File(root, "Android").absolutePath &&
                        (name.equals("data", true) || name.equals("obb", true))) continue
                    if (child.isDirectory) {
                        if (child.canRead()) stack.addLast(child)
                    } else if (child.isFile && child.canRead()) {
                        val category = categoryOf(child)
                        if (category != "AUDIO" && category != "PHOTO" && category != "VIDEO") {
                            if (category != null) results.getOrPut(category) { mutableListOf() }.add(child)
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        val comparator = compareBy<File>({ it.name.lowercase(Locale.US) })
        val docRank = mapOf("pdf" to 0, "doc" to 1, "docx" to 1, "xls" to 2, "xlsx" to 2, "csv" to 2, "ppt" to 3, "pptx" to 3)
        results["DOCS"] = results["DOCS"].orEmpty().sortedWith(
            compareBy<File>({ docRank[it.extension.lowercase(Locale.US)] ?: 4 }).then(comparator)
        ).toMutableList()
        val archiveRank = listOf(".zip", ".rar", ".7z", ".tar", ".tar.gz", ".tgz", ".tar.bz2", ".tar.xz", ".gz", ".iso")
        results["ARCHIVE"] = results["ARCHIVE"].orEmpty().sortedWith(
            compareBy<File>({ file ->
                val lower = file.name.lowercase(Locale.US)
                archiveRank.indexOfFirst { lower.endsWith(it) }.let { if (it < 0) archiveRank.size else it }
            }).then(comparator)
        ).toMutableList()
        val allNonMediaCategories = listOf("APK", "ARCHIVE", "DOCS", "FILE", "OTHER")
        allNonMediaCategories.forEach { category ->
            if (category !in results) results[category] = mutableListOf()
        }
        return results.mapValues { it.value.toList() }
    }
}
