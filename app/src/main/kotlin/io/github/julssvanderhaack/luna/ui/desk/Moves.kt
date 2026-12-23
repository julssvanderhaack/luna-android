package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState

/** Where the arrows and the rest go. */
enum class Step { UP, DOWN, LEFT, RIGHT, HOME, END, PAGE_UP, PAGE_DOWN }

/** Where each group starts, given which cells are headings. */
fun groupStarts(heads: List<Boolean>): List<Int> {
    val out = ArrayList<Int>()
    var items = 0
    heads.forEach { if (it) out += items else items++ }
    return out
}

/** From the one in the place [at], where [step] leads; [at] itself if there's nowhere to go. */
fun Desk.Sight.step(at: Int, step: Step): Int {
    val last = rows.lastIndex
    if (last < 0) return at
    val line = if (sideways || across > 1) across else 1
    return when (step) {
        Step.HOME -> 0
        Step.END -> last
        Step.PAGE_UP -> if (breaks != null) times(page, at, Step.UP) else (at - page * line).coerceAtLeast(if (line > 1) at % line else 0)
        Step.PAGE_DOWN -> if (breaks != null) times(page, at, Step.DOWN) else (at + page * line).coerceAtMost(last)
        Step.LEFT -> if (sideways) at.minus(across).takeIf { it >= 0 } ?: at else if (across > 1) maxOf(0, at - 1) else at
        Step.RIGHT -> if (sideways) nextLine(at, last) else if (across > 1) minOf(last, at + 1) else at
        Step.UP -> if (sideways) maxOf(0, at - 1) else if (breaks != null) groupUp(at) else if (at - line >= 0) at - line else at
        Step.DOWN -> if (sideways) minOf(last, at + 1) else if (breaks != null) groupDown(at) else nextLine(at, last)
    }
}

/** The one below; if the last line doesn't reach that far, its last one. */
private fun Desk.Sight.nextLine(at: Int, last: Int) = if (at + across <= last) at + across else if (at / across < last / across) last else at

private fun Desk.Sight.times(n: Int, at: Int, step: Step): Int {
    var i = at
    repeat(n) { i = step(i, step) }
    return i
}

private fun Desk.Sight.groupDown(at: Int): Int {
    val g = breaks!!.indexOfLast { it <= at }
    val start = breaks[g]
    val end = breaks.getOrElse(g + 1) { rows.size }
    if (at + across < end) return at + across
    if ((at - start) / across < (end - 1 - start) / across) return end - 1
    if (end >= rows.size) return at
    val next = breaks.getOrElse(g + 2) { rows.size }
    return minOf(end + (at - start) % across, next - 1)
}

private fun Desk.Sight.groupUp(at: Int): Int {
    val g = breaks!!.indexOfLast { it <= at }
    val start = breaks[g]
    if (at - across >= start) return at - across
    if (g == 0) return at
    val before = breaks[g - 1]
    // the last line of the group above
    val line = before + (start - 1 - before) / across * across
    return minOf(line + (at - start) % across, start - 1)
}

/** Just enough to see it whole; does nothing if it is already. */
suspend fun LazyListState.show(i: Int) {
    val info = layoutInfo
    val seen = info.visibleItemsInfo.firstOrNull { it.index == i }
    val bottom = info.viewportEndOffset - info.afterContentPadding
    when {
        seen == null -> {
            // coming from above it's left at the foot, and coming from below at the top
            val below = i > (info.visibleItemsInfo.lastOrNull()?.index ?: -1)
            val size = info.visibleItemsInfo.firstOrNull()?.size ?: 0
            if (below && size > 0) scrollToItem(i, -(bottom - size).coerceAtLeast(0)) else scrollToItem(i)
        }
        seen.offset < 0 -> scrollByNow(seen.offset.toFloat())
        seen.offset + seen.size > bottom -> scrollByNow((seen.offset + seen.size - bottom).toFloat())
    }
}

/** The same with a grid; [from] is what has to be seen above it: its heading. */
suspend fun LazyGridState.show(from: Int, i: Int = from) {
    val info = layoutInfo
    val seen = info.visibleItemsInfo.firstOrNull { it.index == i }
    val vertical = info.orientation == androidx.compose.foundation.gestures.Orientation.Vertical
    val end = info.viewportEndOffset - info.afterContentPadding
    if (seen == null) {
        val below = i > (info.visibleItemsInfo.lastOrNull()?.index ?: -1)
        val size = info.visibleItemsInfo.firstOrNull { it.index != from || it.index == i }?.let { if (vertical) it.size.height else it.size.width } ?: 0
        if (below && size > 0) scrollToItem(i, -(end - size).coerceAtLeast(0)) else scrollToItem(from)
        return
    }
    val a = if (vertical) seen.offset.y else seen.offset.x
    val b = a + if (vertical) seen.size.height else seen.size.width
    if (a < 0) scrollToItem(from) else if (b > end) scrollByNow((b - end).toFloat())
}

/** Without animating, and saying how much it has really moved. */
suspend fun ScrollableState.scrollByNow(by: Float): Float {
    var moved = 0f
    scroll(MutatePriority.PreventUserInput) { moved = scrollBy(by) }
    return moved
}
