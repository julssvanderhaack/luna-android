package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import java.io.IOException

/** Something that can be undone (and then redone), like desktop Luna's Ctrl+Z. */
sealed interface Undo {
    /** As the menu says it after «Deshacer»: «copiar «foto.jpg»», «mover 3 elementos»… */
    val label: String

    /** Things that went from the first path to the second one. */
    data class Moved(
        override val label: String,
        val from: String,
        val to: String,
        val pairs: List<Pair<String, String>>,
        /** New names, given all at once: swaps can't be undone one by one. */
        val renamed: Boolean = false,
        /** Folders made by a move that was cut short. */
        val half: List<String> = emptyList(),
    ) : Undo

    /**
     * Things that weren't there before: copies, a new folder, an archive, what came back from
     * the trash. Undoing takes them to the trash, never deletes them if there is one; redoing
     * brings them back.
     */
    data class Made(
        override val label: String,
        val vfs: String,
        val paths: List<String>,
        /** On a server there's no trash to bring them back from: how to make them again. */
        val again: Again? = null,
        val binned: List<TrashItem> = emptyList(),
    ) : Undo

    data class Trashed(override val label: String, val items: List<TrashItem>) : Undo

    sealed interface Again {
        data class Copy(val from: String, val entries: List<FileEntry>, val dir: String) : Again
        /** An empty file or folder. */
        data class Empty(val folder: Boolean) : Again
    }
}

/** Does [Undo] steps backwards and forwards; vfs ids and trash roots come from the app. */
class Undoer(
    private val vfs: (String) -> Vfs,
    private val rootOf: (String) -> String?,
    private val useTrash: () -> Boolean,
) {
    /** Paths on the phone that have changed, for the gallery to look at. */
    val touched = ArrayList<String>()

    /** Vfs id → what is now somewhere else. */
    val moved = ArrayList<Pair<String, Pair<String, String>>>()

    private fun touch(id: String, paths: Collection<String>) {
        if (id == LocalVfs.id) touched += paths
    }

    /**
     * The opposite of [u], or [u] again. Returns the step that would reverse that, with what
     * was really done; null if there's no going back.
     */
    suspend fun reverse(ops: FileOps, u: Undo, undo: Boolean): Undo? {
        val title = if (undo) tr("Deshaciendo %1", u.label) else tr("Rehaciendo %1", u.label)
        return when (u) {
            is Undo.Moved -> moved(ops, u, undo, title)
            is Undo.Made -> if (undo) unmake(ops, u) else remake(ops, u)
            is Undo.Trashed -> if (undo) {
                val back = ops.restore(u.items, exact = true)
                touched += back.map { it.second }
                if (back.isEmpty()) null
                else u.copy(items = back.map { (i, path) -> i.copy(originalPath = path) })
            } else {
                val items = ops.trash(u.items.mapNotNull { LocalVfs.stat(it.originalPath) }, rootOf)
                touched += items.map { it.originalPath }
                if (items.isEmpty()) null else u.copy(items = items)
            }
        }
    }

    private suspend fun moved(ops: FileOps, u: Undo.Moved, undo: Boolean, title: String): Undo? {
        val (a, b) = if (undo) u.to to u.from else u.from to u.to
        val pairs = if (undo) u.pairs.reversed().map { it.second to it.first } else u.pairs
        var half = emptyList<String>()
        val done = if (u.renamed) {
            ops.begin(title)
            ops.rename(vfs(a), pairs)
        } else {
            val t = ops.move(vfs(a), pairs, vfs(b), title)
            half = t.half
            // the folders the first try left half full are empty again
            if (undo) for (d in u.half.reversed()) runCatching { vfs(a).let { v -> if (v.list(d).isEmpty()) v.deleteOne(d, true) } }
            t.pairs
        }
        touch(a, done.map { it.first })
        touch(b, done.map { it.second })
        if (a == b) moved += done.map { a to it }
        if (done.isEmpty()) return null
        return u.copy(pairs = if (undo) done.map { it.second to it.first } else done, half = if (undo) emptyList() else half)
    }

    private suspend fun unmake(ops: FileOps, u: Undo.Made): Undo? {
        val v = vfs(u.vfs)
        val there = u.paths.mapNotNull { v.stat(it) }
        if (there.isEmpty()) throw IOException(tr("«%1» ya no está", Paths.name(u.paths.firstOrNull().orEmpty())))
        if (u.vfs == LocalVfs.id && useTrash() && there.all { rootOf(it.path) != null }) {
            val items = ops.trash(there, rootOf)
            touched += items.map { it.originalPath }
            return if (items.isEmpty()) null else u.copy(binned = items)
        }
        // for good, so only if nobody has put anything in it since
        if (u.again is Undo.Again.Empty) for (e in there) {
            if (e.isDir && v.list(e.path).isNotEmpty() || !e.isDir && e.size > 0) throw IOException(tr("«%1» ya tiene algo dentro: no se deshace", e.name))
        }
        val gone = ops.delete(v, there)
        touch(u.vfs, gone.map { it.path })
        return if (u.again == null || gone.isEmpty()) null else u.copy(binned = emptyList())
    }

    private suspend fun remake(ops: FileOps, u: Undo.Made): Undo? {
        if (u.binned.isNotEmpty()) {
            val back = ops.restore(u.binned, exact = true)
            touched += back.map { it.second }
            return if (back.isEmpty()) null else u.copy(paths = back.map { it.second }, binned = emptyList())
        }
        return when (val g = u.again) {
            is Undo.Again.Copy -> {
                val t = ops.transfer(vfs(g.from), g.entries, vfs(u.vfs), g.dir, move = false)
                val made = t.created - t.replaced
                touch(u.vfs, t.created)
                if (made.isEmpty()) null else u.copy(paths = made)
            }
            is Undo.Again.Empty -> {
                val v = vfs(u.vfs)
                val path = u.paths.single()
                if (v.exists(path)) throw IOException(tr("Ya existe «%1»", Paths.name(path)))
                if (g.folder) v.mkdir(path) else v.createFile(path)
                touch(u.vfs, listOf(path))
                u
            }
            null -> null
        }
    }
}
