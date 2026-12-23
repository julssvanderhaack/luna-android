package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import io.github.julssvanderhaack.luna.fs.Age
import io.github.julssvanderhaack.luna.fs.Family
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Hit
import io.github.julssvanderhaack.luna.fs.LineHit
import io.github.julssvanderhaack.luna.fs.SearchFilter
import io.github.julssvanderhaack.luna.fs.SearchHow
import io.github.julssvanderhaack.luna.fs.SizeRange
import io.github.julssvanderhaack.luna.fs.TextPattern
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.at
import io.github.julssvanderhaack.luna.ui.homeDir
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.path
import io.github.julssvanderhaack.luna.ui.plural
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the «Buscar» panel looks for, how, and what has turned up. It goes on when the panel is put away. */
@Stable
class Finder(private val desk: Desk) {
    var query by mutableStateOf(TextFieldValue())
    var how by mutableStateOf(SearchHow())
        private set
    var filter by mutableStateOf(SearchFilter())
        private set

    /** Where it's looked for, fixed with the first search: showing something found, in its folder, doesn't change it. */
    var fixed by mutableStateOf<Loc?>(null)
        private set
    val here: Loc get() = desk.pane.loc.takeIf { it.isFolder && it.path.isNotEmpty() } ?: Loc.Local(homeDir)
    val root: Loc get() = fixed ?: here

    var hits by mutableStateOf(emptyList<Hit>())
        private set
    var running by mutableStateOf(false)
        private set
    var full by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Files whose lines are put away. */
    var folded by mutableStateOf(emptySet<String>())

    var selected by mutableStateOf(emptySet<String>())
        private set
    var current by mutableStateOf<String?>(null)
        private set
    private var anchor: String? = null

    /** The arrows and the rest are for what's been found, not for the folder. */
    var active by mutableStateOf(false)

    /** Bumped to put the keyboard in the field, and to bring the current one into sight. */
    var focus by mutableIntStateOf(0)
    var reveal by mutableIntStateOf(0)

    private var job: Job? = null

    fun type(v: TextFieldValue) {
        val changed = v.text.trim() != query.text.trim()
        query = v
        if (changed) if (v.text.trim().length >= 2) start(350) else clear()
    }

    fun set(h: SearchHow) {
        how = h
        start()
    }

    fun set(f: SearchFilter) {
        filter = f
        start()
    }

    fun search(from: Loc) {
        fixed = from
        start()
    }

    private fun clear() {
        job?.cancel()
        running = false
        hits = emptyList()
        error = null
        fixed = null
    }

    /** Looks for it from the beginning, in [wait] milliseconds if nothing else is typed. */
    fun start(wait: Long = 0) {
        job?.cancel()
        val text = query.text
        if (text.isBlank() && !filter.narrows) return clear()
        val pattern = runCatching { TextPattern(text, how) }.getOrElse {
            running = false
            error = tr("La expresión regular no es válida")
            return
        }
        error = null
        val from = root
        running = true
        job = desk.vm.viewModelScope.launch {
            delay(wait)
            fixed = from
            hits = emptyList()
            folded = emptySet()
            pick(emptySet(), null)
            full = false
            try {
                full = desk.vm.look(from, pattern, desk.settings.showHidden, filter, how.subfolders, lines = 200) { hits = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            }
            running = false
        }
    }

    // ---- what's picked among it ----

    fun entries() = hits.map { it.entry }
    fun picked() = entries().filter { it.path in selected }

    fun pick(paths: Set<String>, now: String?) {
        selected = paths
        current = now
        anchor = now
    }

    fun toggle(path: String) = pick(if (path in selected) selected - path else selected + path, path)

    fun pickTo(path: String) {
        val all = hits.map { it.entry.path }
        val a = all.indexOf(anchor ?: path).coerceAtLeast(0)
        val b = all.indexOf(path)
        if (b < 0) return
        selected = all.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
        if (anchor == null) anchor = path
        current = path
    }

    fun step(d: Int, extend: Boolean) {
        if (hits.isEmpty()) return
        val at = hits.indexOfFirst { it.entry.path == current }
        val to = hits[(if (at < 0) 0 else at + d).coerceIn(hits.indices)].entry.path
        if (extend) pickTo(to) else pick(setOf(to), to)
        reveal++
    }

    fun fold(path: String, on: Boolean = path !in folded) {
        folded = if (on) folded + path else folded - path
    }

    /** What was found has been moved or thrown away: it isn't there any more. */
    fun forget(gone: Set<String>) {
        if (hits.any { it.entry.path in gone }) hits = hits.filter { it.entry.path !in gone }
    }

    fun count(): String {
        if (query.text.isBlank() && !filter.narrows) return ""
        if (hits.isEmpty()) return if (running) tr("Buscando…") else tr("Sin resultados")
        val n = if (filter.contents) hits.sumOf { it.lines.size } else hits.size
        var t = plural(n, "resultado", "resultados")
        if (filter.contents) t = tr("%1 en %2", t, plural(hits.size, "archivo", "archivos"))
        return if (full) tr("%1 (y más)", t) else t
    }
}

private class Row(val hit: Hit, val line: LineHit?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinderPanel(desk: Desk, f: Finder) {
    val l = look
    val focus = remember { FocusRequester() }
    LaunchedEffect(f.focus) {
        if (f.focus > 0) {
            focus.requestFocus()
            f.query = f.query.copy(selection = TextRange(0, f.query.text.length))
        }
    }
    val inside = f.filter.contents
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(false to tr("Archivos"), true to tr("Contenido")).forEach { (v, name) ->
                    FillButton(
                        name,
                        {
                            if (inside != v) f.set(f.filter.copy(contents = v))
                            // and back to typing what to look for
                            f.focus++
                        },
                        Modifier.weight(1f).height(l.em(2.1f)), on = inside == v, enabled = !v || f.root !is Loc.Remote, tight = true,
                    )
                }
            }
            DeskField(
                f.query, f::type, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp).focusRequester(focus), hint = if (inside) tr("Texto dentro de los archivos") else tr("Nombre de archivo"),
                tall = l.em(2.6f), keyboard = KeyboardOptions(imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { f.start() }),
            )
            val h = f.how
            DeskCheck(tr("Incluir subcarpetas"), h.subfolders, { f.set(h.copy(subfolders = it)) }, Modifier.height(l.em(2f)))
            DeskCheck(tr("Ignorar mayúsculas"), h.ignoreCase, { f.set(h.copy(ignoreCase = it)) }, Modifier.height(l.em(2f)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DeskCheck(tr("Palabra completa"), h.wholeWord, { f.set(h.copy(wholeWord = it)) }, Modifier.height(l.em(2f)))
                DeskCheck(tr("Expresión regular"), h.regex, { f.set(h.copy(regex = it)) }, Modifier.height(l.em(2f)))
            }
            Filters(desk, f)
            // it has its place always: if it turned up when something found is clicked, the list would move under the mouse
            if (f.fixed != null) Box(Modifier.padding(top = 6.dp).height(l.em(1.4f))) {
                val now = f.here
                if (now.key != f.fixed?.key) Hint(now.path) { DeskLink(tr("Buscar en la carpeta actual"), { f.search(now) }) }
            }
            Row(Modifier.fillMaxWidth().height(l.em(1.9f)), verticalAlignment = Alignment.CenterVertically) {
                Say(f.error ?: f.count(), l.text(color = if (f.error != null) l.red else l.muted), Modifier.weight(1f).padding(start = 2.dp))
                if (f.running) CircularProgressIndicator(Modifier.size(l.em(1.1f)), l.muted, 1.5.dp)
                if (inside && f.hits.isNotEmpty()) {
                    val all = f.hits.all { it.entry.path in f.folded }
                    FlatButton(if (all) Line.CHEVRON_RIGHT else Line.CHEVRON_DOWN, if (all) tr("Desplegar todo") else tr("Plegar todo"), { f.folded = if (all) emptySet() else f.hits.mapTo(HashSet()) { it.entry.path } }, Modifier.padding(start = 6.dp), size = 22.dp, side = 9.dp)
                }
            }
        }
        val rows = remember(f.hits, f.folded, inside) { f.hits.flatMap { h -> listOf(Row(h, null)) + if (inside && h.entry.path !in f.folded) h.lines.map { Row(h, it) } else emptyList() } }
        val state = rememberLazyListState()
        LaunchedEffect(f.reveal) {
            val i = rows.indexOfFirst { it.line == null && it.hit.entry.path == f.current }
            if (i >= 0) state.show(i)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), state) { items(rows, key = { it.hit.entry.path + ":" + (it.line?.line ?: "") }) { FoundRow(desk, f, it) } }
            ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
        }
    }
}

/** «Filtros: esta semana · más de 1 GB», and the menu to choose them. */
@Composable
private fun Filters(desk: Desk, f: Finder) {
    val l = look
    var at by remember { mutableStateOf(Rect.Zero) }
    val v = f.filter
    val on = listOfNotNull(v.family.label.takeIf { v.family != Family.ANY }, v.age.label.takeIf { v.age != Age.ANY }, v.size.label.takeIf { v.size != SizeRange.ANY })
    FillButton(
        if (on.isEmpty()) tr("Filtros") else tr("Filtros: %1", on.joinToString(" · ")),
        {
            desk.menus.under(at) {
                sub(tr("Tipo")) { Family.entries.forEach { o -> pick(o.label, v.family == o) { f.set(v.copy(family = o)) } } }
                sub(tr("Modificado")) { Age.entries.forEach { o -> pick(o.label, v.age == o) { f.set(v.copy(age = o)) } } }
                sub(tr("Tamaño")) { SizeRange.entries.forEach { o -> pick(o.label, v.size == o) { f.set(v.copy(size = o)) } } }
                if (on.isNotEmpty()) {
                    sep()
                    item(tr("Quitar los filtros")) { f.set(SearchFilter(contents = v.contents)) }
                }
            }
        },
        Modifier.fillMaxWidth().padding(top = 4.dp).height(l.em(2.2f)).onGloballyPositioned { at = it.boundsInWindow() }, on = on.isNotEmpty(),
    )
}

/** A file, with where it is; or one of its lines, with what was looked for marked. */
@Composable
private fun FoundRow(desk: Desk, f: Finder, r: Row) {
    val l = look
    val e = r.hit.entry
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    val picked = e.path in f.selected
    val inside = f.filter.contents
    Row(
        Modifier.fillMaxWidth().height(l.em(1.95f)).clip(l.shape).background(if (picked) l.raised else if (hot) l.mix(l.p.backgroundDark, l.p.backgroundLight, 0.7) else Color.Transparent)
            .then(if (r.line == null && f.active && f.selected.size > 1 && f.current == e.path) Modifier.border(1.dp, l.accent.copy(alpha = 0.6f), l.shape) else Modifier)
            .clickable(taps, null, enabled = false) {}.found(desk, f, e, header = r.line == null),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (r.line != null) {
            val mono = l.mono(0.93f)
            Say("${r.line.line}", mono.copy(color = l.muted, textAlign = androidx.compose.ui.text.style.TextAlign.End), Modifier.width(l.em(3f)))
            androidx.compose.foundation.text.BasicText(r.line.shown(l), Modifier.padding(start = 8.dp), mono, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false)
            return@Row
        }
        val ink = if (picked && f.active) l.accent else if (inside) l.blue else l.fg
        if (inside) LineIcon(if (e.path in f.folded) Line.CHEVRON_RIGHT else Line.CHEVRON_DOWN, 8.dp, l.muted, Modifier.padding(start = 4.dp, end = 6.dp))
        else GlyphIcon(e, l.em(1.1f), Modifier.padding(start = 6.dp, end = 8.dp))
        Say(e.name, l.text(color = ink, bold = true), Modifier.weight(1f, fill = false))
        val folder = e.parent.removePrefix(f.root.path.trimEnd('/')).trim('/')
        if (folder.isNotEmpty()) Say(folder, l.text(0.92f, l.muted), Modifier.weight(1f, fill = false).padding(start = 8.dp))
        Spacer(Modifier.weight(0.001f))
        if (inside) Say("${r.hit.lines.size}", l.text(0.9f, l.muted), Modifier.padding(start = 12.dp, end = 6.dp))
    }
}

/** The line with what was found in it marked, starting a little before if it's far along. */
private fun LineHit.shown(l: Look): AnnotatedString = buildAnnotatedString {
    val first = ranges.firstOrNull()?.first ?: 0
    val cut = if (first > 24) first - 6 else 0
    if (cut > 0) append('…')
    val from = length - cut
    append(text, cut, text.length)
    ranges.filter { it.first >= cut && it.last < text.length }.forEach { addStyle(SpanStyle(background = l.yellow.copy(alpha = 0.35f)), from + it.first, from + it.last + 1) }
}

/** What the mouse does to something found: picking it takes you to its folder, or folds its lines. */
@Composable
private fun Modifier.found(desk: Desk, f: Finder, e: FileEntry, header: Boolean): Modifier {
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { here[0] = it }.pointerInput(e.path, header, f.filter.contents) {
        var last = 0L
        awaitPointerEventScope {
            while (true) {
                val p = awaitPointerEvent()
                if (p.type != PointerEventType.Press) continue
                val c = p.changes[0]
                val origin = here[0]?.takeIf { it.isAttached }?.positionInWindow() ?: continue
                val mouse = c.type == PointerType.Mouse
                desk.keyboardHome()
                f.active = true
                fun menu() {
                    if (e.path !in f.selected) f.pick(setOf(e.path), e.path)
                    desk.menus.at(origin + c.position, build = desk.foundMenu(f))
                }
                if (mouse && p.buttons.isSecondaryPressed) {
                    c.consume()
                    menu()
                    continue
                }
                val ctrl = p.keyboardModifiers.isCtrlPressed
                val shift = p.keyboardModifiers.isShiftPressed
                fun click(time: Long) {
                    val twice = time - last < 400
                    last = if (twice) 0 else time
                    when {
                        twice -> desk.open(listOf(e), where = f.root, among = f.entries())
                        shift -> f.pickTo(e.path)
                        ctrl -> f.toggle(e.path)
                        else -> {
                            f.pick(setOf(e.path), e.path)
                            if (header && f.filter.contents) f.fold(e.path) else desk.vm.reveal(f.root, e.path)
                        }
                    }
                }
                if (!mouse) {
                    try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) { released(c.id) }?.let { click(it.uptimeMillis) }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        menu()
                        released(c.id)
                    }
                    continue
                }
                var carrying = false
                while (true) {
                    val m = awaitPointerEvent()
                    val now = m.changes.firstOrNull { it.id == c.id } ?: break
                    val at = origin + now.position
                    if (!now.pressed) {
                        if (carrying) desk.drag.drop() else if (!now.isConsumed) click(now.uptimeMillis)
                        now.consume()
                        break
                    }
                    if (!carrying && (now.position - c.position).getDistance() > 5.dp.toPx()) {
                        carrying = true
                        if (e.path !in f.selected) f.pick(setOf(e.path), e.path)
                        desk.drag.start(f.picked(), f.root, at)
                    }
                    if (carrying) desk.drag.move(at, m.keyboardModifiers.isCtrlPressed, m.keyboardModifiers.isShiftPressed, desk.window)
                    now.consume()
                }
            }
        }
    }
}

/** What can be done with what's been found. */
private fun Desk.foundMenu(f: Finder): MenuBuilder.() -> Unit = { filesMenu(f.picked(), f.root, found = true) }
