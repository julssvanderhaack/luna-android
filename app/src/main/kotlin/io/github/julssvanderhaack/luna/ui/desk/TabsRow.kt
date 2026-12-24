package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.julssvanderhaack.luna.theme.Rgb
import io.github.julssvanderhaack.luna.theme.compose
import io.github.julssvanderhaack.luna.theme.contrast
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Tab
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.path
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val GAP = 5f

/** The tab that's being taken along the row: which, by where, and where it is now. */
private class Held(val tab: Int, val grab: Float, val x: Float)

/**
 * Where a tab taken to [x] goes, in the place of number [from]: the gap between the others that's
 * nearest, which doesn't depend on where it is now, so it doesn't come and go.
 */
fun slotFor(widths: List<Float>, from: Int, x: Float): Int {
    var at = 0f
    var best = 0
    var least = abs(x)
    widths.filterIndexed { i, _ -> i != from }.forEachIndexed { i, w ->
        at += w + GAP
        if (abs(at - x) < least) {
            least = abs(at - x)
            best = i + 1
        }
    }
    return best
}

/** The tabs, each in the colour of what it is. If they don't fit they don't shrink: the row moves. */
@Composable
fun TabsRow(desk: Desk) {
    val l = look
    val vm = desk.vm
    val row = l.em(2.7f)
    val h = row - 8.dp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val names = vm.tabs.map { desk.title(it.pane.loc) }
    val widths = remember(names, l.s, density) {
        names.map { n -> with(density) { (measurer.measure(n, l.text(bold = true), maxLines = 1, softWrap = false).size.width.toDp().value + 58f).coerceIn(96f, 260f) } }
    }
    val starts = widths.runningFold(0f) { at, w -> at + w + GAP }
    val total = starts.last()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxWidth().height(row).background(l.window)) {
        val overflow = total > (maxWidth.value - 16 - h.value - 6).coerceAtLeast(60f)
        val room = if (overflow) maxWidth.value - 2 * (h.value * 0.85f + 4) - 14 else total
        // the one just chosen or opened, in sight
        LaunchedEffect(vm.tab.id, overflow, room, widths.size) {
            val a = with(density) { starts[vm.tabIndex].dp.toPx() }
            val b = with(density) { (starts[vm.tabIndex] + widths[vm.tabIndex] - room).dp.toPx() }
            if (overflow && (scroll.value > a || scroll.value < b)) scroll.animateScrollTo(scroll.value.coerceAtMost(a.toInt()).coerceAtLeast(b.toInt()))
        }
        Row(Modifier.padding(start = if (overflow) 6.dp else 8.dp, end = 8.dp, top = 4.dp).height(h), verticalAlignment = Alignment.CenterVertically) {
            if (overflow) RowArrow(Line.CHEVRON_LEFT, h, scroll.value > 0) {
                val now = with(density) { scroll.value.toDp().value }
                scope.launch { scroll.animateScrollTo(with(density) { (starts.dropLast(1).lastOrNull { it < now - 1 } ?: 0f).dp.roundToPx() }) }
            }
            Tabs(desk, names, widths, starts, h, scroll, Modifier.width(room.dp))
            if (overflow) RowArrow(Line.CHEVRON_RIGHT, h, scroll.value < scroll.maxValue) {
                val now = with(density) { scroll.value.toDp().value }
                scope.launch { scroll.animateScrollTo(with(density) { (starts.zip(widths) { a, w -> a + w - room }.firstOrNull { it > now + 1 } ?: total).dp.roundToPx() }) }
            } else FlatButton(Line.PLUS, tr("Pestaña nueva (Ctrl+T)"), { vm.newTab() }, Modifier.padding(start = 2.dp), size = h, side = h * 0.42f)
        }
    }
}

@Composable
private fun RowArrow(icon: Line, h: Dp, can: Boolean, onClick: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Box(
        Modifier.padding(horizontal = 2.dp).size(h * 0.85f, h).clip(l.shape).background(if (can && hot) l.raised else Color.Transparent).clickable(taps, null, can, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, 12.dp, if (can) l.fg else l.mix(l.p.foreground, l.p.backgroundDark, 0.65)) }
}

@Composable
private fun Tabs(desk: Desk, names: List<String>, widths: List<Float>, starts: List<Float>, h: Dp, scroll: ScrollState, modifier: Modifier) {
    val vm = desk.vm
    val density = LocalDensity.current
    var held by remember { mutableStateOf<Held?>(null) }
    val where by rememberUpdatedState(widths to starts)
    // taken to a side, the row runs
    LaunchedEffect(held != null) {
        while (held != null) {
            withFrameNanos { }
            val x = with(density) { ((held ?: break).x + held!!.grab).dp.toPx() } - scroll.value
            if (x < 24 * density.density) scroll.dispatchRawDelta(-8f) else if (x > scroll.viewportSize - 24 * density.density) scroll.dispatchRawDelta(8f)
        }
    }
    // files held over a tab for a moment bring it to the front
    val over = vm.tabs.indexOfFirst { desk.drag.over?.key == "pestaña:${it.id}" }
    LaunchedEffect(over) {
        if (over >= 0 && over != vm.tabIndex) {
            delay(600)
            vm.switchTab(over)
        }
    }
    Box(modifier.height(h).wheelSideways { scroll.dispatchRawDelta(it) }.horizontalScroll(scroll)) {
        Box(
            Modifier.width(starts.last().dp).height(h).pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    val from = down.position.x / density.density
                    val i = where.second.dropLast(1).indices.firstOrNull { from >= where.second[it] && from <= where.second[it] + where.first[it] } ?: return@awaitEachGesture
                    val tab = vm.tabs[i]
                    val grab = from - where.second[i]
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (held != null) c.consume()
                        if (!c.pressed) break
                        val x = c.position.x / density.density
                        if (held == null && abs(x - from) > 6) {
                            vm.switchTab(vm.tabs.indexOf(tab))
                            c.consume()
                        } else if (held == null) continue
                        held = Held(tab.id, grab, (x - grab).coerceIn(0f, (where.second.last() - GAP - where.first[vm.tabs.indexOf(tab).coerceAtLeast(0)]).coerceAtLeast(0f)))
                        val now = vm.tabs.indexOf(tab)
                        if (now < 0) break
                        vm.moveTab(now, slotFor(where.first, now, held!!.x))
                    }
                    held = null
                }
            },
        ) {
            vm.tabs.forEachIndexed { i, t ->
                val mine = held?.takeIf { it.tab == t.id }
                key(t.id) { TabButton(desk, i, t, names.getOrElse(i) { "" }, Modifier.offset(x = (mine?.x ?: starts.getOrElse(i) { 0f }).dp).zIndex(if (mine != null) 1f else 0f).size(widths.getOrElse(i) { 96f }.dp, h)) }
            }
        }
    }
}

/** What's written on [bg]: the ink of the theme's kind, or whichever is easier to read. */
fun inkOn(bg: Rgb, dark: Boolean): Rgb {
    val ink = if (dark) Rgb(0x14181a) else Rgb.WHITE
    return if (contrast(ink, bg) >= 3) ink else if (contrast(Rgb.BLACK, bg) >= contrast(Rgb.WHITE, bg)) Rgb.BLACK else Rgb.WHITE
}

@Composable
private fun TabButton(desk: Desk, i: Int, t: Tab, name: String, modifier: Modifier) {
    val l = look
    val vm = desk.vm
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    val color = desk.tabColor(t.pane.loc, l.p)
    val active = i == vm.tabIndex
    val bg = if (active) color.compose() else l.mix(l.p.backgroundDark, color, if (hot) 0.45 else 0.24)
    val fg = if (active) inkOn(color, l.p.dark).compose() else if (hot) l.fg else l.mix(l.p.foreground, l.p.backgroundDark, 0.15)
    Row(
        modifier.dropZone("pestaña:${t.id}", t.pane.loc.takeIf { it.isFolder && it.path.isNotEmpty() }).clip(l.shape).background(bg)
            .onRightClick { desk.menus.at(it, build = desk.tabMenu(vm.tabs.indexOf(t).coerceAtLeast(0))) }.onMiddleClick { vm.closeTab(vm.tabs.indexOf(t)) }
            .clickable(taps, null, role = Role.Tab) { vm.switchTab(vm.tabs.indexOf(t)) }.padding(start = 12.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Say(name, l.text(color = fg, bold = active), Modifier.weight(1f))
        if (t.pinned) TabCorner(Line.PIN, 11.dp, fg, tr("Desfijar la pestaña")) { vm.pinTab(vm.tabs.indexOf(t)) }
        else if (active || hot) TabCorner(Line.CLOSE, 9.dp, fg, tr("Cerrar la pestaña")) { vm.closeTab(vm.tabs.indexOf(t)) }
    }
}

@Composable
private fun TabCorner(icon: Line, side: Dp, color: Color, says: String, onClick: () -> Unit) {
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Box(
        Modifier.padding(start = 6.dp).size(20.dp).clip(RoundedCornerShape(4.dp)).background(if (hot) color.copy(alpha = 0.22f) else Color.Transparent).clickable(taps, null, onClick = onClick)
            .semantics { contentDescription = says },
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, side, color) }
}
