package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.what
import io.github.julssvanderhaack.luna.ui.Loc
import kotlin.math.roundToInt

/** Files being carried with the mouse, and the pieces of the window where they can be left. */
@Stable
class Drag(private val desk: Desk) {
    var files by mutableStateOf(emptyList<FileEntry>())
        private set
    var from: Loc = Loc.Computer
        private set
    var at by mutableStateOf(Offset.Zero)
        private set

    /** Where they'd fall, and what that would do. */
    var over by mutableStateOf<DropZone?>(null)
        private set
    var doing by mutableStateOf<Dropping?>(null)
        private set

    val zones = HashMap<Any, DropZone>()
    val active get() = files.isNotEmpty()

    /** When the pointer leaves the window: Android takes them on to the others. True if it does. */
    var leave: ((List<FileEntry>, Loc) -> Boolean)? = null

    fun start(list: List<FileEntry>, from: Loc, at: Offset) {
        this.from = from
        this.at = at
        files = list
    }

    fun move(to: Offset, copy: Boolean, move: Boolean, window: Rect? = null) {
        if (!active) return
        at = to
        if (window != null && !window.contains(to) && leave?.invoke(files, from) == true) return cancel()
        // the smallest one: a folder wins over the list it's in
        val zone = zones.values.filter { it.at.contains(to) }.minByOrNull { it.at.width * it.at.height }
        if (zone?.key != over?.key) over = zone
        doing = zone?.let { z ->
            if (z.bookmarks) desk.dropOnBookmarks(files, from) else z.to?.let { desk.dropAction(files, from, it, copy, move) }
        }
    }

    /** Files of another app are over the window: their names aren't known until they're let go. */
    var guest by mutableStateOf(false)
        private set

    fun guest(to: Offset) {
        at = to
        guest = true
        val zone = zones.values.filter { it.at.contains(to) && it.to?.takesGuests == true && !it.bookmarks }.minByOrNull { it.at.width * it.at.height }
        if (zone?.key != over?.key) over = zone
    }

    fun guestOver(): Loc? = over?.to?.takeIf { guest && it.takesGuests }

    fun drop() {
        val d = doing
        cancel()
        d?.run?.invoke()
    }

    fun cancel() {
        files = emptyList()
        guest = false
        over = null
        doing = null
    }

    /** Whether letting go now would leave them in [l]. */
    fun isOver(l: Loc) = (guest || active && doing != null) && over?.let { it.to == l && !it.bookmarks } == true
}

/** This piece takes files: into [to] or, in the bookmarks section, as bookmarks. */
@Composable
fun Modifier.dropZone(key: Any, to: Loc?, bookmarks: Boolean = false): Modifier {
    val zones = LocalDesk.current.drag.zones
    DisposableEffect(key) { onDispose { zones.remove(key) } }
    SideEffect { zones[key]?.let { zones[key] = DropZone(key, it.at, to, bookmarks) } }
    return onGloballyPositioned { zones[key] = DropZone(key, it.boundsInWindow(), to, bookmarks) }
}

/** Says where [key] is in the window, for clicks, rubber bands and menus. */
@Composable
fun Modifier.spot(spots: MutableMap<String, LayoutCoordinates>, key: String): Modifier {
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(spots, key) {
        here[0]?.let { spots[key] = it }
        onDispose { spots.remove(key) }
    }
    return onGloballyPositioned {
        here[0] = it
        spots[key] = it
    }
}

/** What's being carried, by the pointer, and what letting go would do. */
@Composable
fun DragGhost(desk: Desk) {
    val drag = desk.drag
    if (!drag.active && drag.guestOver() == null) return
    val l = look
    val origin = desk.window.topLeft
    // Android draws its own beside the pointer: this one only has to say what would happen
    val says = if (drag.guest) desk.guestSays(drag.guestOver()) else drag.doing?.says ?: what(drag.files.map { it.name })
    val will = drag.guest || drag.doing != null
    Row(
        Modifier.offset { IntOffset((drag.at.x - origin.x).roundToInt() + 14, (drag.at.y - origin.y).roundToInt() + 10) }
            .shadow(6.dp, l.shape).clip(l.shape).background(l.surface).border(1.dp, if (will) l.accent else l.border, l.shape).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        drag.files.firstOrNull()?.let { GlyphIcon(it, 18.dp, Modifier.padding(end = 8.dp)) }
        Say(says, l.text(color = if (will) l.fg else l.muted))
    }
}

/**
 * The rubber band: what it touches is picked while it grows. It remembers where everything it
 * has seen is, so what scrolls out of sight stays picked.
 */
@Stable
class Band(private val p: Pane) {
    /** In the window, to be drawn. */
    var rect by mutableStateOf<Rect?>(null)
        private set
    private var from = Offset.Zero
    private var now = Offset.Zero
    val at get() = now

    /** Esc was pressed: it doesn't start again until the button is let go. */
    var spent = false
    private var shift = Offset.Zero
    private val known = HashMap<String, Rect>()
    private var keep = emptySet<String>()
    private var before = emptySet<String>()

    val active get() = rect != null

    fun start(at: Offset, keep: Set<String>) {
        this.keep = keep
        before = p.selected
        from = at
        now = at
        shift = Offset.Zero
        known.clear()
        rect = Rect(at, at)
    }

    fun move(to: Offset) {
        now = to
        update()
    }

    /** Again, with the list where it is now. */
    fun update() {
        if (!active) return
        val seen = p.spots.filterValues { it.isAttached }.mapValues { it.value.boundsInWindow() }.filterValues { !it.isEmpty }
        // something it had seen says how far the list has moved
        seen.entries.firstNotNullOfOrNull { (k, r) -> known[k]?.let { it.topLeft - r.topLeft } }?.let { shift = it }
        for ((k, r) in seen) known.getOrPut(k) { r.translate(shift) }
        val a = from - shift
        val drawn = Rect(minOf(a.x, now.x), minOf(a.y, now.y), maxOf(a.x, now.x), maxOf(a.y, now.y))
        rect = drawn
        val whole = drawn.translate(shift)
        p.pick(keep + known.filterValues { it.overlaps(whole) }.keys, p.current)
    }

    fun end() {
        rect = null
        known.clear()
    }

    /** Esc: as if it hadn't been. */
    fun undo() {
        if (!active) return
        p.pick(before, p.current)
        end()
        spent = true
    }
}
