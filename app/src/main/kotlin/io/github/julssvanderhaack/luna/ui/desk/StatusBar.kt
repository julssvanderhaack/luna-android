package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.Operation
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.formatLeft
import io.github.julssvanderhaack.luna.ui.formatSize
import io.github.julssvanderhaack.luna.ui.formatSpeed
import io.github.julssvanderhaack.luna.ui.formatWhen
import io.github.julssvanderhaack.luna.ui.plural
import kotlinx.coroutines.delay

/** The icon of each view. */
val DeskView.icon get() = when (this) {
    DeskView.ICONS -> Line.ICONS
    DeskView.COMPACT -> Line.COMPACT
    DeskView.LIST -> Line.LIST
    DeskView.DETAILS -> Line.DETAILS
    DeskView.TREE -> Line.TREE
    DeskView.COLUMNS -> Line.COLUMNS
}

/** At the foot: the side panel, the split and the view, what's going on, what's picked and how much room is left. */
@Composable
fun StatusBar(desk: Desk, s: AppSettings, snack: SnackbarHostState) {
    val l = look
    val h = l.em(2f)
    val side = h * 1.25f
    val p = desk.pane
    val ops = busyWith(desk)
    val volumes by desk.vm.volumes.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxWidth().height(h).background(l.window)) {
        val wide = maxWidth / l.k
        Row(Modifier.fillMaxSize().padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusButton(Line.SIDEBAR, tr("Barra lateral (F9)"), side, s.desk.sidebar) { desk.toggleSide() }
            StatusButton(Line.SPLIT, tr("Vista dividida (F3)"), side, desk.tab.panes.size > 1) { desk.split() }
            var at by remember { mutableStateOf(Rect.Zero) }
            Box(Modifier.onGloballyPositioned { at = it.boundsInWindow() }) {
                StatusButton(p.view.icon, tr("Modo de vista: %1", p.view.label), side, false) { desk.menus.under(at) { with(desk) { viewItems() } } }
            }
            Spacer(Modifier.width(7.dp))
            val room = if (wide < 760.dp) 0 else 1
            // what isn't a copy says how it goes by itself; copies are told all together, with the details in their panel
            val (copies, rest) = ops.partition { it.progress.value.bytes }
            if (copies.isNotEmpty() && room > 0) Copies(desk, copies)
            rest.take(2).forEach { if (room > 0) Job(it) }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { State(desk, p, ops.isNotEmpty(), snack) }
            val here = p.loc
            val vol = if (here is Loc.Local) remember(volumes, here) { desk.vm.luna.volumes.of(here.path) } else null
            if (vol != null && wide >= 620.dp) Say(tr("%1 libres de %2", formatSize(vol.free), formatSize(vol.total)), l.text(color = l.muted), Modifier.padding(start = 18.dp))
            if (p.view == DeskView.ICONS && wide >= 520.dp) {
                Spacer(Modifier.width(12.dp))
                StatusButton(Line.MINUS, tr("Iconos más pequeños"), side, false) { desk.zoom(-1) }
                Percent(s.desk.icon * 100 / 64) { desk.zoom(2 - s.desk.iconZoom) }
                Spacer(Modifier.width(3.dp))
                StatusButton(Line.PLUS, tr("Iconos más grandes"), side, false) { desk.zoom(1) }
            }
        }
    }
}

@Composable
private fun StatusButton(icon: Line, says: String, w: Dp, on: Boolean, onClick: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Hint(says) {
        Box(
            Modifier.padding(end = 3.dp).width(w).fillMaxHeight().clip(l.shape).background(if (on || hot) l.raised else Color.Transparent)
                .clickable(taps, null, role = Role.Button, onClick = onClick).semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) { LineIcon(icon, l.em(1f), if (on) l.accent else if (hot) l.fg else l.muted) }
    }
}

@Composable
private fun Percent(n: Int, onClick: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Hint(tr("Restablecer al 100 %")) { Say("$n%", l.text(color = if (hot) l.fg else l.muted), Modifier.clickable(taps, null, onClick = onClick)) }
}

/** «3/5 · 84 MB/s · faltan 16 s»: pressing it opens the panel with the details. */
@Composable
private fun Copies(desk: Desk, ops: List<Operation>) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    var at by remember { mutableStateOf(Rect.Zero) }
    val all = remember(ops) { desk.vm.operations.overall(ops) }
    val files = ops.sumOf { it.progress.value.files }
    val text = listOfNotNull(
        when {
            ops.all { it.progress.value.counting } -> tr("Calculando…")
            files > 1 -> "${ops.sumOf { it.progress.value.filesDone }}/$files"
            else -> all.fraction?.let { "${(it * 100).toInt()} %" }
        },
        all.speed.takeIf { it > 0 }?.let(::formatSpeed), all.left?.takeIf { it > 0 }?.let { tr("faltan %1", formatLeft(it)) },
    ).joinToString(" · ")
    Row(
        Modifier.padding(end = 12.dp).fillMaxHeight().onGloballyPositioned { at = it.boundsInWindow() }.clip(RoundedCornerShape(4.dp)).background(l.yellow.copy(alpha = if (hot) 0.28f else 0.16f))
            .clickable(taps, null) { desk.toggleTransfers(at) }.padding(horizontal = 6.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(l.yellow))
        Say(text, l.text(), Modifier.padding(start = 6.dp, end = 5.dp))
    }
}

/** Anything else that takes a while: its name, how it goes and a × to stop it. */
@Composable
private fun Job(op: Operation) {
    val l = look
    val p by op.progress.collectAsStateWithLifecycle()
    val f = p.fraction
    var turn by remember { mutableStateOf(0f) }
    if (f == null) LaunchedEffect(Unit) { while (true) withFrameMillis { turn = it % 1100 / 1100f } }
    Row(Modifier.padding(end = 12.dp).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(l.yellow.copy(alpha = 0.16f)).padding(start = 6.5.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(l.yellow))
        Say(if (op.cancelling) tr("Cancelando…") else p.title, l.text(), Modifier.padding(start = 6.dp, end = 10.dp).widthIn(max = 220.dp))
        Track(f, turn, Modifier.width(90.dp).height(6.dp))
        if (f != null) Say("${(f * 100).toInt()} %", l.text(color = l.muted), Modifier.padding(start = 8.dp))
        FlatButton(Line.CLOSE, tr("Cancelar"), op::cancel, Modifier.padding(start = 6.dp), size = 18.dp, side = 9.dp)
    }
}

/** How much is done; while that isn't known, a piece that goes from side to side ([turn], 0…1). */
@Composable
fun Track(f: Float?, turn: Float, modifier: Modifier) {
    val l = look
    Canvas(modifier.clip(RoundedCornerShape(3.dp)).background(l.raised)) {
        val r = CornerRadius(size.height / 2)
        if (f != null) drawRoundRect(l.accent, size = Size(size.width * f.coerceIn(0f, 1f), size.height), cornerRadius = r)
        else drawRoundRect(l.accent, Offset(size.width * (1.3f * turn - 0.3f), 0f), Size(size.width * 0.3f, size.height), r)
    }
}

/**
 * A dot (green: all is well; yellow: reading or working; red: it can't be read), what's picked
 * and what there is to say about it. What has just been done takes its place for a while.
 */
@Composable
private fun RowScope.State(desk: Desk, p: Pane, working: Boolean, snack: SnackbarHostState) {
    val l = look
    val news = snack.currentSnackbarData
    LaunchedEffect(news) {
        if (news == null) return@LaunchedEffect
        delay(if (news.visuals.duration == SnackbarDuration.Long) 10_000 else 4_500)
        news.dismiss()
    }
    val dot = when {
        p.trouble is Trouble.Failed -> l.red
        p.loading || working -> l.yellow
        else -> l.green
    }
    Box(Modifier.padding(end = 10.dp).size(8.dp).clip(CircleShape).background(dot))
    if (news != null) {
        Say(news.visuals.message, l.text(color = if (news.visuals.actionLabel != null) l.green else l.fg, bold = true), Modifier.weight(1f, fill = false))
        news.visuals.actionLabel?.let { DeskLink(it, news::performAction, Modifier.padding(start = 14.dp)) }
        return
    }
    val list = desk.picked(p)
    val (state, detail) = when {
        p.loading && p.entries.isEmpty() -> tr("Cargando…") to ""
        list.isEmpty() -> plural(p.entries.size, "elemento", "elementos") to ""
        list.size == 1 -> {
            val e = list[0]
            val gone = desk.vm.bin[e.path]
            "«${e.name}»" to listOfNotNull(
                if (e.isDir) null else formatSize(e.size),
                facts(desk, p, e.path),
                formatWhen(e.modified).takeIf { it.isNotEmpty() }?.let { if (gone != null) tr("eliminado %1", it) else tr("modificado %1", it) },
            ).joinToString("  ·  ")
        }
        else -> tr("%1 de %2 seleccionados", list.size, maxOf(p.entries.size, list.size)) to
            list.filter { !it.isDir }.takeIf { it.isNotEmpty() }?.let { formatSize(it.sumOf { e -> e.size }) }.orEmpty()
    }
    Say(state, l.text(bold = true), Modifier.weight(1f, fill = false))
    if (detail.isNotEmpty()) Say(detail, l.text(color = l.muted), Modifier.weight(1.2f, fill = false).padding(start = 18.dp))
}

/** What's inside a photo, a song or a video, in a word, once the pointer has rested on it. */
@Composable
private fun facts(desk: Desk, p: Pane, path: String): String? {
    val e = desk.picked(p).singleOrNull() ?: return null
    val fact by produceState<String?>(null, path, e.modified) {
        value = null
        if (p.loc is Loc.Remote || e.isDir) return@produceState
        // going past with the arrows, not every file is read
        delay(150)
        value = desk.factOf(e)
    }
    return fact
}
