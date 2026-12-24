package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.FileClass
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Group
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.Labels
import io.github.julssvanderhaack.luna.fs.Mime
import io.github.julssvanderhaack.luna.fs.Renaming
import io.github.julssvanderhaack.luna.fs.SortBy
import io.github.julssvanderhaack.luna.fs.VolumeType
import io.github.julssvanderhaack.luna.fs.grouped
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.theme.compose
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.at
import io.github.julssvanderhaack.luna.ui.formatSize
import io.github.julssvanderhaack.luna.ui.formatWhen
import io.github.julssvanderhaack.luna.ui.plural
import io.github.julssvanderhaack.luna.ui.rememberThumb

/** Brings the current one into sight when it has been asked for ([show] says if it's there), and not again just for coming back. */
@Composable
private fun Revealing(p: Pane, list: Any?, show: suspend () -> Boolean) {
    LaunchedEffect(p.reveal, list) { if (p.reveal != p.revealed && show()) p.revealed = p.reveal }
}

/** What every view needs: the folder, how to show it and what's special about each file in it. */
class Scene(
    val desk: Desk,
    val p: Pane,
    /** It's the pane with the keyboard. */
    val active: Boolean,
    val s: AppSettings,
    val labels: Labels,
    val cut: Set<String>,
    val sizes: Map<String, Long>,
) {
    val local get() = p.loc !is Loc.Remote
}

/** How one thing is: picked, under the pointer, greyed out, about to get what's being carried. */
private class Look1(val picked: Boolean, val hot: Boolean, val dim: Boolean, val target: Boolean, val ring: Boolean)

@Composable
private fun Scene.lookOf(e: FileEntry, taps: MutableInteractionSource): Look1 {
    val hot by taps.collectIsHoveredAsState()
    val picked = e.path in p.selected
    val current = p.current == e.path
    return Look1(
        picked, hot && !desk.drag.active, e.hidden || e.path in cut, e.isDir && desk.drag.isOver(p.loc.at(e.path)),
        // where the arrows are, when it isn't plain to see
        ring = active && current && (p.selected.size > 1 || !picked && p.walking),
    )
}

@Composable
private fun Modifier.back(st: Look1): Modifier {
    val l = look
    return clip(l.shape).background(if (st.picked) l.raised else if (st.hot) l.hoverRow else Color.Transparent)
        .then(if (st.target) Modifier.border(1.5.dp, l.accent, l.shape) else if (st.ring) Modifier.border(1.dp, l.accent.copy(alpha = 0.6f), l.shape) else Modifier)
}

@Composable
private fun Scene.ink(st: Look1): Color = if (st.dim) look.muted else if (st.picked && active) look.accent else look.fg

/** The icon of a drive, if it's one. */
private fun Scene.driveOf(e: FileEntry): Line? = if (p.loc == Loc.Computer) driveIcon(desk.vm.volumes.value.firstOrNull { it.path == e.path }?.type ?: VolumeType.INTERNAL) else null

/** The one of a folder with a name of its own. */
private fun Scene.placeOf(e: FileEntry): Line? = if (e.isDir && p.loc is Loc.Local) knownFolder(e.path) else null

/** Its thumbnail, or its icon. A drive has its own, and so do the folders with a name of their own. */
@Composable
private fun Scene.Art(e: FileEntry, side: Dp, dim: Boolean) {
    val l = look
    driveOf(e)?.let { return LineIcon(it, side, if (dim) l.muted else l.accent) }
    val px = with(LocalDensity.current) { side.roundToPx() }
    val thumb = if (e.isDir) null else rememberThumb(e, px, local)
    if (thumb == null) {
        if (!s.desk.cards) return GlyphIcon(e, side, dim = dim, place = placeOf(e))
        // what goes with the cards: a line icon, of the accent if it's a folder
        val ink = if (e.isDir) l.p.accent else l.p.foregroundDim
        return LineIcon(placeOf(e) ?: Line.of(FileClass.of(e)), side, (if (dim) ink.mix(l.p.background, 0.5) else ink).compose())
    }
    Box(Modifier.size(side), contentAlignment = Alignment.BottomCenter) {
        Image(
            thumb, null, Modifier.fillMaxSize(), alignment = Alignment.BottomCenter, alpha = if (dim) 0.5f else 1f,
            // a tiny picture isn't blown up
            contentScale = if (maxOf(thumb.width, thumb.height) * 2 >= px) ContentScale.Fit else ContentScale.None,
        )
    }
}

/** The name, or the field to change it. */
@Composable
private fun Scene.Rename(e: FileEntry, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    var value by remember(e.path) { mutableStateOf(TextFieldValue(e.name, TextRange(0, if (e.isDir) e.name.length else Renaming.splitExt(e.name).first.length))) }
    var had by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun done() {
        if (p.renaming == e.path) desk.commitRename(e, value.text)
    }
    DeskField(
        value, { value = it },
        modifier.focusRequester(focus).onFocusChanged {
            // leaving it, however it's left, is saying yes: only Esc says no
            if (it.isFocused) had = true else if (had) done()
        }.onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                p.renaming = null
                desk.keyboardHome()
                true
            } else false
        },
        error = Renaming.invalid(value.text.trim()) != null, keyboard = KeyboardOptions(imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { done() }),
    )
}

@Composable
private fun Scene.TagDot(path: String, modifier: Modifier = Modifier, side: Dp = 9.dp) {
    labels.tagOf(path)?.let { Box(modifier.size(side).clip(CircleShape).background(look.tag(it))) }
}

@Composable
private fun Scene.Named(e: FileEntry, st: Look1, modifier: Modifier = Modifier, bold: Boolean = e.isDir) {
    if (p.renaming == e.path) return Rename(e, modifier.fillMaxWidth().padding(end = 4.dp))
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val style = look.text(color = ink(st), bold = bold)
        NameLine(e.name, if (e.isLink) style.copy(fontStyle = FontStyle.Italic) else style, Modifier.weight(1f, fill = false))
        TagDot(e.path, Modifier.padding(start = 0.dp).offset(x = 6.dp))
    }
}

// ---- icons ----

private sealed interface Cell {
    data class Head(val group: Group, val count: Int) : Cell
    data class Item(val e: FileEntry) : Cell
}

@Composable
fun Scene.IconsView() {
    val l = look
    val density = LocalDensity.current
    val media = (p.loc as? Loc.Media)?.category
    val by = if (media?.media == true) s.groupMedia else if (media != null && media == io.github.julssvanderhaack.luna.fs.Category.RECENT) GroupBy.NONE else s.group
    val cells = remember(p.entries, by) {
        if (by == GroupBy.NONE) p.entries.map { Cell.Item(it) }
        else grouped(p.entries, by).flatMap { (g, list) -> listOf(Cell.Head(g, list.size)) + list.map { Cell.Item(it) } }
    }
    val state = p.keep("iconos") { LazyGridState() }
    val px = s.desk.icon.dp
    val style = l.text()
    val line = with(density) { style.lineHeight.toDp() }
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val card = if (!s.desk.cards) null else remember(px, l, density) {
        with(density) {
            val small = l.text(DETAIL)
            // ten of them, not to add up what one is rounded by
            CardSize.of(px.value, l.s, line.value, small.lineHeight.toDp().value, measurer.measure("0000000000", small).multiParagraph.maxIntrinsicWidth.toDp().value / 10)
        }
    }
    val cellW = card?.w?.dp ?: (px * 1.75f + 16.dp)
    val cellH = card?.h?.dp ?: (px + line * 3 + 22.dp)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val across = ((maxWidth - 12.dp) / cellW).toInt().coerceAtLeast(1)
        val page = (maxHeight / cellH).toInt().coerceAtLeast(1)
        val rows = remember(cells) { cells.mapNotNull { (it as? Cell.Item)?.e } }
        SideEffect {
            desk.sights[p.id] = Desk.Sight(rows, across, page, breaks = if (by == GroupBy.NONE) null else groupStarts(cells.map { it is Cell.Head }))
            p.scroll = { state.scrollByNow(it) }
        }
        Revealing(p, cells) {
            val i = cells.indexOfFirst { it is Cell.Item && it.e.path == p.current }
            // with its heading, if it's in the first row under it
            if (i >= 0) state.show((i - 1 downTo maxOf(0, i - across)).firstOrNull { cells[it] is Cell.Head } ?: i, i)
            i >= 0
        }
        LazyVerticalGrid(
            GridCells.FixedSize(cellW), Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            items(cells, key = { if (it is Cell.Item) it.e.path else "·" + (it as Cell.Head).group.order }, span = { if (it is Cell.Head) GridItemSpan(maxLineSpan) else GridItemSpan(1) }, contentType = { it is Cell.Head }) { c ->
                when (c) {
                    is Cell.Head -> Row(Modifier.fillMaxWidth().height(l.em(2.6f)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Say(c.group.label, l.text(bold = true))
                        Say("${c.count}", l.text(0.92f, l.muted), Modifier.padding(start = 8.dp, end = 10.dp))
                        Rule(Modifier.weight(1f))
                    }
                    is Cell.Item -> if (card != null) CardCell(c.e, card) else IconCell(c.e, px, cellW, cellH)
                }
            }
        }
        ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun Scene.IconCell(e: FileEntry, px: Dp, w: Dp, h: Dp) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val st = lookOf(e, taps)
    Box(Modifier.size(w, h).padding(top = 3.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.spot(p.spots, e.path).then(folderZone(e)).hoverable(taps).back(st).padding(start = 5.dp, end = 5.dp, top = 4.dp, bottom = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val tag = labels.tagOf(e.path)?.let(l::tag)
            Box(if (tag == null) Modifier else Modifier.drawWithContent { drawContent(); dot(Rect(Offset.Zero, size), tag, l.surface, 0.18f) }) { Art(e, px, st.dim) }
            Spacer(Modifier.height(5.dp))
            if (p.renaming == e.path) Rename(e, Modifier.width(w - 14.dp))
            else NameBelow(e.name, l.text(color = ink(st)).let { if (e.isLink) it.copy(fontStyle = FontStyle.Italic) else it }, w - 10.dp)
        }
    }
}

/** The letter of the line under the name, next to the name's. */
private const val DETAIL = 0.88f

/** Here it's the drawing that says if it's picked, and not what's behind. */
@Composable
private fun Scene.CardCell(e: FileEntry, z: CardSize) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val st = lookOf(e, taps)
    Box(Modifier.size(z.w.dp, z.h.dp).padding(top = (CardSize.TOP - 4).dp), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.spot(p.spots, e.path).then(folderZone(e)).hoverable(taps).back(Look1(picked = false, hot = false, st.dim, st.target, st.ring))
                .widened(7.dp, (z.w - 6).dp).widthIn(min = z.detail.dp).padding(top = 4.dp, bottom = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(z.artW.dp, z.artH.dp)) { CardArt(e, z, CardState(st.picked, st.hot, st.dim), local, driveOf(e), placeOf(e), labels.tagOf(e.path)?.let(l::tag)) }
            Spacer(Modifier.height(CardSize.GAP.dp))
            if (p.renaming == e.path) return@Column Rename(e, Modifier.width((z.w - 14).dp))
            NameBelow(e.name, l.text(color = ink(st)).let { if (e.isLink) it.copy(fontStyle = FontStyle.Italic) else it }, (z.w - 10).dp, lines = 2, end = true)
            Say(detailOf(e, z.short), l.text(DETAIL, l.muted), Modifier.padding(top = 2.dp).widthIn(max = (z.w - if (z.short) 8 else 14).dp))
        }
    }
}

/** What goes under the name; of a drive, what it has left. */
@Composable
private fun Scene.detailOf(e: FileEntry, short: Boolean): String =
    if (p.loc == Loc.Computer) desk.vm.volumes.value.firstOrNull { it.path == e.path && it.total > 0 }?.let { tr("%1 libres", formatSize(it.free)) }.orEmpty()
    else cardDetail(e, countIn(e), short)

/** With [by] more on each side, as long as it doesn't go over [most]. */
private fun Modifier.widened(by: Dp, most: Dp) = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, maxWidth = most.roundToPx()))
    val w = minOf(p.width + 2 * by.roundToPx(), most.roundToPx())
    layout(w, p.height) { p.place((w - p.width) / 2, 0) }
}

/** A folder takes what's dropped on it. */
@Composable
private fun Scene.folderZone(e: FileEntry): Modifier = if (e.isDir && p.loc != Loc.Bin) Modifier.dropZone("${p.id}:${e.path}", p.loc.at(e.path)) else Modifier

// ---- lists ----

/** The columns that follow the name; how wide they come. */
enum class Col(val usual: Int) { PLACE(220), SIZE(104), TYPE(150), DATE(150) }

/** The ones that fit in [width] leaving 200 for the name: the least useful ones go first. */
fun columnsFor(width: Float, k: Float, place: Boolean, type: Boolean): List<Col> {
    val cols = Col.entries.filter { it != Col.PLACE || place }.filter { it != Col.TYPE || type }.toMutableList()
    for (c in listOf(Col.TYPE, Col.PLACE, Col.DATE, Col.SIZE)) {
        if (width - cols.sumOf { (it.usual * k).toDouble() } >= 200) break
        cols.remove(c)
    }
    return cols
}

@Composable
private fun Scene.rowHeight(icon: Dp) = maxOf(icon + 9.dp, look.em(2.05f))

/** Lista, Lista detallada and Árbol. */
@Composable
fun Scene.ListView() {
    val l = look
    val tree = p.view == DeskView.TREE
    val icon = s.desk.listIcon.dp
    val rowH = rowHeight(icon)
    val k = (l.s / Look.LETTER).coerceIn(0.8f, 2f)
    // what's open in the tree goes under its folder
    val rows = if (!tree) p.entries.map { it to 0 } else buildList {
        fun add(list: List<FileEntry>, depth: Int) {
            for (e in list) {
                add(e to depth)
                if (e.isDir && e.path in p.expanded) p.kids[e.path]?.let { add(it, depth + 1) }
            }
        }
        add(p.entries, 0)
    }
    val state = p.keep("lista") { LazyListState() }
    val largest = if (sizes.isEmpty()) 0 else rows.maxOfOrNull { (e, _) -> if (e.isDir) sizes[e.path] ?: 0 else e.size } ?: 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = columnsFor(maxWidth.value - 8, k, place = p.loc !is Loc.Local && p.loc !is Loc.Remote && p.loc != Loc.Computer, type = p.view == DeskView.DETAILS)
        val page = ((maxHeight - l.em(1.9f)) / rowH).toInt().coerceAtLeast(1)
        SideEffect {
            desk.sights[p.id] = Desk.Sight(rows.map { it.first }, 1, page, depths = if (tree) rows.map { it.second } else null)
            p.scroll = { state.scrollByNow(it) }
        }
        Revealing(p, rows.size) {
            val i = rows.indexOfFirst { it.first.path == p.current }
            if (i >= 0) state.show(i)
            i >= 0
        }
        Column {
            Header(cols, k, tree)
            Rule()
            Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 3.dp, bottom = 8.dp)) {
                    items(rows, key = { it.first.path }) { (e, depth) ->
                        val taps = remember { MutableInteractionSource() }
                        val st = lookOf(e, taps)
                        Row(
                            Modifier.fillMaxWidth().height(rowH).spot(p.spots, e.path).then(folderZone(e)).hoverable(taps).back(st).padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(Modifier.weight(1f).padding(start = 6.dp + 18.dp * depth, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (tree) Chevron(e)
                                Art(e, icon, st.dim)
                                Named(e, st, Modifier.weight(1f).padding(start = 8.dp))
                            }
                            cols.forEach { c -> CellText(c, e, (c.usual * k).dp, largest) }
                        }
                    }
                }
                ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@Composable
private fun Scene.Chevron(e: FileEntry) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    val open = e.path in p.expanded
    Box(
        Modifier.size(18.dp, 24.dp).then(if (e.isDir) Modifier.clickable(taps, null) { p.toggleOpen(e.path) } else Modifier), contentAlignment = Alignment.Center,
    ) { if (e.isDir) LineIcon(if (open) Line.CHEVRON_DOWN else Line.CHEVRON_RIGHT, 9.dp, if (hot) l.fg else l.muted) }
}

@Composable
private fun Scene.Header(cols: List<Col>, k: Float, tree: Boolean) {
    val l = look
    val bin = p.loc == Loc.Bin
    val style = l.text(0.92f, l.muted)
    @Composable
    fun title(text: String, by: SortBy?, modifier: Modifier, right: Boolean = false) {
        val taps = remember { MutableInteractionSource() }
        val hot by taps.collectIsHoveredAsState()
        val on = by != null && s.sort.by == by
        val arrow: @Composable () -> Unit = { if (on) LineIcon(if (s.sort.descending) Line.DOWN else Line.UP, 8.dp, l.muted, Modifier.padding(horizontal = 6.dp)) }
        Row(
            modifier.fillMaxHeight().then(if (by == null) Modifier else Modifier.clickable(taps, null) { desk.vm.setSort(s.sort.copy(by = by, descending = if (on) !s.sort.descending else false)) }),
            horizontalArrangement = if (right) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (right) arrow()
            Say(text, if (on || hot) style.copy(color = l.fg) else style)
            if (!right) arrow()
        }
    }
    Row(Modifier.fillMaxWidth().height(l.em(1.9f)).padding(horizontal = 4.dp)) {
        title(tr("Nombre"), SortBy.NAME, Modifier.weight(1f).padding(start = 10.dp))
        cols.forEach { c ->
            val w = Modifier.width((c.usual * k).dp)
            when (c) {
                Col.PLACE -> title(if (bin) tr("Ubicación original") else tr("Ubicación"), null, w.padding(start = 6.dp))
                Col.SIZE -> title(tr("Tamaño"), SortBy.SIZE, w.padding(end = 14.dp), right = true)
                Col.TYPE -> title(tr("Tipo"), SortBy.TYPE, w.padding(start = 6.dp))
                Col.DATE -> title(if (bin) tr("Eliminado") else tr("Modificado"), SortBy.DATE, w.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun Scene.CellText(c: Col, e: FileEntry, w: Dp, largest: Long) {
    val l = look
    val style = l.text(0.92f, l.muted)
    if (c != Col.SIZE) return Say(
        when (c) {
            Col.PLACE -> (desk.vm.bin[e.path]?.originalPath ?: e.path).substringBeforeLast('/').ifEmpty { "/" }
            Col.TYPE -> if (e.isDir) tr("Carpeta") else Mime.describe(e.name)
            else -> formatWhen(e.modified)
        },
        style, Modifier.width(w).padding(start = 6.dp, end = 8.dp),
    )
    Box(Modifier.width(w).fillMaxHeight().padding(start = 4.dp, end = 14.dp), contentAlignment = Alignment.CenterEnd) {
        val taken = if (e.isDir) sizes[e.path] else null
        val count = if (e.isDir && taken == null) countIn(e) else null
        Say(if (!e.isDir) formatSize(e.size) else taken?.let(::formatSize) ?: count?.let { plural(it, "elemento", "elementos") }.orEmpty(), style)
        if (largest > 0) Box(Modifier.align(Alignment.BottomEnd).padding(bottom = 3.dp).fillMaxWidth().height(2.dp).background(l.border)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(((taken ?: if (e.isDir) 0 else e.size).toFloat() / largest).coerceIn(0f, 1f)).background(l.accent))
        }
    }
}

@Composable
private fun Scene.countIn(e: FileEntry): Int? = rememberCount(e, local && p.loc != Loc.Bin, s.showHidden)

// ---- compact ----

@Composable
fun Scene.CompactView() {
    val l = look
    val icon = s.desk.listIcon.dp
    val rowH = rowHeight(icon)
    val cellW = 260.dp * (l.s / Look.LETTER).coerceIn(1f, 2f)
    val state = p.keep("compacta") { LazyGridState() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val down = ((maxHeight - 16.dp) / rowH).toInt().coerceAtLeast(1)
        SideEffect {
            desk.sights[p.id] = Desk.Sight(p.entries, down, (maxWidth / cellW).toInt().coerceAtLeast(1), sideways = true)
            p.scroll = { state.scrollByNow(it) }
        }
        Revealing(p, p.entries) {
            val i = p.entries.indexOfFirst { it.path == p.current }
            if (i >= 0) state.show(i)
            i >= 0
        }
        LazyHorizontalGrid(
            GridCells.Fixed(down), Modifier.fillMaxWidth().height(rowH * down + 12.dp).wheelSideways { state.dispatchRawDelta(it) }, state, contentPadding = PaddingValues(6.dp),
        ) {
            items(p.entries, key = { it.path }) { e ->
                val taps = remember { MutableInteractionSource() }
                val st = lookOf(e, taps)
                Row(
                    Modifier.width(cellW).padding(end = 4.dp).height(rowH).spot(p.spots, e.path).then(folderZone(e)).hoverable(taps).back(st).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(e, icon, st.dim)
                    Named(e, st, Modifier.weight(1f).padding(start = 8.dp))
                }
            }
        }
    }
}

// ---- columns ----

@Composable
fun Scene.ColumnsView() {
    val l = look
    val icon = s.desk.listIcon.dp
    val rowH = rowHeight(icon)
    val w = 260.dp * (l.s / Look.LETTER).coerceIn(1f, 2f)
    val across = rememberScrollState()
    val levels = listOf(p.entries) + p.columns.map { p.kids[it] }
    LaunchedEffect(p.columns.size) { across.animateScrollTo(across.maxValue) }
    // the arrows go up and down the column of what's picked
    val level = levels.indexOfFirst { list -> list?.any { it.path == p.current } == true }.coerceAtLeast(0)
    SideEffect { desk.sights[p.id] = Desk.Sight(levels[level].orEmpty(), 1, 15, columns = true) }
    Row(Modifier.fillMaxSize().horizontalScroll(across)) {
        levels.forEachIndexed { i, list ->
            key(if (i == 0) p.loc else p.columns[i - 1]) {
                val state = p.keep("columna ${if (i == 0) "" else p.columns[i - 1]}") { LazyListState() }
                val open = p.columns.getOrNull(i)
                Revealing(p, list) {
                    val at = list.orEmpty().indexOfFirst { it.path == p.current }
                    if (at >= 0) state.show(at)
                    at >= 0
                }
                if (i == level) SideEffect { p.scroll = { state.scrollByNow(it) } }
                Box(Modifier.width(w).fillMaxHeight()) {
                    if (i > 0 && list?.isEmpty() == true) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Say(tr("Carpeta vacía"), l.text(color = l.muted)) }
                    LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp)) {
                        items(list.orEmpty(), key = { it.path }) { e ->
                            val taps = remember { MutableInteractionSource() }
                            val st = lookOf(e, taps)
                            Row(
                                Modifier.fillMaxWidth().height(rowH).spot(p.spots, e.path).then(folderZone(e)).hoverable(taps)
                                    .then(if (!st.picked && e.path == open) Modifier.clip(l.shape).background(l.mix(l.p.background, l.p.backgroundLight, 0.75)) else Modifier)
                                    .back(st).padding(start = 6.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Art(e, icon, st.dim)
                                Named(e, st, Modifier.weight(1f).padding(start = 8.dp))
                                if (e.isDir) LineIcon(Line.CHEVRON_RIGHT, 9.dp, l.muted, Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
                    UpRule(Modifier.align(Alignment.CenterEnd))
                }
            }
        }
    }
}
