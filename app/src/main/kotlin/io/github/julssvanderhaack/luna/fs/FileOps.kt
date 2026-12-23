package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.formatSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** What a running operation reports to its card. */
data class Progress(
    val title: String,
    val current: String = "",
    val done: Long = 0,
    val total: Long = 0,
    /** [done] and [total] are bytes on their way somewhere, so there's a speed and a time left; otherwise they count things. */
    val bytes: Boolean = false,
    /** Still adding up what there is to do. */
    val counting: Boolean = false,
    val files: Int = 0,
    val filesDone: Int = 0,
    /** Folders the current file comes from and goes to. */
    val from: String = "",
    val to: String = "",
) {
    val fraction get() = if (counting || total <= 0) null else (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
}

/** Sizes and counts of a selection, for progress totals and Propiedades. */
data class Tally(val files: Int = 0, val folders: Int = 0, val bytes: Long = 0) {
    operator fun plus(o: Tally) = Tally(files + o.files, folders + o.folders, bytes + o.bytes)
}

/** A name that already exists where something is being pasted. */
data class Conflict(val incoming: FileEntry, val existing: FileEntry)

enum class Choice { REPLACE, KEEP_BOTH, SKIP }

data class Answer(val choice: Choice, val forAll: Boolean = false)

/**
 * What a paste did, item by item (source → the path it ended up at), so it can be undone:
 * only what got there, also when it was cancelled or something failed half-way.
 */
data class Transfer(
    val pairs: List<Pair<String, String>>,
    /** Which of those took the place of something: that can't be brought back. */
    val replaced: Set<String> = emptySet(),
    /** Folders a move made and couldn't fill: undoing it takes them away if they're left empty. */
    val half: List<String> = emptyList(),
) {
    val created get() = pairs.map { it.second }
}

/** «foto.jpg», or «3 elementos». */
fun what(names: List<String>): String = if (names.size == 1) "«${names[0]}»" else tr("%1 elementos", names.size)

/**
 * Copy, move, delete and compress between any two [Vfs]: local↔local,
 * local↔remote, remote↔remote. A name that's already taken asks [ask]
 * (replace — merge for folders —, keep both as «nombre (2)», or skip).
 *
 * The rules are desktop Luna's: something is only replaced once the new one is
 * whole; a source is only deleted once its copy is; what fails is noted in
 * [errors] and the rest goes on; and cancelling says what had been done.
 */
class FileOps(
    private val report: (Progress) -> Unit = {},
    private val ask: suspend (Conflict) -> Answer = { Answer(Choice.KEEP_BOTH, true) },
) {
    private val buf = ByteArray(256 * 1024)
    private var progress = Progress("")
    private var allFiles: Choice? = null
    private var allDirs: Choice? = null

    /** What went wrong without stopping the rest; shown together when the operation ends. */
    val errors = ArrayList<String>()

    /** Cancelling cut [transfer], [move], [trash] or [delete] short: what they return is what was done. */
    var cancelled = false
        internal set

    private fun say(p: Progress) {
        progress = p
        report(p)
    }

    suspend fun tally(vfs: Vfs, entries: List<FileEntry>): Tally {
        var t = Tally()
        for (e in entries) {
            currentCoroutineContext().ensureActive()
            t += if (e.isDir && !e.isLink) Tally(folders = 1) + tally(vfs, vfs.list(e.path)) else Tally(files = 1, bytes = e.size)
        }
        return t
    }

    // ---- copying and moving ----

    /** [entries] into [dstDir], as Pegar does. */
    suspend fun transfer(src: Vfs, entries: List<FileEntry>, dst: Vfs, dstDir: String, move: Boolean): Transfer {
        val dir = dstDir.trimEnd('/').ifEmpty { "/" }
        val names = what(entries.map { it.name })
        say(
            Progress(
                when {
                    move -> tr("Moviendo %1", names)
                    src.id != LocalVfs.id && dst.id == LocalVfs.id -> tr("Descargando %1", names)
                    src.id == LocalVfs.id && dst.id != LocalVfs.id -> tr("Subiendo %1", names)
                    else -> tr("Copiando %1", names)
                },
                bytes = true, to = dir,
            ),
        )
        return Copier(src, dst, dir, move, exact = false).run(entries.map { it to Paths.join(dir, it.name) })
    }

    /**
     * Each path to exactly the other one, making the folders it needs; never over something
     * that's there. For undoing and redoing: [title] says which.
     */
    suspend fun move(src: Vfs, pairs: List<Pair<String, String>>, dst: Vfs, title: String): Transfer {
        say(Progress(title, bytes = true, to = pairs.firstOrNull()?.let { Paths.parent(it.second) }.orEmpty()))
        val items = pairs.mapNotNull { (a, b) ->
            val e = src.stat(a)
            if (e == null) errors += tr("«%1» ya no está", Paths.name(a))
            e?.let { it to b }
        }
        return Copier(src, dst, "", move = true, exact = true).run(items)
    }

    /**
     * Each path to exactly the other one and in the place of what's there: for «Comparar
     * carpetas», which has already shown what is going to be replaced.
     */
    suspend fun copyOver(src: Vfs, pairs: List<Pair<String, String>>, dst: Vfs, title: String): Transfer {
        say(Progress(title, bytes = true, to = pairs.firstOrNull()?.let { Paths.parent(it.second) }.orEmpty()))
        allFiles = Choice.REPLACE
        allDirs = Choice.REPLACE
        val items = pairs.mapNotNull { (a, b) -> src.stat(a)?.let { it to b } }
        return Copier(src, dst, "", move = false, exact = true, over = true).run(items)
    }

    /** Where something goes, once it's known what's there already. */
    private sealed interface Spot {
        data class Free(val path: String) : Spot
        data class Merge(val path: String) : Spot
        data class Replace(val path: String, val old: FileEntry) : Spot
        data object Skip : Spot
    }

    private suspend fun decide(c: Conflict): Choice {
        // «reemplazar todos» for files is no leave to throw away a folder that has the name of one
        val alike = c.incoming.isDir == c.existing.isDir
        if (alike) (if (c.incoming.isDir) allDirs else allFiles)?.let { return it }
        val a = ask(c)
        if (a.forAll && alike) if (c.incoming.isDir) allDirs = a.choice else allFiles = a.choice
        return a.choice
    }

    private inner class Copier(val src: Vfs, val dst: Vfs, val dir: String, val move: Boolean, val exact: Boolean, val over: Boolean = false) {
        private val one = src.id == dst.id
        private val pairs = ArrayList<Pair<String, String>>()
        private val replaced = LinkedHashSet<String>()
        private val half = ArrayList<String>()

        /** Top-level things still to do; what they add up to is worked out when the first one has to be copied. */
        private var rest = emptyList<FileEntry>()
        private var counted = false
        private var maxFile = Long.MAX_VALUE

        /** Folders being copied right now, from the outside in: a link back to one of them would never end. */
        private val inside = ArrayList<String>()

        /** What each folder of a server had: asked once per folder, not once per file. */
        private val seen = HashMap<String, HashMap<String, FileEntry>>()

        suspend fun run(items: List<Pair<FileEntry, String>>): Transfer {
            try {
                maxFile = dst.maxFile(dir.ifEmpty { "/" })
                rest = items.map { it.first }
                // a move inside one file system is a rename, nothing to add up
                if (!(move && one)) {
                    count()
                    // with names already taken some may be skipped, so there it's tried until it fills up
                    val free = if (exact) null else dst.free(dir)
                    if (free != null && progress.total > free && items.none { dst.exists(it.second) }) {
                        throw StopException(tr("No cabe: hacen falta %1 y quedan %2 libres", formatSize(progress.total), formatSize(free)))
                    }
                }
                items.forEachIndexed { i, (e, target) ->
                    currentCoroutineContext().ensureActive()
                    rest = items.subList(i, items.size).map { it.first }
                    first(e, target)
                }
            } catch (_: CancellationException) {
                cancelled = true
            } catch (s: StopException) {
                errors += s.message!!
            }
            return Transfer(pairs, replaced, half)
        }

        private suspend fun count() {
            say(progress.copy(counting = true))
            val t = tally(src, rest)
            counted = true
            say(progress.copy(counting = false, total = progress.done + t.bytes, files = progress.filesDone + t.files))
        }

        private fun key(name: String) = if (dst.ignoresCase) name.lowercase() else name

        private fun existing(path: String): FileEntry? {
            if (dst.id == LocalVfs.id) return dst.stat(path)
            val names = seen.getOrPut(Paths.parent(path)) {
                // a folder you can put things in but not look at: then one by one
                try { dst.list(Paths.parent(path)).associateByTo(HashMap()) { key(it.name) } } catch (_: IOException) { return dst.stat(path) }
            }
            return names[key(Paths.name(path))]
        }

        private fun nowThere(path: String, e: FileEntry) {
            seen[Paths.parent(path)]?.put(key(Paths.name(path)), e.copy(name = Paths.name(path), path = path))
        }

        private fun freePath(e: FileEntry, dir: String) = Paths.join(dir, Paths.freeName(e.name, e.isDir) { existing(Paths.join(dir, it)) != null })

        private val parents = HashMap<String, String>()

        /** One of the things that were picked. */
        private suspend fun first(e: FileEntry, target: String) {
            val into = Paths.parent(target)
            if (one) {
                val from = parents.getOrPut(e.parent) { src.realPath(e.parent) }
                val to = parents.getOrPut(into) { dst.realPath(into) }
                if (e.isDir && Paths.isInside(to, if (e.isLink) src.realPath(e.path) else Paths.join(from, e.name))) {
                    errors += if (move) tr("No se puede mover «%1» dentro de sí misma", e.name) else tr("No se puede copiar «%1» dentro de sí misma", e.name)
                    return drop(e)
                }
                if (!exact && from == to) {
                    // cut and pasted where it was: nothing to do. Copied next to itself: always «nombre (2)»
                    if (!move) place(e, freePath(e, into), false)
                    return
                }
            }
            if (exact) {
                try {
                    makeParents(into)
                } catch (x: Exception) {
                    failed(e, x)
                    return
                }
                if (over) {
                    put(e, target, fresh = false, remove = move)
                    return
                }
                if (existing(target) != null) {
                    errors += tr("Ya hay algo en «%1»: «%2» se queda donde está", target, e.name)
                    return drop(e)
                }
                place(e, target, move)
            } else put(e, target, fresh = false, remove = move)
        }

        private fun makeParents(dir: String) {
            if (dir == "/" || dst.exists(dir)) return
            makeParents(Paths.parent(dir))
            dst.mkdir(dir)
        }

        private suspend fun spot(e: FileEntry, target: String): Spot {
            val old = existing(target) ?: return Spot.Free(target)
            return when (decide(Conflict(e, old))) {
                Choice.SKIP -> Spot.Skip
                Choice.KEEP_BOTH -> Spot.Free(freePath(e, Paths.parent(target)))
                Choice.REPLACE -> if (e.isDir && old.isDir) Spot.Merge(target) else Spot.Replace(target, old)
            }
        }

        /**
         * [e] at [target], asking if the name is taken ([fresh] = in a folder that was just
         * made, so it can't be). True when all of it got there and, moving, nothing stayed behind.
         */
        private suspend fun put(e: FileEntry, target: String, fresh: Boolean, remove: Boolean): Boolean {
            currentCoroutineContext().ensureActive()
            return when (val s = if (fresh) Spot.Free(target) else spot(e, target)) {
                Spot.Skip -> {
                    drop(e)
                    false
                }
                is Spot.Free -> place(e, s.path, remove)
                // folders merge: what's inside goes one by one, asking again on clashes
                is Spot.Merge -> folder(e, s.path, remove, made = false)
                is Spot.Replace -> replace(e, s.path, s.old, remove)
            }
        }

        /** [target] is free: renamed there if it can be, copied if not. */
        private suspend fun place(e: FileEntry, target: String, remove: Boolean): Boolean {
            if (remove && one) {
                val moved = try {
                    src.move(e.path, target)
                } catch (x: Exception) {
                    return failed(e, x)
                }
                if (moved) {
                    drop(e.copy(path = target), dst)
                    pairs += e.path to target
                    nowThere(target, e)
                    return true
                }
                // another drive after all
                if (!counted) count()
            }
            return if (e.isDir) folder(e, target, remove, made = true) else file(e, target, remove)
        }

        private suspend fun folder(e: FileEntry, target: String, remove: Boolean, made: Boolean): Boolean {
            if (e.isLink) {
                val real = src.realPath(e.path)
                if (inside.any { Paths.isInside(src.realPath(it), real) } || one && Paths.isInside(dst.realPath(Paths.parent(target)), real)) {
                    errors += tr("«%1» es un enlace a una carpeta que lo contiene: no se ha copiado", e.name)
                    return false
                }
            }
            val kids: List<FileEntry>
            try {
                kids = src.list(e.path).sortedWith { a, b -> naturalCompare(a.name, b.name) }
                if (made) {
                    dst.mkdir(target)
                    nowThere(target, e)
                }
            } catch (x: Exception) {
                return failed(e, x)
            }
            val before = pairs.size
            var whole = false
            inside += e.path
            try {
                var all = true
                // what a link points to isn't the link's: moving it only takes the link away
                for (c in kids) all = put(c, Paths.join(target, c.name), fresh = made, remove = remove && !e.isLink) && all
                // last: putting things in changes it
                if (made && e.modified > 0) runCatching { dst.setModified(target, e.modified) }
                whole = all && (!remove || gone(e))
            } finally {
                inside.removeAt(inside.lastIndex)
                if (made) {
                    // a folder that wasn't there is one thing to undo, half full or not; but moving,
                    // what did get there has to go back into the one that stayed
                    if (whole || !remove) {
                        cutPairs(before)
                        pairs += e.path to target
                    } else half += target
                }
            }
            return whole
        }

        private fun cutPairs(size: Int) {
            while (pairs.size > size) pairs.removeAt(pairs.lastIndex)
        }

        private suspend fun file(e: FileEntry, target: String, remove: Boolean): Boolean {
            val at = copyFile(e, target, remove) ?: return false
            pairs += e.path to at
            return !remove || gone(e)
        }

        /** The new one next to the old one and, once it's whole, in its place. */
        private suspend fun replace(e: FileEntry, target: String, old: FileEntry, remove: Boolean): Boolean {
            if (one && (src.same(e.path, target) || Paths.isInside(src.realPath(e.path), src.realPath(target)))) {
                errors += tr("«%1» no se puede reemplazar por sí mismo", old.name)
                drop(e)
                return false
            }
            val tmp = temporary(dst, target)
            val before = pairs.size
            val renamed = remove && one && runCatching { src.move(e.path, tmp) }.getOrDefault(false)
            var whole = renamed
            if (!renamed) try {
                if (remove && one && !counted) count()
                whole = if (e.isDir) folder(e, tmp, remove = false, made = true) else copyFile(e, tmp, remove) != null
            } finally {
                cutPairs(before)
                half.remove(tmp)
                if (!whole) discard(tmp)
            }
            if (!whole) return false
            try {
                swapIn(tmp, target, old, e.isDir)
            } catch (x: Exception) {
                if (renamed) runCatching { src.move(tmp, e.path) } else discard(tmp)
                return failed(e, x)
            }
            if (renamed) drop(e.copy(path = target), dst)
            pairs += e.path to target
            replaced += target
            nowThere(target, e)
            return renamed || !remove || gone(e)
        }

        private fun discard(tmp: String) {
            runCatching { dst.stat(tmp)?.let { dst.delete(it) } }
        }

        /** Leaves [target] as it was if anything goes wrong. */
        private fun swapIn(tmp: String, target: String, old: FileEntry, isDir: Boolean) {
            if (!isDir && !old.isDir && dst.replace(tmp, target)) return
            val aside = temporary(dst, target)
            if (!dst.move(target, aside)) throw IOException(tr("no se ha podido apartar el que había"))
            try {
                if (!dst.move(tmp, target)) throw IOException(tr("no se ha podido poner en su sitio"))
            } catch (x: Exception) {
                runCatching { dst.move(aside, target) }
                throw x
            }
            runCatching { dst.delete(old.copy(path = aside)) }
        }

        /** What [e] holds, at [target]; returns where it ended up, or null (and why, in [errors]) if it couldn't be. */
        private suspend fun copyFile(e: FileEntry, target: String, remove: Boolean): String? {
            say(progress.copy(current = e.name, from = e.parent))
            // a big one arrives under a hidden name: half a film never passes for a whole one
            val at = if (dst.id == LocalVfs.id && e.size > BIG) temporary(dst, target) else target
            val before = progress.done
            var end = target
            try {
                if (e.size > maxFile) throw IOException(tr("ocupa más de 4 GB y esta unidad (FAT32) no los admite"))
                val n = src.openRead(e.path).use { input -> dst.openWrite(at).use { output -> pump(input, output) } }
                // a server that hangs up looks just like the end of the file
                if (n < e.size && n < (src.stat(e.path)?.size ?: 0)) throw IOException(tr("se ha quedado a medias"))
                if (remove) {
                    // the only one left is about to be this one
                    dst.sync(at)
                    val there = if (dst.id == LocalVfs.id) n else dst.stat(at)?.size ?: 0
                    if (there in 1 until n) throw IOException(tr("se ha quedado a medias"))
                }
                if (e.modified > 0) runCatching { dst.setModified(at, e.modified) }
                if (at != target) {
                    // another operation may have taken the name meanwhile
                    if (dst.exists(target)) end = Paths.join(Paths.parent(target), Paths.freeName(Paths.name(target), false) { dst.exists(Paths.join(Paths.parent(target), it)) })
                    if (!dst.move(at, end)) throw IOException(tr("no se ha podido poner en su sitio"))
                }
            } catch (c: CancellationException) {
                runCatching { dst.deleteOne(at, false) }
                throw c
            } catch (x: Exception) {
                runCatching { dst.deleteOne(at, false) }
                progress = progress.copy(done = before)
                failed(e, x)
                return null
            }
            nowThere(end, e)
            say(progress.copy(filesDone = progress.filesDone + 1))
            return end
        }

        /** Takes the source away now that its copy is whole. */
        private fun gone(e: FileEntry): Boolean = try {
            src.deleteOne(e.path, e.isDir && !e.isLink)
            true
        } catch (x: Exception) {
            lost(x)
            errors += tr("«%1» se ha copiado, pero no se ha podido borrar el original: %2", e.name, reason(x))
            false
        }

        private suspend fun failed(e: FileEntry, x: Exception): Boolean {
            lost(x)
            errors += if (move) tr("No se ha podido mover «%1»: %2", e.name, reason(x)) else tr("No se ha podido copiar «%1»: %2", e.name, reason(x))
            drop(e)
            return false
        }

        /** Stops everything when nothing else can work either. */
        private fun lost(x: Exception) {
            if (x is StopException) throw x
            if (isFull(x)) throw StopException(tr("No queda sitio en el destino: no se ha copiado todo"))
            fun there(v: Vfs, d: String) = v.isOpen && runCatching { v.exists(d) }.getOrDefault(false)
            if (dir.isNotEmpty() && !there(dst, dir)) throw StopException(tr("Se ha perdido el acceso a «%1»: no se ha copiado todo", Paths.name(dir)))
            val from = rest.first().parent
            if (!there(src, from)) throw StopException(tr("Se ha perdido el acceso a «%1»: no se ha copiado todo", Paths.name(from)))
        }

        /** [e] isn't going to be copied: it leaves the total, instead of making the speed jump. */
        private suspend fun drop(e: FileEntry, on: Vfs = src) {
            if (!counted) return
            val t = if (e.isDir && !e.isLink) {
                try { tally(on, listOf(e)) } catch (_: IOException) { Tally() }
            } else Tally(files = 1, bytes = e.size)
            say(progress.copy(total = maxOf(progress.done, progress.total - t.bytes), files = maxOf(progress.filesDone, progress.files - t.files)))
        }
    }

    /** Copies one stream into the other and returns how much there was. */
    suspend fun pump(input: java.io.InputStream, output: java.io.OutputStream): Long {
        var last = 0L
        var all = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            all += n
            progress = progress.copy(done = progress.done + n)
            // reporting every chunk would flood the UI with recompositions
            val now = System.nanoTime()
            if (now - last > 100_000_000) {
                last = now
                report(progress)
                currentCoroutineContext().ensureActive()
            }
        }
        return all
    }

    // ---- names ----

    /**
     * New names, all at once, so swaps (a↔b), chains (1→2, 2→3) and changes of capitals work.
     * Nothing is ever renamed over something else: that one is left as it was and noted in
     * [errors]. Returns the ones that were done.
     */
    suspend fun rename(v: Vfs, pairs: List<Pair<String, String>>): List<Pair<String, String>> {
        val todo = pairs.filter { (a, b) -> a != b }
        fun key(p: String) = if (v.ignoresCase) p.lowercase() else p
        val sources = todo.map { key(it.first) }.toSet()
        val done = ArrayList<Pair<String, String>>()
        say(progress.copy(done = 0, total = todo.size.toLong()))
        fun step(name: String) = say(progress.copy(current = name, done = done.size.toLong()))

        if (todo.none { key(it.second) in sources }) {
            for ((a, b) in todo) {
                if (!currentCoroutineContext().isActive) {
                    cancelled = true
                    break
                }
                step(Paths.name(a))
                renameOne(v, a, b)?.let { errors += it } ?: done.add(a to b)
            }
            return done
        }
        // through names nobody has; half-way it can't be left, so this isn't cancelled
        return withContext(NonCancellable) {
            val aside = todo.mapNotNull { (a, b) ->
                val tmp = temporary(v, a)
                val why = renameOne(v, a, tmp)
                if (why != null) errors += why
                if (why == null) Triple(a, tmp, b) else null
            }
            // the ones that find their name taken go back at the end, when the others have moved out
            val back = aside.filter { (a, tmp, b) ->
                step(Paths.name(a))
                val why = renameOne(v, tmp, b, called = a)
                if (why == null) done += a to b else errors += why
                why != null
            }
            for ((a, tmp, _) in back) {
                val home = if (v.exists(a)) Paths.join(Paths.parent(a), Paths.freeName(Paths.name(a), false) { v.exists(Paths.join(Paths.parent(a), it)) }) else a
                if (renameOne(v, tmp, home) != null) errors += tr("«%1» se ha quedado como «%2»", Paths.name(a), Paths.name(tmp))
                else if (home != a) errors += tr("«%1» se ha quedado como «%2»", Paths.name(a), Paths.name(home))
            }
            done
        }
    }

    /** Null, or why it couldn't be. */
    private fun renameOne(v: Vfs, a: String, b: String, called: String = a): String? = try {
        when {
            v.exists(b) -> tr("No se ha podido renombrar «%1»: ya existe «%2»", Paths.name(called), Paths.name(b))
            !v.move(a, b) -> tr("No se ha podido renombrar «%1»", Paths.name(called))
            else -> null
        }
    } catch (x: Exception) {
        tr("No se ha podido renombrar «%1»: %2", Paths.name(called), reason(x))
    }

    // ---- deleting ----

    /** Lets [Archives] and [Pgp] share the progress card. */
    fun begin(title: String, total: Long = 0, bytes: Boolean = false) = say(Progress(title, total = total, bytes = bytes))

    fun current(name: String) = say(progress.copy(current = name))

    /** One more thing done, when the card counts things. */
    fun next(name: String = "") = say(progress.copy(done = progress.done + 1, current = name.ifEmpty { progress.current }))

    /** For good. What can't be deleted is noted and the rest goes on; returns the ones that are gone. */
    suspend fun delete(vfs: Vfs, entries: List<FileEntry>): List<FileEntry> {
        begin(tr("Eliminando %1", what(entries.map { it.name })), entries.size.toLong())
        val out = ArrayList<FileEntry>()
        try {
            entries.forEachIndexed { i, e ->
                say(progress.copy(current = e.name, done = i.toLong()))
                if (remove(vfs, e)) out += e
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        return out
    }

    private suspend fun remove(vfs: Vfs, e: FileEntry): Boolean {
        currentCoroutineContext().ensureActive()
        try {
            if (e.isDir && !e.isLink) {
                var all = true
                for (c in vfs.list(e.path)) {
                    current(c.name)
                    all = remove(vfs, c) && all
                }
                // what's left inside has already said why
                if (!all) return false
            }
            vfs.deleteOne(e.path, e.isDir && !e.isLink)
            return true
        } catch (c: CancellationException) {
            throw c
        } catch (x: Exception) {
            if (!vfs.isOpen) throw IOException(tr("Se ha cortado la conexión con el servidor"), x)
            errors += tr("No se ha podido eliminar «%1»: %2", e.name, reason(x))
            return false
        }
    }

    /** Local files into the trash of the volume each is on ([rootOf]). */
    suspend fun trash(entries: List<FileEntry>, rootOf: (String) -> String?): List<TrashItem> {
        begin(tr("Moviendo a la papelera %1", what(entries.map { it.name })), entries.size.toLong())
        val out = ArrayList<TrashItem>()
        for (e in entries) {
            if (!currentCoroutineContext().isActive) {
                cancelled = true
                break
            }
            current(e.name)
            try {
                out += Trash.put(File(e.path), rootOf(e.path) ?: throw IOException(tr("no está en un almacenamiento con papelera")))
            } catch (x: Exception) {
                errors += tr("No se ha podido mover «%1» a la papelera: %2", e.name, reason(x))
            }
            next()
        }
        return out
    }

    /** Out of the trash; returns what came back and the path it went to. */
    suspend fun restore(items: List<TrashItem>, exact: Boolean = false): List<Pair<TrashItem, String>> {
        begin(tr("Restaurando %1", what(items.map { Paths.name(it.originalPath) })), items.size.toLong())
        val out = ArrayList<Pair<TrashItem, String>>()
        for (i in items) {
            if (!currentCoroutineContext().isActive) {
                cancelled = true
                break
            }
            current(Paths.name(i.originalPath))
            try {
                out += i to Trash.restore(i, exact)
            } catch (x: Exception) {
                errors += tr("No se ha podido restaurar «%1»: %2", Paths.name(i.originalPath), reason(x))
            }
            next()
        }
        return out
    }

    // ---- archives ----

    /** Compresses [entries] (which share a folder) into [target], keeping folder structure. */
    suspend fun compress(vfs: Vfs, entries: List<FileEntry>, target: String, format: ArchiveFormat) {
        val title = tr("Comprimiendo %1", what(entries.map { it.name }))
        say(Progress(title, bytes = true, counting = true))
        begin(title, tally(vfs, entries).bytes, bytes = true)
        try {
            Archives.create(vfs, entries, target, format, this)
        } catch (t: Throwable) {
            runCatching { vfs.deleteOne(target, false) }
            throw t
        }
    }

    /**
     * Extracts [archive] (a local copy of [entry]) into a new folder in [into] (next to
     * [entry] by default) on [vfs], named after it; returns that folder. Entries can't
     * escape it ("zip slip").
     */
    suspend fun extract(vfs: Vfs, entry: FileEntry, archive: File, into: String = entry.parent): String {
        val out = Paths.join(into, Paths.freeName(Archives.stem(entry.name), true) { vfs.exists(Paths.join(into, it)) })
        vfs.mkdir(out)
        try {
            Archives.extract(archive, vfs, out, this)
        } catch (t: Throwable) {
            runCatching { vfs.delete(FileEntry(Paths.name(out), out, true, 0, 0)) }
            throw t
        }
        return out
    }

    private companion object {
        const val BIG = 8L * 1024 * 1024
    }
}

/** A hidden name next to [path] that nobody has: it starts with the original one, in case it's ever left behind. */
internal fun temporary(v: Vfs, path: String): String {
    while (true) {
        val id = java.lang.Long.toString(kotlin.random.Random.nextLong(1L shl 40), 36)
        val p = Paths.join(Paths.parent(path), ".luna-tmp-$id-${Paths.name(path).take(40)}")
        if (!v.exists(p)) return p
    }
}
