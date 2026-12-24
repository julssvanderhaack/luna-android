package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The arrows of an edge that can be dragged. */
val SIDEWAYS = PointerIcon(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)
val UPDOWN = PointerIcon(android.view.PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW)

/** Tells [taps] when the pointer is over this. */
fun Modifier.hoverOn(taps: MutableInteractionSource) = hoverable(taps)

/** The right button of the mouse, or a finger held still, with where it was in the window. */
@Composable
fun Modifier.onRightClick(action: (Offset) -> Unit): Modifier {
    val act by rememberUpdatedState(action)
    val origin = remember { arrayOf(Offset.Zero) }
    return onGloballyPositioned { origin[0] = it.positionInWindow() }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type != PointerEventType.Press || e.changes.any { it.isConsumed && it.type == PointerType.Mouse }) continue
                val c = e.changes[0]
                if (c.type == PointerType.Mouse) {
                    if (!e.buttons.isSecondaryPressed) continue
                    e.changes.forEach { it.consume() }
                    act(origin[0] + c.position)
                } else try {
                    withTimeout(viewConfiguration.longPressTimeoutMillis) { still(c.id) }
                } catch (_: PointerEventTimeoutCancellationException) {
                    act(origin[0] + c.position)
                    // the tap that would follow isn't one
                    do {
                        val m = awaitPointerEvent(PointerEventPass.Initial)
                        m.changes.forEach { it.consume() }
                    } while (m.changes.any { it.pressed })
                }
            }
        }
    }
}

/** Until the finger goes up or moves away. */
private suspend fun AwaitPointerEventScope.still(id: PointerId) {
    var from: Offset? = null
    while (true) {
        val c = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == id } ?: return
        val start = from ?: c.previousPosition.also { from = it }
        if (!c.pressed || (c.position - start).getDistance() > viewConfiguration.touchSlop) return
    }
}

/** The wheel as a button. */
@Composable
fun Modifier.onMiddleClick(action: () -> Unit): Modifier {
    val act by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type == PointerEventType.Press && e.buttons.isTertiaryPressed && e.changes.none { it.isConsumed }) {
                    e.changes.forEach { it.consume() }
                    act()
                }
            }
        }
    }
}

/** Ctrl + the wheel: [action] gets 1 going up and -1 going down. */
fun Modifier.onCtrlWheel(action: (Int) -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.type == PointerEventType.Scroll && e.keyboardModifiers.isCtrlPressed) {
                val d = e.changes[0].scrollDelta.y
                e.changes.forEach { it.consume() }
                if (d != 0f) action(if (d < 0) 1 else -1)
            }
        }
    }
}

/** Where there's nowhere to go but sideways, the wheel goes there. */
fun Modifier.wheelSideways(by: (Float) -> Unit) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type != PointerEventType.Scroll || e.changes.any { it.isConsumed }) continue
            val d = e.changes[0].scrollDelta
            if (d.y != 0f) {
                by(d.y * 64.dp.toPx())
                e.changes.forEach { it.consume() }
            }
        }
    }
}

/** A strip whose edge is dragged with the mouse; [by] gets how far, in dp. */
@Composable
fun Modifier.grip(orientation: Orientation, onDone: () -> Unit = {}, by: (Float) -> Unit): Modifier {
    val density = LocalDensity.current
    val move by rememberUpdatedState(by)
    return pointerHoverIcon(if (orientation == Orientation.Horizontal) SIDEWAYS else UPDOWN)
        .draggable(rememberDraggableState { move(it / density.density) }, orientation, startDragImmediately = true, onDragStopped = { onDone() })
}

/** Below the pointer's thing, and inside the window. */
private object Bubble : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(4, maxOf(4, windowSize.width - popupContentSize.width - 4))
        val below = anchorBounds.bottom + 6
        return IntOffset(x, if (below + popupContentSize.height <= windowSize.height) below else anchorBounds.top - popupContentSize.height - 6)
    }
}

@Composable
fun HintBubble(text: String) {
    val l = look
    Popup(Bubble, properties = PopupProperties(focusable = false, dismissOnClickOutside = false)) {
        Say(
            text, l.text(0.92f),
            Modifier.widthIn(max = 420.dp).clip(l.shape).background(l.surface).border(1.dp, l.border, l.shape).padding(horizontal = 9.dp, vertical = 6.dp), lines = 8,
        )
    }
}

/** Something that can be scrolled, for [ScrollBar]: how much there is, where it is and what fits, in pixels. */
interface Scrolling {
    val total: Float
    val at: Float
    val view: Float
    suspend fun to(px: Float)
}

@Composable
fun rememberScrolling(s: LazyListState): Scrolling = remember(s) {
    object : Scrolling {
        // rows are about as tall as the ones in sight: good enough for a bar
        private val mean get() = s.layoutInfo.visibleItemsInfo.let { v -> if (v.isEmpty()) 1f else (v.last().offset + v.last().size - v.first().offset) / v.size.toFloat() }
        override val total get() = mean * s.layoutInfo.totalItemsCount + s.layoutInfo.afterContentPadding
        override val at get() = s.firstVisibleItemIndex * mean + s.firstVisibleItemScrollOffset
        override val view get() = (s.layoutInfo.viewportEndOffset - s.layoutInfo.viewportStartOffset).toFloat()
        override suspend fun to(px: Float) {
            val i = (px / mean).toInt().coerceIn(0, maxOf(0, s.layoutInfo.totalItemsCount - 1))
            s.scrollToItem(i, (px - i * mean).toInt().coerceAtLeast(0))
        }
    }
}

@Composable
fun rememberScrolling(s: LazyGridState): Scrolling = remember(s) {
    object : Scrolling {
        private val columns get() = s.layoutInfo.visibleItemsInfo.maxOfOrNull { it.column + 1 }?.coerceAtLeast(1) ?: 1
        private val rowHeight get() = s.layoutInfo.visibleItemsInfo.let { v ->
            if (v.isEmpty()) 1f else (v.last().offset.y + v.last().size.height - v.first().offset.y).toFloat() / (v.last().row - v.first().row + 1).coerceAtLeast(1)
        }
        override val total get() = rowHeight * ((s.layoutInfo.totalItemsCount + columns - 1) / columns)
        override val at get() = s.firstVisibleItemIndex / columns * rowHeight + s.firstVisibleItemScrollOffset
        override val view get() = (s.layoutInfo.viewportEndOffset - s.layoutInfo.viewportStartOffset).toFloat()
        override suspend fun to(px: Float) {
            val row = (px / rowHeight).toInt()
            s.scrollToItem((row * columns).coerceIn(0, maxOf(0, s.layoutInfo.totalItemsCount - 1)), (px - row * rowHeight).toInt().coerceAtLeast(0))
        }
    }
}

/** The thin bar at the side of a list, which can be dragged; there only if there's something to scroll. */
@Composable
fun ScrollBar(s: Scrolling, modifier: Modifier = Modifier) {
    val l = look
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    var height by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf<Float?>(null) }
    Box(modifier.fillMaxHeight().width(12.dp).hoverable(taps).onSizeChanged { height = it.height }) {
        val total = s.total
        val view = s.view
        if (total <= view + 1 || height == 0) return@Box
        val least = with(density) { 28.dp.toPx() }
        val thumb = maxOf(height * view / total, least)
        val room = height - thumb
        val y = room * (s.at / (total - view)).coerceIn(0f, 1f)
        val drag = rememberDraggableState { d ->
            val now = ((held ?: y) + d).coerceIn(0f, room)
            held = now
            scope.launch { s.to(now / room * (total - view)) }
        }
        Box(
            Modifier.offset { IntOffset(0, (held ?: y).roundToInt()) }.fillMaxWidth().height(with(density) { thumb.toDp() })
                .draggable(drag, Orientation.Vertical, onDragStarted = { held = y }, onDragStopped = { held = null })
                // a thread until the pointer comes to it
                .padding(start = if (hot || held != null) 2.dp else 7.dp, end = 2.dp, top = 2.dp, bottom = 2.dp).clip(RoundedCornerShape(4.dp)).background(if (hot || held != null) l.muted else l.muted.copy(alpha = 0.45f)),
        )
    }
}

@Composable
fun ScrollBar(s: ScrollState, modifier: Modifier = Modifier) = ScrollBar(
    remember(s) {
        object : Scrolling {
            override val total get() = (s.maxValue + s.viewportSize).toFloat()
            override val at get() = s.value.toFloat()
            override val view get() = s.viewportSize.toFloat()
            override suspend fun to(px: Float) {
                s.scrollTo(px.roundToInt())
            }
        }
    },
    modifier,
)
