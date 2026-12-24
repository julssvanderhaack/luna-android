package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.at
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.path

// The measures of the path bar, for the letter it comes with.
private const val EDGE = 4f
private const val ICON = 35f
private const val ARROW = 26f
private const val DOTS = 30f
private const val PAD = 8f

/** Always left at the end, to click on it and type. */
private const val FREE = 40f

/** What's seen of the path: the icon, «…» in the place of the first folders, and how wide the last name is. */
data class PathFit(val icon: Boolean, val dots: Boolean, val first: Int, val last: Float)

/**
 * Shares [room] out among the folders of the path, given how wide their [names] are; [tail]: an
 * arrow follows the last one. The first ones are put away, never the last; if that isn't enough,
 * off go the icon and the «…», and in the end the name is cut.
 */
fun fitPath(names: List<Float>, tail: Boolean, room: Float, k: Float = 1f): PathFit {
    val n = names.size
    fun width(icon: Boolean, dots: Boolean, first: Int): Float {
        val shown = n - first
        val fixed = (if (icon) ICON + ARROW else 0f) + (if (dots) DOTS else 0f) + shown * 2 * PAD + (shown - if (tail) 0 else 1) * ARROW
        return fixed * k + names.drop(first).sum()
    }
    val free = room - (2 * EDGE + FREE) * k
    var first = 0
    while (first + 1 < n && width(true, first > 0, first) > free) first++
    var dots = first > 0
    val icon = width(true, dots, first) <= free
    dots = dots && (icon || width(false, dots, first) <= free)
    val last = names[n - 1]
    return PathFit(icon, dots, first, (last - (width(icon, dots, first) - free).coerceAtLeast(0f)).coerceAtLeast(40 * k).coerceAtMost(last))
}

/** Somewhere to go: a name and where it takes you. */
class Stop(val name: String, val loc: Loc)

/** One per folder, from «Este equipo»; anywhere else, just its name. */
fun Desk.crumbs(l: Loc = pane.loc): List<Stop> {
    if (!l.isFolder) return listOf(Stop(title(l), l))
    val out = ArrayList<Stop>()
    var at: Loc? = l
    while (at != null && at != Loc.Computer) {
        out += Stop(title(at), at)
        at = parent(at)
    }
    // what's outside the phone's own drives hangs from the root of the system
    if (l is Loc.Remote && l.path.isNotEmpty() && out.last().loc.path != "/") out += Stop(title(l.copy(path = "/")), l.copy(path = "/"))
    out += Stop(tr("Este equipo"), Loc.Computer)
    return out.asReversed()
}

/** The list that's open: the one of «…», the one after the icon (0) or the one after a folder (i + 1). */
private const val HIDDEN = -1

/** Where you are, folder by folder; or, to type it, as text. */
@Composable
fun PathBar(desk: Desk, modifier: Modifier) {
    val l = look
    val p = desk.pane
    if (p.typing) return PathField(desk, p, modifier)
    val k = l.k.coerceIn(1f, 1.5f)
    val crumbs = desk.crumbs()
    val measurer = rememberTextMeasurer()
    val style = l.text()
    val density = LocalDensity.current
    val names = remember(crumbs.map { it.name }, l.s, density) { crumbs.map { with(density) { measurer.measure(it.name, style, maxLines = 1, softWrap = false).size.width.toDp().value } } }
    val tail = (p.loc.isFolder || p.loc == Loc.Computer) && p.entries.any { it.isDir }
    val taps = remember { MutableInteractionSource() }
    BoxWithConstraints(
        modifier.fillMaxHeight().clip(l.shape).background(l.surface).border(1.dp, l.border, l.shape)
            .onRightClick { desk.menus.at(it, build = desk.pathMenu()) }.clickable(taps, null) { desk.typePath() }.padding(horizontal = (EDGE * k).dp, vertical = 3.dp),
    ) {
        val fit = fitPath(names, tail, maxWidth.value + 2 * EDGE * k, k)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (fit.icon) {
                Box(Modifier.width((ICON * k).dp), contentAlignment = Alignment.Center) { LineIcon(desk.pathIcon(p.loc), l.em(1.2f), l.accent) }
                Arrow(desk, 0, (ARROW * k).dp, crumbs[0].loc) { desk.usualPlaces() + Stop(tr("Este equipo"), Loc.Computer) + Stop(tr("Papelera"), Loc.Bin) }
            }
            if (fit.dots) Opener(desk, HIDDEN, (DOTS * k).dp, null, { crumbs.take(fit.first) }) { lit ->
                Canvas(Modifier.size((l.s * 0.81f).dp, (l.s * 0.17f).dp)) { for (i in -1..1) drawCircle(if (lit) l.fg else l.muted, size.height / 2, Offset(center.x + i * l.s.dp.toPx() * 0.32f, center.y)) }
            }
            crumbs.forEachIndexed { i, c ->
                if (i < fit.first) return@forEachIndexed
                val last = i == crumbs.lastIndex
                Crumb(desk, c, last, ((if (last) fit.last else names[i]) + 0.5f + 2 * PAD * k).dp, (PAD * k).dp, cut = last && fit.last < names[i])
                if (!last || tail) Arrow(desk, i + 1, (ARROW * k).dp, crumbs.getOrNull(i + 1)?.loc) { desk.foldersIn(c.loc) }
            }
        }
    }
}

@Composable
private fun Crumb(desk: Desk, c: Stop, last: Boolean, w: Dp, pad: Dp, cut: Boolean) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Hint(if (cut) c.name else "") {
        Box(
            Modifier.width(w).fillMaxHeight().dropZone("miga:${c.loc.key}", c.loc.takeIf { it.isFolder }).clip(l.small)
                .background(if (hot || desk.drag.active && desk.drag.isOver(c.loc)) l.raised else Color.Transparent)
                .onRightClick { desk.menus.at(it, build = desk.pathMenu()) }.onMiddleClick { desk.goNewTab(c.loc) }
                // the one you're in is read again
                .clickable(taps, null) { if (last) desk.refresh() else desk.go(c.loc) }.padding(horizontal = pad),
            contentAlignment = Alignment.CenterStart,
        ) { Say(c.name, l.text(color = if (last || hot) l.fg else l.muted)) }
    }
}

/** The arrow after something, with the list of what's in it. */
@Composable
private fun Arrow(desk: Desk, i: Int, w: Dp, next: Loc?, stops: suspend () -> List<Stop>) = Opener(desk, i, w, next, stops) { lit ->
    val l = look
    LineIcon(if (desk.pathList == i) Line.CHEVRON_DOWN else Line.CHEVRON_RIGHT, l.em(0.6f), if (lit) l.fg else l.muted)
}

/** What opens a list; once one is open, passing over another opens that one. */
@Composable
private fun Opener(desk: Desk, i: Int, w: Dp, here: Loc?, stops: suspend () -> List<Stop>, content: @Composable (Boolean) -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    var at by remember { mutableStateOf(IntRect.Zero) }
    // the press that closes the list isn't one that opens it again
    val closed = remember { longArrayOf(0) }
    val open = desk.pathList == i
    LaunchedEffect(hot) { if (hot && desk.pathList != null) desk.pathList = i }
    DisposableEffect(Unit) { onDispose { if (desk.pathList == i) desk.pathList = null } }
    Box(
        Modifier.width(w).fillMaxHeight().onGloballyPositioned { at = it.boundsInWindow().roundToIntRect() }.clip(l.small).background(if (open || hot) l.raised else Color.Transparent)
            .clickable(taps, null) { desk.pathList = if (open || System.currentTimeMillis() - closed[0] < 250) null else i },
        contentAlignment = Alignment.Center,
    ) {
        content(open || hot)
        if (open) StopsList(desk, at, here, stops) {
            closed[0] = System.currentTimeMillis()
            if (desk.pathList == i) desk.pathList = null
        }
    }
}

private class Below(val at: IntRect) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        IntOffset(at.left.coerceIn(4, maxOf(4, windowSize.width - popupContentSize.width - 4)), at.bottom + 8)
}

/** Places to go to, under an arrow of the bar; the one that's already in the path, in bold. */
@Composable
private fun StopsList(desk: Desk, at: IntRect, here: Loc?, load: suspend () -> List<Stop>, onClose: () -> Unit) {
    val l = look
    // it doesn't take the keyboard nor the mouse from the window: that's how the other arrows work
    Popup(remember(at) { Below(at) }, onClose, PopupProperties(focusable = false)) {
        val stops by produceState<Result<List<Stop>>?>(null, load) { value = runCatching { load() } }
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val row = l.em(2.25f)
        val side = l.em(1.15f)
        Box(Modifier.shadow(6.dp, l.shape).clip(l.shape).background(l.surface).border(1.dp, l.border, l.shape).padding(6.dp)) {
            val list = stops?.getOrNull()
            if (list.isNullOrEmpty()) return@Box Say(
                stops?.exceptionOrNull()?.message ?: if (stops == null) tr("Leyendo…") else tr("No tiene carpetas"), l.text(color = if (stops?.isFailure == true) l.red else l.muted),
                Modifier.width(170.dp * l.k).padding(horizontal = 10.dp, vertical = 6.dp), lines = 4,
            )
            val wide = remember(list) { list.take(300).maxOf { with(density) { measurer.measure(it.name, l.text(bold = true), maxLines = 1, softWrap = false).size.width.toDp() } } }
            val state = rememberLazyListState((list.indexOfFirst { it.loc.key == here?.key } - 7).coerceAtLeast(0))
            Box(Modifier.width((wide + side + 44.dp).coerceIn(190.dp * l.k, 420.dp * l.k)).height(row * minOf(list.size, 16))) {
                LazyColumn(Modifier.fillMaxSize(), state) {
                    items(list) { s ->
                        val taps = remember { MutableInteractionSource() }
                        val hot by taps.collectIsHoveredAsState()
                        fun go(tab: Boolean) {
                            onClose()
                            if (tab) desk.goNewTab(s.loc) else desk.go(s.loc)
                        }
                        Row(
                            Modifier.fillMaxWidth().height(row).clip(l.shape).background(if (hot) l.raised else Color.Transparent).onMiddleClick { go(true) }.clickable(taps, null) { go(false) }
                                .padding(start = 10.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StopIcon(desk, s, side)
                            Say(s.name, l.text(bold = s.loc.key == here?.key), Modifier.padding(start = 10.dp))
                        }
                    }
                }
                ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

/** Its own icon in the accent or, for any other folder, the one folders have. */
@Composable
fun StopIcon(desk: Desk, s: Stop, side: Dp) {
    val icon = desk.placeIcon(s.loc)
    if (icon == Line.FOLDER || s.loc is Loc.Remote && s.loc.path.length > 1) GlyphIcon(FileEntry(s.name, s.loc.path, true, 0, 0), side) else LineIcon(icon, side, look.accent)
}

private fun Desk.pathIcon(l: Loc) = when (l) {
    is Loc.Local, Loc.Computer -> Line.COMPUTER
    else -> placeIcon(l)
}

/** The path as text: Intro goes there, and Esc or leaving the field leaves it as it was. */
@Composable
private fun PathField(desk: Desk, p: Pane, modifier: Modifier) {
    val l = look
    val focus = remember { FocusRequester() }
    var value by remember(p) { mutableStateOf(desk.address(p.loc).let { TextFieldValue(it, TextRange(0, it.length)) }) }
    var had by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun close() {
        p.typing = false
        desk.keyboardHome()
    }
    DeskField(
        value, { value = it },
        modifier.fillMaxHeight().focusRequester(focus).onFocusChanged { if (it.isFocused) had = true else if (had) p.typing = false }.onPreviewKeyEvent {
            when {
                it.type != KeyEventType.KeyDown -> false
                it.key == Key.Escape -> true.also { close() }
                it.key == Key.Enter || it.key == Key.NumPadEnter -> true.also { close(); desk.goAddress(value.text) }
                else -> false
            }
        },
        tall = l.bar - 10.dp,
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), actions = KeyboardActions(onGo = { close(); desk.goAddress(value.text) }),
    )
}

/** Folders of [l], as the list shows them. */
suspend fun Desk.foldersIn(l: Loc): List<Stop> = when (l) {
    Loc.Computer -> vm.volumes.value.map { Stop(it.label, Loc.Local(it.path)) }
    else -> vm.list(l, settings).filter { it.isDir && it.kind == Kind.FOLDER }.map { Stop(it.name, l.at(it.path)) }
}
