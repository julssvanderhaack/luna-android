package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import io.github.julssvanderhaack.luna.keys
import kotlinx.coroutines.delay

/** What a menu's row has before its text. */
sealed interface Mark {
    /** On or off: a box. */
    data class Check(val on: Boolean) : Mark

    /** One among several: the chosen one has a tick. */
    data class Pick(val on: Boolean) : Mark

    /** A spot of colour, with a ring if it's the chosen one. */
    data class Dot(val color: Color, val on: Boolean) : Mark

    data class Draw(val icon: Line) : Mark
}

sealed interface MenuRow {
    class Item(val text: String, val hint: String, val mark: Mark?, val on: Boolean, val run: () -> Unit) : MenuRow
    class Sub(val text: String, val rows: List<MenuRow>) : MenuRow
    class Title(val text: String) : MenuRow
    data object Rule : MenuRow
}

/** Builds the rows of a menu one after another. */
class MenuBuilder {
    val rows = ArrayList<MenuRow>()

    fun item(text: String, hint: String = "", on: Boolean = true, icon: Line? = null, run: () -> Unit) {
        rows += MenuRow.Item(text, keys(hint), icon?.let { Mark.Draw(it) }, on, run)
    }

    fun check(text: String, on: Boolean, hint: String = "", run: () -> Unit) {
        rows += MenuRow.Item(text, keys(hint), Mark.Check(on), true, run)
    }

    fun pick(text: String, on: Boolean, hint: String = "", run: () -> Unit) {
        rows += MenuRow.Item(text, keys(hint), Mark.Pick(on), true, run)
    }

    fun dot(text: String, color: Color, on: Boolean, run: () -> Unit) {
        rows += MenuRow.Item(text, "", Mark.Dot(color, on), true, run)
    }

    /** A line before the next row, if there is one and it isn't the first. */
    fun sep() {
        if (rows.isNotEmpty() && rows.last() != MenuRow.Rule) rows += MenuRow.Rule
    }

    fun title(text: String) {
        sep()
        rows += MenuRow.Title(text)
    }

    fun sub(text: String, build: MenuBuilder.() -> Unit) {
        menu(build).takeIf { it.isNotEmpty() }?.let { rows += MenuRow.Sub(text, it) }
    }
}

fun menu(build: MenuBuilder.() -> Unit): List<MenuRow> = MenuBuilder().apply(build).rows.let { if (it.lastOrNull() == MenuRow.Rule) it.dropLast(1) else it }

/** The menu that's open over the window, if any: there's never more than one. */
@Stable
class Menus {
    class Open(val at: IntRect, val rows: List<MenuRow>, val beside: Boolean, val keyboard: Boolean)

    var open by mutableStateOf<Open?>(null)
        private set

    /** At the pointer. */
    fun at(p: Offset, keyboard: Boolean = false, build: MenuBuilder.() -> Unit) = show(IntRect(IntOffset(p.x.toInt(), p.y.toInt()), IntSize.Zero), keyboard, build)

    /** Hanging from a button. */
    fun under(button: androidx.compose.ui.geometry.Rect, build: MenuBuilder.() -> Unit) = show(button.roundToIntRect(), false, build)

    private fun show(at: IntRect, keyboard: Boolean, build: MenuBuilder.() -> Unit) {
        open = menu(build).takeIf { it.isNotEmpty() }?.let { Open(at, it, false, keyboard) }
    }

    fun close() {
        open = null
    }
}

val LocalMenus = staticCompositionLocalOf { Menus() }

/** Under the button or at the point, and to the other side if it doesn't fit there. */
private class Hanging(val at: IntRect, val beside: Boolean = false) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val w = popupContentSize.width
        val h = popupContentSize.height
        val x = if (beside) {
            if (at.right - 3 + w <= windowSize.width) at.right - 3 else at.left - w + 3
        } else if (at.left + w <= windowSize.width) at.left else maxOf(at.right - w, windowSize.width - w)
        val y = if (beside) at.top - 6 else if (at.bottom + h <= windowSize.height) at.bottom else if (at.top - h >= 0) at.top - h else windowSize.height - h
        return IntOffset(x.coerceIn(0, maxOf(0, windowSize.width - w)), y.coerceIn(0, maxOf(0, windowSize.height - h)))
    }
}

/** Draws whatever [menus] has open. Goes once, at the root of the window. */
@Composable
fun MenuHost(menus: Menus) {
    val o = menus.open ?: return
    MenuPopup(o.rows, o.at, menus::close, keyboard = o.keyboard)
}

/** A menu hanging from [at], in the coordinates of the window. */
@Composable
fun MenuPopup(rows: List<MenuRow>, at: IntRect, onClose: () -> Unit, width: Dp? = null, keyboard: Boolean = false) {
    Popup(remember(at) { Hanging(at) }, onClose, PopupProperties(focusable = true)) {
        MenuPanel(rows, onClose, width, keyboard, first = true) {}
    }
}

@Composable
private fun MenuPanel(rows: List<MenuRow>, close: () -> Unit, width: Dp?, keyboard: Boolean, first: Boolean, back: () -> Unit) {
    val l = look
    val focus = remember { FocusRequester() }
    // the row the arrows are on, and the one whose submenu is open
    var on by remember(rows) { mutableIntStateOf(if (keyboard) rows.indexOfFirst { it.choosable } else -1) }
    var open by remember(rows) { mutableIntStateOf(-1) }
    var byKeys by remember(rows) { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun step(d: Int) {
        var i = on
        repeat(rows.size) {
            i = (i + d).mod(rows.size)
            if (rows[i].choosable) {
                on = i
                return
            }
        }
    }
    fun choose(r: MenuRow) {
        if (r is MenuRow.Item && r.on) {
            close()
            r.run()
        }
    }
    val marks = rows.any { it is MenuRow.Item && it.mark != null }
    Box(Modifier.padding(4.dp)) {
        Column(
            Modifier.shadow(6.dp, l.shape).clip(l.shape).background(l.surface).border(1.dp, l.border, l.shape).padding(6.dp)
                .then(if (width != null) Modifier.width(width) else Modifier.width(IntrinsicSize.Max).widthIn(min = 190.dp, max = 560.dp))
                .focusRequester(focus).focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> step(1)
                        Key.DirectionUp -> step(-1)
                        Key.DirectionRight -> if (rows.getOrNull(on) is MenuRow.Sub) {
                            open = on
                            byKeys = true
                        }
                        Key.DirectionLeft -> if (!first) back()
                        Key.Enter, Key.NumPadEnter, Key.Spacebar -> rows.getOrNull(on)?.let {
                            if (it is MenuRow.Sub) {
                                open = on
                                byKeys = true
                            } else choose(it)
                        }
                        Key.Escape -> if (first) close() else back()
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }
                .heightIn(max = 900.dp).verticalScroll(rememberScrollState()),
        ) {
            rows.forEachIndexed { i, r ->
                when (r) {
                    MenuRow.Rule -> Box(Modifier.fillMaxWidth().height(9.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { Rule() }
                    is MenuRow.Title -> Box(Modifier.height(l.em(1.75f)).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) { Say(r.text, l.text(0.85f, l.muted, bold = true)) }
                    is MenuRow.Item -> RowView(r.text, r.hint, r.mark, marks, r.on, i == on, { on = i; open = -1 }) { choose(r) }
                    is MenuRow.Sub -> {
                        var bounds by remember { mutableStateOf(IntRect.Zero) }
                        Box(Modifier.onGloballyPositioned { bounds = it.boundsInWindow().roundToIntRect() }) {
                            RowView(r.text, null, null, marks, true, i == on || i == open, { on = i; open = i; byKeys = false }) { open = i }
                            if (open == i) Popup(remember(bounds) { Hanging(bounds, beside = true) }, { open = -1 }, PopupProperties(focusable = byKeys, dismissOnClickOutside = false)) {
                                MenuPanel(r.rows, close, null, byKeys, first = false) { open = -1 }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MenuRow.choosable get() = this is MenuRow.Sub || this is MenuRow.Item && on

@Composable
private fun RowView(text: String, hint: String?, mark: Mark?, marks: Boolean, enabled: Boolean, lit: Boolean, onHover: () -> Unit, onClick: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    LaunchedEffect(hot) {
        if (!hot) return@LaunchedEffect
        // passing over a row on the way to another doesn't open its submenu
        if (hint == null) delay(60)
        onHover()
    }
    Row(
        Modifier.fillMaxWidth().height(l.em(2.25f)).clip(l.shape).background(if (enabled && (hot || lit)) l.raised else Color.Transparent)
            .clickable(taps, null, enabled, onClick = onClick).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (marks && mark != null) Box(Modifier.width(34.dp).padding(start = 4.dp), contentAlignment = Alignment.Center) { MarkView(mark) } else Spacer(Modifier.width(16.dp))
        Say(text, l.text(color = if (enabled) l.fg else l.muted), Modifier.weight(1f))
        if (hint == null) LineIcon(Line.CHEVRON_RIGHT, 10.dp, l.muted, Modifier.padding(start = 24.dp))
        else if (hint.isNotEmpty()) Say(hint, l.text(color = l.muted), Modifier.padding(start = 34.dp))
        else Spacer(Modifier.width(20.dp))
    }
}

@Composable
private fun MarkView(mark: Mark) {
    val l = look
    when (mark) {
        is Mark.Check -> Box(Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)).background(if (mark.on) l.accent else Color.Transparent), contentAlignment = Alignment.Center) {
            if (mark.on) LineIcon(Line.CHECK, 10.dp, l.onAccent)
            else Canvas(Modifier.size(14.dp)) {
                val w = 1.2.dp.toPx()
                drawRoundRect(l.muted, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(3.dp.toPx()), style = Stroke(w))
            }
        }
        is Mark.Pick -> if (mark.on) LineIcon(Line.CHECK, 11.dp, l.accent)
        is Mark.Dot -> Canvas(Modifier.size(18.dp)) {
            drawCircle(mark.color, 5.dp.toPx())
            if (mark.on) drawCircle(l.accent, 8.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        }
        is Mark.Draw -> LineIcon(mark.icon, 15.dp, l.muted)
    }
}

/** A button that shows what's chosen and opens the list to choose from. */
@Composable
fun Combo(options: List<String>, current: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    var open by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(IntRect.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(modifier.onGloballyPositioned { bounds = it.boundsInWindow().roundToIntRect() }) {
        Row(
            Modifier.fillMaxWidth().height(l.bh).clip(l.shape).background(if (hot) l.hoverButton else l.raised).clickable(taps, null) { open = true }.padding(start = 14.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Say(options.getOrElse(current) { "" }, l.text(bold = true), Modifier.weight(1f))
            LineIcon(Line.CHEVRON_DOWN, 9.dp, l.muted)
        }
        if (open) MenuPopup(
            options.mapIndexed { i, o -> MenuRow.Item(o, "", Mark.Pick(i == current), true) { onPick(i) } }, bounds, { open = false },
            width = with(density) { maxOf(bounds.width.toDp() - 12.dp, 160.dp) },
        )
    }
}
