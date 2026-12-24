package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.LayoutCoordinates
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.remote.HostKeyException
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.key

/** Why a pane can't show its folder. */
sealed interface Trouble {
    data class Failed(val message: String) : Trouble
    data class HostKey(val e: HostKeyException) : Trouble
    data class NoNetwork(val message: String) : Trouble
    data class Password(val wrong: Boolean) : Trouble
}

/**
 * A folder on screen in desktop mode: where it is and has been, how it's shown and what's
 * picked in it. A tab has one, or two side by side.
 */
@Stable
class Pane(start: Loc, view: DeskView) {
    val id = next++

    /** Scrolls its list, for whoever is dragging something near the edge; says how much it has moved. */
    var scroll: suspend (Float) -> Float = { 0f }

    /** How far each folder was scrolled, to find it like that on coming back to it or to its tab. */
    private val kept = LinkedHashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> keep(what: String, make: () -> T): T {
        val key = "$what ${loc.key}"
        val v = kept.remove(key) ?: make()
        kept[key] = v
        if (kept.size > 60) kept.remove(kept.keys.first())
        return v as T
    }

    /** The [reveal] that has already been answered. */
    var revealed = 0

    /** Where each thing in sight is, by path. */
    val spots = HashMap<String, LayoutCoordinates>()

    var loc by mutableStateOf(start)
        private set
    val back = mutableStateListOf<Loc>()
    val forward = mutableStateListOf<Loc>()
    var view by mutableStateOf(view)

    /** What's in it, sorted; and what's in the folders opened in the tree and in the columns, by path. */
    var entries by mutableStateOf(emptyList<FileEntry>())
    var loading by mutableStateOf(true)
    var trouble by mutableStateOf<Trouble?>(null)
    val kids = mutableStateMapOf<String, List<FileEntry>>()

    /** Folders opened in the tree view. */
    var expanded by mutableStateOf(emptySet<String>())

    /** Folders opened one after another in the columns view. */
    var columns by mutableStateOf(emptyList<String>())

    var selected by mutableStateOf(emptySet<String>())
        private set

    /** Where the arrows go from; Shift picks from [anchor] to it. */
    var current by mutableStateOf<String?>(null)
    var anchor: String? = null

    /** To be picked, and brought into view, when they turn up in the listing: what has just been made or pasted. */
    var expected by mutableStateOf(emptySet<String>())

    /** Bumped to bring [current] into view. */
    var reveal by mutableStateOf(0)

    /** Path whose name is being typed in place, and the path bar as text. */
    var renaming by mutableStateOf<String?>(null)
    var typing by mutableStateOf(false)

    /** Its name is to be typed as soon as it turns up: it has just been made. */
    var naming: String? = null

    /** Going round with Ctrl and the arrows, without picking. */
    var walking by mutableStateOf(false)

    /** The password has been typed at least once: if the server still says no, it's wrong. */
    var asked = false

    /** Bumped to read the folder again. */
    var attempt by mutableStateOf(0)

    private fun set(to: Loc) {
        loc = to
        entries = emptyList()
        kids.clear()
        expanded = emptySet()
        columns = emptyList()
        loading = true
        trouble = null
        asked = false
        clear()
        renaming = null
        typing = false
    }

    fun go(to: Loc) {
        if (to == loc) return
        back.add(loc)
        if (back.size > 100) back.removeAt(0)
        forward.clear()
        // coming up from a folder leaves it picked, to see where you were
        val from = loc
        set(to)
        if (from is Loc.Local && to is Loc.Local || from is Loc.Remote && to is Loc.Remote) expected = setOf(from.pathOf())
    }

    /** Tries again, with something new to try with. */
    fun again() {
        trouble = null
        loading = true
        attempt++
    }

    /** Out of a place that can't be entered: back where it was, or to «Este equipo». */
    fun leave() = if (back.isEmpty()) go(Loc.Computer) else {
        goBack()
        forward.clear()
    }

    fun goBack() {
        val to = back.removeLastOrNull() ?: return
        val from = loc
        forward.add(from)
        set(to)
        expected = setOf(from.pathOf())
    }

    fun goForward() {
        val to = forward.removeLastOrNull() ?: return
        back.add(loc)
        set(to)
    }

    /** The same folder, somewhere else now: it was renamed, or the server's start folder is known at last. */
    fun relocate(to: Loc) {
        loc = to
        attempt++
    }

    /** The first listing, or a fresh one: what's gone isn't picked any more, and what was expected is. */
    fun show(list: List<FileEntry>) {
        entries = list
        loading = false
        trouble = null
        val there = list.mapTo(HashSet()) { it.path }
        kids.values.forEach { k -> k.forEach { there += it.path } }
        val came = expected.filter { it in there }
        if (came.isNotEmpty()) {
            selected = came.toSet()
            // the first one in the order of the list, not in the order it was made in
            current = list.firstOrNull { it.path in selected }?.path ?: came[0]
            anchor = current
            expected = emptySet()
            reveal++
            if (naming in selected) renaming = naming
            naming = null
        } else {
            selected = selected.filterTo(HashSet()) { it in there }
            if (current !in there) current = null
            if (anchor !in there) anchor = null
        }
        if (renaming != null && renaming !in there) renaming = null
    }

    fun toggleOpen(path: String, on: Boolean = path !in expanded) {
        expanded = if (on) expanded + path else expanded.filterTo(HashSet()) { it != path }
        if (on && kids[path] == null) attempt++
    }

    /** In the columns view: the folder [path] in the next column, or none if null, after the one [from] is in. */
    fun openColumn(from: String, path: String?) {
        val level = columns.indexOfLast { d -> kids[d]?.any { it.path == from } == true } + 1
        val now = columns.take(level) + listOfNotNull(path)
        if (now == columns) return
        columns = now
        if (path != null && kids[path] == null) attempt++
    }

    fun clear() {
        walking = false
        selected = emptySet()
        current = null
        anchor = null
    }

    fun pick(path: String) {
        walking = false
        selected = setOf(path)
        current = path
        anchor = path
    }

    fun pick(paths: Set<String>, now: String? = current) {
        selected = paths
        current = now
    }

    fun toggle(path: String) {
        selected = if (path in selected) selected - path else selected + path
        current = path
        anchor = path
    }

    /** From the anchor to [path], in the order of [rows]; [adding] to what was picked. */
    fun pickTo(path: String, rows: List<String>, adding: Boolean) {
        val a = rows.indexOf(anchor ?: current ?: path).coerceAtLeast(0)
        val b = rows.indexOf(path)
        if (b < 0) return
        val range = rows.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
        selected = if (adding) selected + range else range
        if (anchor == null) anchor = rows[a]
        current = path
    }

    private companion object {
        var next = 1

        fun Loc.pathOf() = when (this) {
            is Loc.Local -> path
            is Loc.Remote -> path
            else -> ""
        }
    }
}
