package io.github.julssvanderhaack.luna.fs

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * What folders take up with everything in them, for the lists («Espacio que ocupan las
 * carpetas» of desktop Luna). Only the ones on screen, one after another, and remembered
 * while the folder doesn't change; what changes deep inside can't be seen from here, so
 * coming back after a minute measures again.
 */
class DirSizes(private val scope: CoroutineScope) {
    private class Known(val modified: Long, val at: Long)

    private val known = HashMap<String, Known>()
    private val _sizes = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Path → bytes, of the ones measured so far. */
    val sizes: StateFlow<Map<String, Long>> = _sizes

    private var job: Job? = null

    /** Measures the [dirs] that need it, dropping whatever it was doing. Call it with what's on screen. */
    fun want(dirs: List<FileEntry>, now: Long = System.currentTimeMillis()) {
        val todo = synchronized(known) {
            dirs.filter { d -> d.isDir && !d.isLink && known[d.path].let { it == null || it.modified != d.modified || now - it.at > FRESH } }
        }
        job?.cancel()
        if (todo.isEmpty()) return
        job = scope.launch(Dispatchers.IO) {
            val got = HashMap<String, Long>()
            var last = System.nanoTime()
            fun show() {
                if (got.isEmpty()) return
                val some = HashMap(got)
                got.clear()
                _sizes.update { old -> (if (old.size > MAX) emptyMap() else old) + some }
                last = System.nanoTime()
            }
            for (d in todo) {
                if (!isActive) return@launch
                got[d.path] = dirSize(File(d.path))
                synchronized(known) { known[d.path] = Known(d.modified, System.currentTimeMillis()) }
                // they show up in small batches, not one redraw each
                if (System.nanoTime() - last > 150_000_000) show()
            }
            show()
        }
    }

    /** Everything is measured again the next time it's asked for; meanwhile the old figures stay. */
    fun stale() = synchronized(known) { known.clear() }

    private companion object {
        const val FRESH = 60_000L
        const val MAX = 5_000
    }
}

/** Everything under [dir], links not followed; what can't be read counts as nothing. */
suspend fun dirSize(dir: File): Long {
    var total = 0L
    val stack = ArrayDeque<File>().apply { add(dir) }
    while (stack.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        for (f in stack.removeLast().listFiles() ?: continue) {
            val a = runCatching { Files.readAttributes(f.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS) }.getOrNull() ?: continue
            if (a.isDirectory) stack.add(f) else total += a.size()
        }
    }
    return total
}
