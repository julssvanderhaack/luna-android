package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.Finished
import io.github.julssvanderhaack.luna.fs.VolumeType
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.formatSize
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.locFromKey
import io.github.julssvanderhaack.luna.ui.path
import io.github.julssvanderhaack.luna.ui.plural
import io.github.julssvanderhaack.luna.ui.rememberNetworkAsk
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** The column of icons, always there. The one of the panel that's open puts it away. */
@Composable
fun Rail(desk: Desk, s: AppSettings) {
    val l = look
    val w = l.em(3.3f)
    val side = w - 10.dp
    @Composable
    fun button(icon: Line, says: String, which: Side) {
        val on = s.desk.sidebar && desk.side == which
        FlatButton(icon, says, { if (which == Side.SEARCH && !on) desk.search() else desk.toggleSide(which) }, size = side, on = on)
    }
    Column(Modifier.width(w).fillMaxHeight().background(l.window).padding(start = 5.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        button(Line.FOLDER, tr("Lugares"), Side.PLACES)
        button(Line.SEARCH, tr("Buscar (Ctrl+F)"), Side.SEARCH)
        button(Line.RECENT, tr("Historial de operaciones"), Side.HISTORY)
        Spacer(Modifier.weight(1f))
        FlatButton(Line.GEAR, tr("Ajustes (Ctrl+,)"), { desk.vm.open(Route.Settings) }, size = side)
    }
}

/** The panel chosen in the column, with its title. */
@Composable
fun SidePanel(desk: Desk, s: AppSettings, modifier: Modifier) {
    val l = look
    Column(modifier.fillMaxHeight().background(l.window)) {
        Row(Modifier.fillMaxWidth().height(l.em(2.9f)).padding(start = 16.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(
                when (desk.side) {
                    Side.PLACES -> tr("Lugares")
                    Side.SEARCH -> tr("Buscar")
                    Side.HISTORY -> tr("Historial de operaciones")
                },
                l.text(color = l.muted), if (desk.side == Side.SEARCH) Modifier else Modifier.weight(1f),
            )
            // where it's being looked for
            if (desk.side == Side.SEARCH) Hint(desk.finder.root.path) { Say(desk.title(desk.finder.root), l.text(color = l.blue, bold = true), Modifier.padding(start = 14.dp)) }
            if (desk.side == Side.HISTORY) {
                val history by desk.vm.operations.history.collectAsStateWithLifecycle()
                if (history.isNotEmpty()) FlatButton(Line.TRASH, tr("Vaciar el historial"), desk.vm.operations::forgetHistory, size = l.em(1.8f))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (desk.side) {
                Side.PLACES -> Places(desk, s)
                Side.SEARCH -> FinderPanel(desk, desk.finder)
                Side.HISTORY -> History(desk)
            }
        }
    }
}

// ---- places ----

@Composable
private fun Places(desk: Desk, s: AppSettings) {
    val l = look
    val vm = desk.vm
    val tick by vm.tick.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val labels by vm.labels.collectAsStateWithLifecycle()
    val servers by vm.servers.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    val usual = remember(tick, volumes) { desk.usualPlaces() }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 6.dp, end = 6.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            usual.forEach { p -> PlaceRow(desk, p.name, p.loc, desk.placeIcon(p.loc)) }
            PlaceRow(desk, tr("Papelera"), Loc.Bin, Line.TRASH) {
                item(tr("Vaciar la papelera")) { desk.ask = Ask.EmptyTrash }
            }
            val tags = labels.used
            if (tags.isNotEmpty()) {
                SectionName(tr("Etiquetas"))
                tags.forEach { t -> PlaceRow(desk, t.label, Loc.Labelled(t), Line.TAG, dot = l.tag(t)) }
            }
            Marks(desk, s)
            SectionName(tr("Este equipo"))
            PlaceRow(desk, tr("Este equipo"), Loc.Computer, Line.COMPUTER)
            volumes.forEach { v ->
                val used = if (v.total > 0) (1f - v.free.toFloat() / v.total).coerceIn(0f, 1f) else null
                PlaceRow(
                    desk, v.label, Loc.Local(v.path), driveIcon(v.type), used = used, says = tr("%1 libres de %2", formatSize(v.free), formatSize(v.total)),
                    // the phone's own is already «Carpeta personal»
                    here = v.type != VolumeType.INTERNAL && desk.pane.loc == Loc.Local(v.path),
                ) {
                    if (v.type != VolumeType.INTERNAL) item(tr("Expulsar")) { desk.eject(v) }
                    item(tr("Qué ocupa espacio")) { vm.open(Route.Usage(Loc.Local(v.path))) }
                    sep()
                    item(tr("Propiedades")) { desk.properties(listOf(v.entry), Loc.Computer) }
                }
            }
            SectionName(tr("Red"))
            servers.forEach { srv ->
                PlaceRow(desk, srv.title, Loc.Remote(srv.id), Line.NETWORK, says = srv.url, here = (desk.pane.loc as? Loc.Remote)?.serverId == srv.id) {
                    if (vm.luna.remotes.isOpen(srv.id)) item(tr("Desconectar")) { desk.disconnect(srv.id) }
                    item(tr("Editar servidor…")) { vm.open(Route.EditServer(srv.id)) }
                }
            }
            found.filter { f -> servers.none { it.protocol == f.protocol && it.host == f.host && it.port == f.port } }.forEach { f ->
                Row1(desk, f.name, Line.NETWORK, says = "${f.protocol.scheme}://${f.host}", menu = { item(tr("Conectar…")) { vm.openFound(f) } }) { vm.openFound(f) }
            }
            var sees by remember { mutableStateOf(vm.luna.discovery.allowed()) }
            val ask = rememberNetworkAsk(vm) { sees = true }
            if (!sees) Row1(desk, tr("Buscar servidores en tu red"), Line.SEARCH, says = tr("Android pide permiso para ver los dispositivos de tu Wi-Fi")) { ask(true) }
            Row1(desk, tr("Conectar a un servidor…"), Line.NETWORK) { vm.open(Route.EditServer(null)) }
            Row1(desk, tr("Compartir este móvil"), Line.PHONE, says = tr("Para entrar en sus archivos desde el ordenador, por SFTP")) { vm.open(Route.PhoneServer) }
        }
        ScrollBar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

/** The name of a group of rows. */
@Composable
private fun SectionName(name: String, modifier: Modifier = Modifier) {
    val l = look
    Box(modifier.fillMaxWidth().height(l.em(1.5f) + 8.dp).padding(start = 8.dp, top = 8.dp), contentAlignment = Alignment.CenterStart) { Say(name, l.text(0.9f, l.muted)) }
}

private val SIDE = 16.dp

/** How tall a row is: the icon with some air, or the letter if it's bigger. */
private val Look.placeRow: Dp get() = maxOf(29.dp, em(1.3f) + 10.dp)

/** A row that takes you to [loc]: here with a click, in another tab with the wheel; files can be left on it. */
@Composable
private fun PlaceRow(
    desk: Desk, name: String, loc: Loc, icon: Line, modifier: Modifier = Modifier, dot: Color? = null, used: Float? = null, says: String = "", here: Boolean = desk.pane.loc.key == loc.key,
    more: MenuBuilder.() -> Unit = {},
) = Row1(
    desk, name, icon, modifier.dropZone("lugar:${loc.key}", loc.takeIf { it != Loc.Computer && it !is Loc.Media && (it !is Loc.Remote || it.path.isNotEmpty()) }), dot, used, says, here,
    target = desk.drag.isOver(loc), menu = desk.placeMenu(loc, more), onMiddle = { desk.goNewTab(loc) },
) { desk.go(loc) }

@Composable
private fun Row1(
    desk: Desk, name: String, icon: Line, modifier: Modifier = Modifier, dot: Color? = null, used: Float? = null, says: String = "", here: Boolean = false, target: Boolean = false,
    menu: (MenuBuilder.() -> Unit)? = null, onMiddle: () -> Unit = {}, onClick: () -> Unit,
) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Hint(says) {
        Row(
            modifier.fillMaxWidth().height(l.placeRow).clip(l.shape).background(if (here) l.raised else if (hot && !desk.drag.active) l.hoverPanel else Color.Transparent)
                .then(if (target) Modifier.border(1.5.dp, l.accent, l.shape) else Modifier)
                .then(if (menu != null) Modifier.onRightClick { desk.menus.at(it, build = menu) } else Modifier).onMiddleClick(onMiddle).clickable(taps, null, onClick = onClick)
                .then(if (used != null) Modifier.usage(l, used) else Modifier).padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dot != null) Canvas(Modifier.size(SIDE)) { drawCircle(dot, size.width * 0.32f) } else LineIcon(icon, SIDE, if (here) l.accent else l.muted)
            Say(name, l.text(), Modifier.padding(start = 10.dp))
        }
    }
}

/** How full a drive is, in a line under its name. */
private fun Modifier.usage(l: Look, used: Float) = drawBehind {
    val a = 34.dp.toPx()
    val w = (size.width - 8.dp.toPx() - a).coerceAtLeast(10.dp.toPx())
    val y = size.height - 4.dp.toPx()
    val h = 2.dp.toPx()
    drawRoundRect(l.border, Offset(a, y), Size(w, h), CornerRadius(h / 2))
    drawRoundRect(if (used > 0.9f) l.red else l.accent, Offset(a, y), Size(w * used, h), CornerRadius(h / 2))
}

/** The bookmarks: folders are added by leaving them here, and dragging them changes their order. */
@Composable
private fun Marks(desk: Desk, s: AppSettings) {
    val l = look
    val vm = desk.vm
    val marks = s.favorites.mapNotNull { k -> locFromKey(k)?.takeIf { it.isFolder }?.let { k to it } }
    val now by rememberUpdatedState(marks)
    // the one being taken up or down, and the gap where it'd go
    var held by remember { mutableStateOf<String?>(null) }
    var gap by remember { mutableStateOf<Int?>(null) }
    val step = l.placeRow + 2.dp
    val lit = desk.drag.over?.bookmarks == true && desk.drag.doing != null
    Column(Modifier.dropZone("marcadores", null, bookmarks = true).then(if (lit) Modifier.border(1.5.dp, l.accent, l.shape) else Modifier), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionName(tr("Marcadores"))
        if (marks.isEmpty()) return@Column Box(
            Modifier.fillMaxWidth().height(l.placeRow).drawBehind {
                drawRoundRect(
                    l.mix(l.p.backgroundDark, l.p.foregroundDim, 0.6), Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), CornerRadius(2.dp.toPx()),
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }.padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LineIcon(Line.BOOKMARK, SIDE, l.muted)
                Say(tr("Arrastra carpetas aquí"), l.text(color = l.muted), Modifier.padding(start = 10.dp))
            }
        }
        Column(
            Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                    val row = step.toPx()
                    val i = (down.position.y / row).toInt()
                    val key = now.getOrNull(i)?.first ?: return@awaitEachGesture
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (held != null) c.consume()
                        if (!c.pressed) {
                            val to = gap
                            // on itself, above or below, it stays where it is
                            if (held != null && to != null && to != i && to != i + 1) vm.moveFavorite(key, now.getOrNull(to)?.first)
                            break
                        }
                        if (held == null && abs(c.position.y - down.position.y) > 6.dp.toPx()) {
                            held = key
                            c.consume()
                        }
                        if (held != null) gap = if (c.position.x < 0 || c.position.x > size.width) null else ((c.position.y + row / 2) / row).toInt().coerceIn(0, now.size)
                    }
                    held = null
                    gap = null
                }
            }.drawBehind {
                val g = gap ?: return@drawBehind
                val y = (g * step.toPx() - 1.dp.toPx()).coerceIn(1.dp.toPx(), size.height - 1.dp.toPx())
                drawLine(l.accent, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
            },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            marks.forEach { (k, loc) ->
                PlaceRow(desk, desk.title(loc), loc, if (loc is Loc.Remote) Line.NETWORK else Line.BOOKMARK, if (held == k) Modifier.clip(l.shape).background(l.accent.copy(alpha = 0.12f)) else Modifier, says = desk.address(loc)) {
                    item(tr("Quitar de marcadores")) { vm.toggleFavorite(loc) }
                }
            }
        }
        Spacer(Modifier.height(l.placeRow / 2 - 8.dp))
    }
}

// ---- history ----

/** What has been done with files, the last thing first. */
@Composable
private fun History(desk: Desk) {
    val l = look
    val list by desk.vm.operations.history.collectAsStateWithLifecycle()
    if (list.isEmpty()) return Say(tr("Todavía no hay operaciones."), l.text(color = l.muted), Modifier.padding(start = 16.dp, end = 12.dp, top = 4.dp), lines = 3)
    val state = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state) { items(list, key = { it.id }) { Past(it) } }
        ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun Past(f: Finished) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    var open by remember { mutableStateOf(false) }
    val bad = f.errors.isNotEmpty()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(l.shape).background(if (hot) l.hoverPanel else Color.Transparent).clickable(taps, null) { open = !open }.padding(6.dp)) {
            LineIcon(if (open) Line.CHEVRON_DOWN else Line.CHEVRON_RIGHT, 9.dp, l.muted, Modifier.padding(top = 4.dp))
            Column(Modifier.padding(start = 8.dp)) {
                Say(f.title, l.text(), lines = if (open) 6 else 2)
                Say("${SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT).format(Date(f.time))} · ${f.ending.label}", l.text(0.85f, if (bad) l.red else l.muted), Modifier.padding(top = 2.dp))
            }
        }
        if (open) SelectionContainer {
            Column(Modifier.padding(start = 23.dp, end = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (f.paths.isNotEmpty()) Say(plural(f.paths.size, "elemento", "elementos"), l.text(0.92f, l.muted))
                f.paths.take(40).forEach { (a, b) -> Say(if (a == b) a else "$a → $b", l.text(0.92f), lines = 4) }
                if (f.paths.size > 40) Say(tr("… y %1 más", f.paths.size - 40), l.text(0.92f, l.muted))
                f.errors.take(40).forEach { Say(it, l.text(0.92f, l.red), lines = 6) }
            }
        }
        Rule(Modifier.padding(top = 6.dp), l.mix(l.p.backgroundDark, l.p.muted, 0.5))
    }
}
