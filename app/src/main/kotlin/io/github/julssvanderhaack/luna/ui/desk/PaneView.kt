package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.remote.AuthException
import io.github.julssvanderhaack.luna.remote.HostKeyException
import io.github.julssvanderhaack.luna.remote.NoNetworkException
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.DelayedSpinner
import io.github.julssvanderhaack.luna.ui.HostKeyDialog
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.PasswordDialog
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.at
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.path
import io.github.julssvanderhaack.luna.ui.rememberNetworkAsk
import kotlinx.coroutines.CancellationException

/** Reads the folder of [p], and the ones open in its tree and its columns, every time something changes. */
@Composable
private fun Reading(desk: Desk, p: Pane, s: AppSettings) {
    val vm = desk.vm
    val tick by vm.tick.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    LaunchedEffect(p.loc, tick, p.attempt, s.showHidden, s.sort, if (p.loc == Loc.Computer || p.loc == Loc.Bin) volumes else null) {
        // coming back to a folder shows its last listing straight away; the fresh one replaces it
        if (p.loading) vm.cachedList(p.loc, s)?.let(p::show)
        try {
            val real = vm.resolve(p.loc)
            if (real != p.loc) return@LaunchedEffect p.relocate(real)
            val list = vm.list(p.loc, s)
            for (d in p.expanded + p.columns) p.kids[d] = runCatching { vm.list(p.loc.at(d), s) }.getOrDefault(emptyList())
            p.show(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HostKeyException) {
            p.trouble = Trouble.HostKey(e)
        } catch (e: AuthException) {
            val typed = (p.trouble as? Trouble.Password) != null || p.asked
            p.trouble = if (vm.luna.servers.find((p.loc as? Loc.Remote)?.serverId.orEmpty())?.password != null && !typed) {
                Trouble.Failed(tr("El servidor no acepta el usuario, la contraseña o la clave guardados"))
            } else Trouble.Password(wrong = typed)
        } catch (e: NoNetworkException) {
            p.trouble = Trouble.NoNetwork(e.message.orEmpty())
        } catch (e: Exception) {
            p.trouble = Trouble.Failed(e.message ?: e.javaClass.simpleName)
        }
        p.loading = false
    }
    LaunchedEffect(p.entries, s.folderSizes) { vm.measure(p.loc, p.entries) }
}

/** One of the folders of the window, with its strip on top if there are two. */
@Composable
fun PaneView(desk: Desk, i: Int, p: Pane, s: AppSettings, modifier: Modifier) {
    val l = look
    val vm = desk.vm
    val active = desk.tab.active == i
    val split = desk.tab.panes.size > 1
    val labels by vm.labels.collectAsStateWithLifecycle()
    val sizes by vm.sizes.collectAsStateWithLifecycle()
    val clip by vm.clip.collectAsStateWithLifecycle()
    val cut = remember(clip, p.loc) { clip?.takeIf { it.cut && it.vfsId == vm.vfsIdOf(p.loc) }?.entries?.mapTo(HashSet()) { it.path } ?: emptySet() }
    Reading(desk, p, s)
    Column(modifier.background(l.surface)) {
        if (split) PaneHead(desk, i, p, active)
        if (p.loc == Loc.Bin) Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), horizontalArrangement = Arrangement.End) {
                OutlineButton(tr("Vaciar papelera"), { desk.focus(i); desk.ask = Ask.EmptyTrash }, enabled = p.entries.isNotEmpty())
            }
            Rule(color = l.mix(l.p.background, l.p.muted, 0.5))
        }
        val band = remember(p) { Band(p) }
        DisposableEffect(band) {
            desk.bands += band
            onDispose { desk.bands -= band }
        }
        var frame by remember { mutableStateOf(Rect.Zero) }
        val density = LocalDensity.current
        val edge = with(density) { 36.dp.toPx() }
        // carrying something, or drawing the band, near the edge moves the list
        LaunchedEffect(band.active, desk.drag.active) {
            while (band.active || desk.drag.active) {
                withFrameNanos { }
                val at = if (band.active) band.at else desk.drag.at
                if (!band.active && !frame.contains(at)) continue
                val side = p.view == DeskView.COMPACT
                val (a, from, to) = if (side) Triple(at.x, frame.left, frame.right) else Triple(at.y, frame.top, frame.bottom)
                val by = if (a < from + edge) a - from - edge else if (a > to - edge) a - to + edge else 0f
                if (by != 0f && p.scroll(by * 0.35f) != 0f) band.update()
            }
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { frame = it.boundsInWindow() }
                .dropZone("pane${p.id}", p.loc.takeIf { it.isFolder && it.path.isNotEmpty() })
                .files(desk, p, i, band) { frame.topLeft }
                .onCtrlWheel(desk::zoom),
        ) {
            val scene = Scene(desk, p, active, s, labels, cut, if (s.folderSizes && p.loc !is Loc.Remote) sizes else emptyMap())
            when (val t = p.trouble) {
                is Trouble.Failed -> Middle {
                    Say(t.message, l.text(color = l.muted), Modifier.widthIn(max = 520.dp), lines = 6)
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlineButton(tr("Reintentar"), { p.loading = true; p.trouble = null; p.attempt++ }, primary = true)
                        (p.loc as? Loc.Remote)?.let { r -> OutlineButton(tr("Editar servidor"), { vm.open(Route.EditServer(r.serverId)) }) }
                    }
                }
                is Trouble.NoNetwork -> {
                    val ask = rememberNetworkAsk(vm) { p.again() }
                    LaunchedEffect(Unit) { ask(false) }
                    Middle {
                        Say(t.message, l.text(color = l.muted), Modifier.widthIn(max = 520.dp), lines = 6)
                        Row(Modifier.padding(top = 14.dp)) { OutlineButton(tr("Dar permiso"), { ask(true) }, primary = true) }
                    }
                }
                is Trouble.HostKey -> {
                    Middle { CircularProgressIndicator() }
                    HostKeyDialog(t.e.hostPort, t.e.fingerprint, t.e.changed, onDismiss = { p.trouble = null; p.leave() }) {
                        vm.trustHost(t.e.hostPort, t.e.fingerprint)
                        p.again()
                    }
                }
                is Trouble.Password -> {
                    Middle { CircularProgressIndicator() }
                    PasswordDialog(desk.title(p.loc), t.wrong, onDismiss = { p.trouble = null; p.leave() }) {
                        vm.typedPassword((p.loc as Loc.Remote).serverId, it)
                        p.asked = true
                        p.again()
                    }
                }
                null -> when {
                    p.entries.isEmpty() && p.loading -> Middle { DelayedSpinner() }
                    p.entries.isEmpty() -> Middle {
                        Say(
                            when (p.loc) {
                                Loc.Bin -> tr("La papelera está vacía")
                                is Loc.Labelled -> tr("No hay nada aquí todavía")
                                is Loc.Media -> tr("No hay nada aquí todavía")
                                else -> tr("Carpeta vacía")
                            },
                            l.text(color = l.muted),
                        )
                    }
                    else -> androidx.compose.runtime.key(p.id, p.loc.key, p.view) {
                        when (p.view) {
                            DeskView.ICONS -> scene.IconsView()
                            DeskView.COMPACT -> scene.CompactView()
                            DeskView.COLUMNS -> scene.ColumnsView()
                            else -> scene.ListView()
                        }
                    }
                }
            }
            band.rect?.let { r ->
                Box(Modifier.matchParentSize()) {
                    val a = r.topLeft - frame.topLeft
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        drawRect(l.accent.copy(alpha = 0.16f), a, r.size)
                        drawRect(l.accent, a, r.size, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    }
                }
            }
            // what's being carried would fall in this folder, and not in one of the ones in it
            if (desk.drag.over?.to == p.loc && desk.drag.isOver(p.loc)) Box(Modifier.matchParentSize().border(2.dp, l.accent))
        }
    }
}

@Composable
private fun Middle(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
}

/** With two folders side by side: which one it is and, by its colour, whether it has the keyboard. */
@Composable
private fun PaneHead(desk: Desk, i: Int, p: Pane, active: Boolean) {
    val l = look
    Row(Modifier.fillMaxWidth().height(l.em(2f)).clickable(androidx.compose.foundation.interaction.MutableInteractionSource(), null) { desk.focus(i) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Say(desk.title(p.loc), l.text(color = if (active) l.accent else l.muted, bold = true))
        if (p.loc.isFolder) Say(p.loc.path, l.text(0.92f, l.muted), Modifier.padding(start = 10.dp))
    }
    Rule(color = l.mix(l.p.background, l.p.muted, 0.5))
}

/**
 * Everything the pointer does over a list of files, wherever it is on it: picking (with Ctrl
 * and Shift), opening, the menus, the rubber band and carrying things away. With a finger, a
 * tap is a click, holding opens the menu and dragging scrolls.
 */
private fun Modifier.files(desk: Desk, p: Pane, i: Int, band: Band, origin: () -> Offset): Modifier =
    pointerInput(desk, p, i) {
        var lastKey: String? = null
        var lastTime = 0L
        val slop = 5.dp.toPx()

        fun hit(at: Offset) = p.spots.entries.firstOrNull { it.value.isAttached && it.value.boundsInWindow().contains(at) }?.key
        fun entry(k: String) = (desk.sight(p).rows + p.entries + p.kids.values.flatten()).firstOrNull { it.path == k }

        fun click(k: String?, ctrl: Boolean, shift: Boolean, time: Long) {
            if (k == null) {
                if (!ctrl && !shift) p.clear()
                lastKey = null
                return
            }
            val twice = k == lastKey && time - lastTime < 400
            lastKey = if (twice) null else k
            lastTime = time
            val e = entry(k) ?: return
            val columns = p.view == DeskView.COLUMNS
            when {
                ctrl -> p.toggle(k)
                shift -> p.pickTo(k, desk.sight(p).rows.map { it.path }, adding = false)
                // in the columns view folders open to the side with one click
                (twice || desk.settings.desk.singleClick) && !(columns && e.isDir) -> {
                    p.pick(k)
                    desk.open(listOf(e))
                }
                else -> {
                    p.pick(k)
                    if (columns) p.openColumn(k, k.takeIf { e.isDir })
                }
            }
        }

        fun menu(k: String?, at: Offset) {
            if (k != null) {
                if (k !in p.selected) p.pick(k)
                desk.menus.at(at, build = desk.itemMenu(p))
            } else {
                p.clear()
                desk.menus.at(at, build = desk.backMenu(p))
            }
        }

        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type != PointerEventType.Press || e.changes.any { it.isConsumed }) continue
                val c = e.changes[0]
                val start = origin() + c.position
                val mouse = c.type == PointerType.Mouse
                desk.focus(i)
                desk.finder.active = false
                desk.keyboardHome()
                val k = hit(start)
                if (mouse && e.buttons.isSecondaryPressed) {
                    c.consume()
                    menu(k, start)
                    continue
                }
                if (mouse && e.buttons.isTertiaryPressed) {
                    k?.let { entry(it) }?.takeIf { it.isDir }?.let { desk.goNewTab(p.loc.at(it.path)) }
                    continue
                }
                val ctrl = e.keyboardModifiers.isCtrlPressed
                val shift = e.keyboardModifiers.isShiftPressed
                if (!mouse) {
                    // the list scrolls under the finger; what's left is tapping and holding
                    val up = try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) { released(c.id) }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        menu(k, start)
                        released(c.id)
                        continue
                    }
                    if (up != null) {
                        up.consume()
                        click(k, ctrl, shift, up.uptimeMillis)
                    }
                    continue
                }
                var carrying = false
                while (true) {
                    val m = awaitPointerEvent()
                    val now = m.changes.firstOrNull { it.id == c.id } ?: break
                    val at = origin() + now.position
                    if (!now.pressed) {
                        when {
                            // taken away by Android, not let go
                            now.isConsumed -> if (carrying) desk.drag.cancel() else band.undo()
                            carrying -> desk.drag.drop()
                            band.active -> band.end()
                            else -> click(k, ctrl, shift, now.uptimeMillis)
                        }
                        now.consume()
                        break
                    }
                    if (!carrying && !band.active && (at - start).getDistance() > slop && !band.spent) {
                        if (k != null && p.loc != Loc.Computer) {
                            if (k !in p.selected) p.pick(k)
                            carrying = true
                            desk.drag.start(desk.picked(p), p.loc, at)
                        } else if (k == null) band.start(start, if (ctrl || shift) p.selected else emptySet())
                    }
                    if (carrying) desk.drag.move(at, m.keyboardModifiers.isCtrlPressed, m.keyboardModifiers.isShiftPressed, desk.window)
                    else if (band.active) band.move(at)
                    now.consume()
                }
                band.spent = false
            }
        }
    }

/** Waits for the finger to go up where it was; null if it moves away or something else takes it. */
internal suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.released(id: androidx.compose.ui.input.pointer.PointerId): androidx.compose.ui.input.pointer.PointerInputChange? {
    var from: Offset? = null
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return null
        val start = from ?: c.previousPosition.also { from = it }
        if (c.isConsumed || (c.position - start).getDistance() > viewConfiguration.touchSlop) return null
        if (!c.pressed) return c
    }
}
