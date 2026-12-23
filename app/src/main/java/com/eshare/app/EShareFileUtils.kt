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
        val visited = HashSet<String>()
        while (stack.isNotEmpty() && count < 30000) {
            val current = stack.removeAt(stack.lastIndex)
            try {
                val currentPath = current.toPath()
                if (java.nio.file.Files.isSymbolicLink(currentPath)) continue
                val canonical = current.canonicalPath
                if (!visited.add(canonical)) continue
                val children = current.listFiles() ?: continue
                for (child in children) {
                    if (count >= 30000) break
                    try {
                        val childPath = child.toPath()
                        if (java.nio.file.Files.isSymbolicLink(childPath)) continue
                        if (java.nio.file.Files.isDirectory(childPath)) {
                            stack.add(child)
                        } else if (java.nio.file.Files.isRegularFile(childPath)) {
                            count++
                            total += child.length().coerceAtLeast(0L)
                        }
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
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
