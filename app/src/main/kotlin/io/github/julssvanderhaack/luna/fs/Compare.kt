package io.github.julssvanderhaack.luna.fs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import kotlin.math.abs

/**
 * Desktop Luna's «Comparar carpetas», between any two places: the phone and a pendrive, or a
 * server. Files are told apart by size and date; reading them is optional.
 */
object Compare {
    /** FAT and some copies round the dates off. */
    const val SLACK = 2_000L

    enum class State {
        ONLY_A, ONLY_B, NEWER_A, NEWER_B,
        /** Same date and another size, or other contents. */
        DIFFERS,
        /** A folder here and a file there. */
        KINDS,
        SAME;

        val copyable get() = this == ONLY_A || this == ONLY_B || this == NEWER_A || this == NEWER_B
        val toB get() = this == ONLY_A || this == NEWER_A
        val toA get() = this == ONLY_B || this == NEWER_B
    }

    /** [rel] is the path from either folder; a side without it is null. */
    data class Item(val rel: String, val a: FileEntry?, val b: FileEntry?, val state: State) {
        val isDir get() = (a ?: b)!!.isDir
        val name get() = Paths.name(rel)
    }

    fun classify(a: FileEntry?, b: FileEntry?): State = when {
        a == null && b == null -> State.SAME
        b == null -> State.ONLY_A
        a == null -> State.ONLY_B
        a.isDir != b.isDir -> State.KINDS
        a.isDir || a.size == b.size && abs(a.modified - b.modified) <= SLACK -> State.SAME
        a.modified > b.modified + SLACK -> State.NEWER_A
        b.modified > a.modified + SLACK -> State.NEWER_B
        else -> State.DIFFERS
    }

    private fun children(v: Vfs, dir: String, hidden: Boolean) =
        v.list(dir).filter { it.name != Trash.DIR && (hidden || !it.hidden) }

    /**
     * Everything in [rootA] on [va] against [rootB] on [vb]. A folder that's only on one side
     * is one item, whatever it holds. With [contents], files of the same size are read: equal
     * ones are equal whatever their dates.
     */
    suspend fun compare(va: Vfs, rootA: String, vb: Vfs, rootB: String, hidden: Boolean, contents: Boolean, step: (Int) -> Unit = {}): List<Item> {
        val out = ArrayList<Item>()
        val fold = va.ignoresCase || vb.ignoresCase
        fun key(e: FileEntry) = if (fold) e.name.lowercase() else e.name
        suspend fun walk(rel: String) {
            currentCoroutineContext().ensureActive()
            fun under(root: String) = if (rel.isEmpty()) root else Paths.join(root, rel)
            val la = children(va, under(rootA), hidden).associateBy(::key)
            val lb = children(vb, under(rootB), hidden).associateBy(::key)
            val names = (la.values + lb.filterKeys { it !in la }.values).sortedWith { x, y -> naturalCompare(x.name, y.name).takeIf { it != 0 } ?: x.name.compareTo(y.name) }
            for (e in names) {
                val a = la[key(e)]
                val b = lb[key(e)]
                val r = if (rel.isEmpty()) e.name else "$rel/${e.name}"
                // on both sides: what matters is what's inside
                if (a != null && b != null && a.isDir && b.isDir && !a.isLink && !b.isLink) walk(r)
                else {
                    out += Item(r, a, b, classify(a, b))
                    step(out.size)
                }
            }
        }
        walk("")
        if (!contents) return out
        return out.mapIndexed { i, it ->
            step(i)
            val a = it.a
            val b = it.b
            if (a == null || b == null || a.isDir || b.isDir || a.size != b.size) return@mapIndexed it
            when (sameContents(va, a, vb, b)) {
                true -> it.copy(state = State.SAME)
                false -> if (it.state == State.SAME) it.copy(state = State.DIFFERS) else it
                null -> it
            }
        }
    }

    /** Null if one of them can't be read. */
    private suspend fun sameContents(va: Vfs, a: FileEntry, vb: Vfs, b: FileEntry): Boolean? {
        val x = ByteArray(256 * 1024)
        val y = ByteArray(256 * 1024)
        try {
            va.openRead(a.path).use { fa ->
                vb.openRead(b.path).use { fb ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = fill(fa, x)
                        if (n != fill(fb, y) || !rangeEquals(x, y, n)) return false
                        if (n < x.size) return true
                    }
                }
            }
        } catch (_: java.io.IOException) {
            return null
        }
    }

    private fun rangeEquals(x: ByteArray, y: ByteArray, n: Int): Boolean {
        for (i in 0 until n) if (x[i] != y[i]) return false
        return true
    }

    private fun fill(s: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) {
            val k = s.read(buf, n, buf.size - n)
            if (k < 0) break
            n += k
        }
        return n
    }

    /** What copying does: full paths, from → to. Never deletes anything. */
    fun copies(items: List<Item>, rootA: String, rootB: String, toB: Boolean): List<Pair<String, String>> =
        items.filter { if (toB) it.state.toB else it.state.toA }.map {
            val a = Paths.join(rootA, it.rel)
            val b = Paths.join(rootB, it.rel)
            if (toB) a to b else b to a
        }
}
