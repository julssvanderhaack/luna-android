package io.github.julssvanderhaack.luna.fs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

/**
 * Desktop Luna's «Buscar duplicados»: same size → same first 64 KB → same everything. A file
 * that can't be read whole is nobody's duplicate, and links aren't followed.
 */
object Duplicates {
    private const val HEAD = 64 * 1024

    /** Equal files, the oldest one first: that's the one to keep. */
    data class Group(val size: Long, val files: List<FileEntry>) {
        /** What there'd be to gain. */
        val waste get() = size * (files.size - 1)
    }

    data class Options(val hidden: Boolean = false, val min: Long = 1024)

    sealed interface Step {
        data class Seen(val files: Int) : Step
        data class Reading(val done: Int, val total: Int) : Step
    }

    /** [roots] without the ones that are inside another: nothing is looked at twice. */
    fun distinctRoots(roots: List<String>): List<String> =
        roots.map { it.trimEnd('/').ifEmpty { "/" } }.distinct().let { all -> all.filter { r -> all.none { it != r && Paths.isInside(r, it) } } }

    private suspend fun walk(roots: List<String>, o: Options, step: (Step) -> Unit): List<FileEntry> {
        val out = ArrayList<FileEntry>()
        val dirs = ArrayDeque(distinctRoots(roots).map(::File))
        while (dirs.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = dirs.removeFirst()
            for (f in dir.listFiles().orEmpty()) {
                if (f.name.startsWith('.') && (!o.hidden || f.name == Trash.DIR)) continue
                // other apps' folders: unreadable, and not yours to tidy up
                if (f.path == "/storage/emulated/0/Android") continue
                val a = runCatching { Files.readAttributes(f.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS) }.getOrNull() ?: continue
                if (a.isDirectory) dirs.addLast(f)
                else if (a.isRegularFile && a.size() >= maxOf(1, o.min)) {
                    out += FileEntry(f.name, f.path, false, a.size(), a.lastModifiedTime().toMillis())
                    if (out.size % 500 == 0) step(Step.Seen(out.size))
                }
            }
        }
        step(Step.Seen(out.size))
        return out
    }

    /** Null if it can't be read to the end. */
    private suspend fun hash(path: String, limit: Long, buf: ByteArray): String? {
        val md = MessageDigest.getInstance("SHA-256")
        var left = limit
        try {
            File(path).inputStream().use { input ->
                while (left > 0) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) return null
                    md.update(buf, 0, n)
                    left -= n
                }
            }
        } catch (_: java.io.IOException) {
            return null
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun identity(path: String): Any? = runCatching { Files.readAttributes(File(path).toPath(), BasicFileAttributes::class.java).fileKey() }.getOrNull()

    /** Groups of equal files under [roots], the ones that take up the most first. */
    suspend fun find(roots: List<String>, o: Options = Options(), step: (Step) -> Unit = {}): List<Group> {
        val same = walk(roots, o, step).groupBy { it.size }.filterValues { it.size > 1 }.toSortedMap()
        val total = same.values.sumOf { it.size }
        val buf = ByteArray(256 * 1024)
        val out = ArrayList<Group>()
        var done = 0
        var last = 0L
        for ((size, list) in same) {
            // two names of one file (hard links) are one file: taking one away frees nothing
            val ids = HashSet<Any>()
            val heads = HashMap<String, MutableList<FileEntry>>()
            for (e in list) {
                done++
                val now = System.nanoTime()
                if (now - last > 100_000_000) {
                    last = now
                    step(Step.Reading(done, total))
                }
                val id = identity(e.path)
                if (id != null && !ids.add(id)) continue
                hash(e.path, minOf(size, HEAD.toLong()), buf)?.let { heads.getOrPut(it) { ArrayList() } += e }
            }
            for (alike in heads.values.filter { it.size > 1 }) {
                val groups = if (size <= HEAD) listOf(alike) else {
                    val whole = HashMap<String, MutableList<FileEntry>>()
                    for (e in alike) hash(e.path, size, buf)?.let { whole.getOrPut(it) { ArrayList() } += e }
                    whole.values.filter { it.size > 1 }
                }
                groups.mapTo(out) { g -> Group(size, g.sortedWith(compareBy({ it.modified }, { it.path }))) }
            }
        }
        return out.sortedWith(compareByDescending<Group> { it.waste }.thenBy { it.files[0].path })
    }
}
