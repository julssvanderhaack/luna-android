package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.Operation
import io.github.julssvanderhaack.luna.R
import io.github.julssvanderhaack.luna.tr

/** How tall the bar at the top is, and what's in it. */
val Look.bar: Dp get() = maxOf(42.dp, em(2.9f))

/** How much things that aren't letters grow with them. */
val Look.k: Float get() = s / Look.LETTER

/** What Luna is doing with files, a moment after it starts; read again on every beat. */
@Composable
fun busyWith(desk: Desk): List<Operation> {
    val running by desk.vm.operations.running.collectAsStateWithLifecycle()
    val beat by desk.vm.operations.beat.collectAsStateWithLifecycle()
    return remember(running, beat) { running.filter { it.shown } }
}

private enum class Tool { SEARCH, UP, FORWARD, BACK }

/** Luna's menu, back, forward, up, the path and the search; and what's being copied, if anything is. */
@Composable
fun TopBar(desk: Desk) {
    val l = look
    val h = l.bar - 10.dp
    val p = desk.pane
    val busy = busyWith(desk).any { it.progress.value.bytes }
    // the line under it is one of its points
    BoxWithConstraints(Modifier.fillMaxWidth().height(l.bar - 1.dp).background(l.window).padding(start = 6.dp, end = 8.dp, top = 5.dp, bottom = 4.dp)) {
        val side = h * 1.2f
        val label = maxWidth + 14.dp >= 560.dp * l.k
        val measurer = rememberTextMeasurer()
        val style = l.text(1.08f, bold = true)
        val word = with(LocalDensity.current) { measurer.measure("Luna", style).size.width.toDp() }
        val logo = 28.dp + h + if (label) word + 8.dp else 0.dp
        // the path keeps what the others leave; if that isn't enough, off go the ones that are also somewhere else
        val shown = Tool.entries.toMutableList()
        fun room() = maxWidth - logo - 11.dp - (side + 3.dp) * shown.size - if (busy) h + 3.dp else 0.dp
        for (t in Tool.entries) if (room() < 200.dp * minOf(l.k, 1.5f)) shown -= t
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            LogoButton(desk, logo, h, label)
            Spacer(Modifier.width(2.dp))
            if (Tool.BACK in shown) ToolButton(Line.LEFT, tr("Atrás (Alt+←)"), side, p.back.isNotEmpty(), desk::back)
            if (Tool.FORWARD in shown) ToolButton(Line.RIGHT, tr("Adelante (Alt+→)"), side, p.forward.isNotEmpty(), desk::forward)
            if (Tool.UP in shown) ToolButton(Line.UP, tr("Carpeta superior (Alt+↑)"), side, desk.parent(p.loc) != null, desk::up)
            PathBar(desk, Modifier.weight(1f))
            if (Tool.SEARCH in shown) ToolButton(Line.SEARCH, tr("Buscar (Ctrl+F)"), side, true, desk::search)
            if (busy) TransferButton(desk, h)
        }
    }
}

@Composable
private fun LogoButton(desk: Desk, w: Dp, h: Dp, label: Boolean) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    var at by remember { mutableStateOf(Rect.Zero) }
    Hint(tr("Menú de Luna")) {
        Row(
            Modifier.width(w).height(h).onGloballyPositioned { at = it.boundsInWindow() }.clip(l.shape).background(if (hot) l.raised else Color.Transparent)
                .clickable(taps, null, role = Role.Button) { desk.menus.under(at.translate(0f, 5f), desk.mainMenu()) }.semantics { contentDescription = tr("Menú de Luna") },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.padding(start = 6.dp).size(h), contentAlignment = Alignment.Center) { Image(painterResource(R.mipmap.ic_luna), null, Modifier.size(h * 0.82f)) }
            if (label) Say("Luna", l.text(1.08f, bold = true), Modifier.padding(start = 2.dp))
            Spacer(Modifier.weight(1f))
            LineIcon(Line.CHEVRON_DOWN, 11.dp, l.muted, Modifier.padding(top = 2.dp, end = 7.5.dp))
        }
    }
}

@Composable
private fun ToolButton(icon: Line, says: String, w: Dp, enabled: Boolean, onClick: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Hint(says) {
        Box(
            Modifier.width(w).height(l.bar - 10.dp).clip(l.shape).background(if (enabled && hot) l.raised else Color.Transparent)
                .clickable(taps, null, enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) { LineIcon(icon, l.em(1.2f), if (!enabled) l.mix(l.p.foregroundDim, l.p.backgroundDark, 0.55) else if (hot) l.fg else l.mix(l.p.foreground, l.p.foregroundDim, 0.35)) }
    }
}

/** A ring with how much has been copied; it opens the panel with the details. */
@Composable
private fun TransferButton(desk: Desk, h: Dp) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    val ops = busyWith(desk)
    val f = remember(ops) { desk.vm.operations.overall(ops).fraction }
    // round and round while it's still counting
    var turn by remember { mutableStateOf(0f) }
    if (f == null) androidx.compose.runtime.LaunchedEffect(Unit) { while (true) withFrameMillis { turn = it % 1000 / 1000f } }
    Hint(if (desk.transfers) "" else tr("Transferencias") + if (f != null) " · ${(f * 100).toInt()} %" else "") {
        Box(
            Modifier.size(h).onGloballyPositioned { desk.transfersAt = it.boundsInWindow() }.clip(l.shape).background(if (hot || desk.transfers) l.raised else Color.Transparent)
                .clickable(taps, null, role = Role.Button) { desk.toggleTransfers() }.semantics { contentDescription = tr("Transferencias") },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.4f
                val w = maxOf(r * 0.18f, 1.6.dp.toPx())
                drawCircle(l.mix(l.p.background, l.p.foregroundDim, 0.4), r, style = Stroke(w))
                drawArc(
                    l.accent, if (f == null) turn * 360 else -90f, (f ?: 0.24f) * 360, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2),
                    style = Stroke(w, cap = StrokeCap.Butt),
                )
                line(Line.DOWNLOADS, center, r * 1.32f, l.fg)
            }
        }
    }
}
