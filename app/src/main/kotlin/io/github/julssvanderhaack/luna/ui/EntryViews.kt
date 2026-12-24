package io.github.julssvanderhaack.luna.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Group
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.fs.Labels
import io.github.julssvanderhaack.luna.fs.Mime
import io.github.julssvanderhaack.luna.fs.fold
import io.github.julssvanderhaack.luna.fs.grouped
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.IconStyle
import io.github.julssvanderhaack.luna.settings.ViewMode
import io.github.julssvanderhaack.luna.theme.LocalPalette
import io.github.julssvanderhaack.luna.theme.compose
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.breakable
import io.github.julssvanderhaack.luna.ui.desk.cardDetail
import io.github.julssvanderhaack.luna.ui.desk.rememberCount
import io.github.julssvanderhaack.luna.ui.desk.tag
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What every view of a folder needs to know, and what it does with a tap. */
class Showing(
    val selection: Set<String>,
    val labels: Labels,
    /** What folders take up, if that's being shown. */
    val sizes: Map<String, Long>,
    val local: Boolean,
    /** Files from different folders: say which one each is in. */
    val flat: Boolean,
    /** Hidden files count too. */
    val hidden: Boolean,
    /** To bring into view; [onRevealed] when it's done. */
    val reveal: String?,
    val onClick: (FileEntry) -> Unit,
    val onLongClick: (FileEntry) -> Unit,
    val onMenu: (FileEntry) -> Unit,
    val onRevealed: () -> Unit,
)

/** A list with its headings in it. */
private sealed interface Row {
    data class Head(val group: Group, val count: Int) : Row
    data class Item(val e: FileEntry) : Row
}

private fun rows(entries: List<FileEntry>, by: GroupBy): List<Row> =
    if (by == GroupBy.NONE) entries.map { Row.Item(it) }
    else grouped(entries, by).flatMap { (g, list) -> listOf(Row.Head(g, list.size)) + list.map { Row.Item(it) } }

private val Row.key get() = when (this) {
    is Row.Head -> "head:${group.order}"
    is Row.Item -> e.path
}

@Composable
private fun Heading(h: Row.Head) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(h.group.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Text("${h.count}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Its star and its colour, if it has them. */
@Composable
private fun Marks(labels: Labels, path: String, colour: Boolean = true) {
    val p = LocalPalette.current
    if (colour) labels.tagOf(path)?.let { Box(Modifier.padding(start = 6.dp).size(9.dp).clip(CircleShape).background(p.tag(it))) }
    if (labels.isStarred(path)) Icon(Icons.Rounded.Star, tr("Destacado"), tint = p.yellow.compose(), modifier = Modifier.padding(start = 6.dp).size(15.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(e: FileEntry, s: Showing, view: ViewMode, largest: Long, indent: Int = 0, lead: (@Composable () -> Unit)? = null) {
    val haptic = LocalHapticFeedback.current
    val compact = view == ViewMode.COMPACT
    val sel = e.path in s.selection
    val taken = if (e.isDir) s.sizes[e.path] else null
    Row(
        Modifier.fillMaxWidth()
            .background(if (sel) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(
                onClick = { s.onClick(e) },
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); s.onLongClick(e) },
            )
            .padding(start = (if (lead != null) 4 else 16).dp + (20 * indent).dp, top = if (compact) 2.dp else 8.dp, bottom = if (compact) 2.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead?.invoke()
        Box {
            FileIcon(e, if (compact) 28.dp else if (view == ViewMode.DETAILS) 40.dp else 46.dp, s.local, corner = if (compact) 6.dp else 10.dp)
            if (sel) SelectedBadge(Modifier.align(Alignment.BottomEnd).size(if (compact) 14.dp else 20.dp))
        }
        Column(Modifier.weight(1f).padding(start = if (compact) 12.dp else 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    e.name, style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Marks(s.labels, e.path)
            }
            if (!compact) {
                val parts = buildList {
                    if (view == ViewMode.DETAILS) add(if (e.isDir) tr("Carpeta") else Mime.describe(e.name))
                    if (!e.isDir) add(formatSize(e.size)) else if (taken != null) add(formatSize(taken))
                    add(if (view == ViewMode.DETAILS) formatFullDate(e.modified) else formatDate(e.modified))
                    if (s.flat) add(e.parent.substringAfterLast('/'))
                }.filter { it.isNotEmpty() }
                Text(
                    parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (view == ViewMode.DETAILS) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
                if (s.sizes.isNotEmpty() && largest > 0) SizeBar((taken ?: if (e.isDir) 0 else e.size).toFloat() / largest, e)
            }
        }
        if (compact) Text(
            if (e.isDir) taken?.let(::formatSize).orEmpty() else formatSize(e.size), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp),
        )
        IconButton(onClick = { s.onMenu(e) }, modifier = if (compact) Modifier.size(36.dp) else Modifier) {
            Icon(Icons.Rounded.MoreVert, tr("Opciones de %1", e.name), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = if (compact) Modifier.size(18.dp) else Modifier)
        }
    }
}

/** What it takes up next to the biggest thing in the folder. */
@Composable
private fun SizeBar(share: Float, e: FileEntry) {
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(e.kind.color()))
    }
}

@Composable
fun EntryList(entries: List<FileEntry>, by: GroupBy, s: Showing, view: ViewMode) {
    val state = rememberLazyListState()
    val rows = remember(entries, by) { rows(entries, by) }
    val largest = remember(entries, s.sizes) { if (s.sizes.isEmpty()) 0 else entries.maxOfOrNull { if (it.isDir) s.sizes[it.path] ?: 0 else it.size } ?: 0 }
    LaunchedEffect(s.reveal, rows) {
        if (s.reveal == null) return@LaunchedEffect
        val i = rows.indexOfFirst { it.key == s.reveal }
        if (i >= 0) {
            state.scrollToItem(maxOf(0, i - 2))
            s.onRevealed()
        }
    }
    Box {
        LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = 96.dp)) {
            items(rows, key = { it.key }, contentType = { it is Row.Head }) { r ->
                when (r) {
                    is Row.Head -> Heading(r)
                    is Row.Item -> EntryRow(r.e, s, view, largest)
                }
            }
        }
        val first by remember { derivedStateOf { state.firstVisibleItemIndex } }
        FastScroll(rows.size, first, state.layoutInfo.visibleItemsInfo.size, state.isScrollInProgress, { state.scrollToItem(it) }, { hint(rows, it, by) }, Modifier.align(Alignment.TopEnd))
    }
}

/** What the fast scroller says about the row it's on: its heading, or the first letter. */
private fun hint(rows: List<Row>, i: Int, by: GroupBy): String {
    if (by != GroupBy.NONE) return (rows.subList(0, (i + 1).coerceAtMost(rows.size)).lastOrNull { it is Row.Head } as? Row.Head)?.group?.label.orEmpty()
    return (rows.getOrNull(i) as? Row.Item)?.e?.name?.let(::fold)?.take(1)?.uppercase().orEmpty()
}

/**
 * Desktop Luna's tree view: folders open in place with their chevron, as
 * deep as you like; a tap on the name still enters the folder.
 */
@Composable
fun EntryTree(vm: MainViewModel, loc: Loc, settings: AppSettings, entries: List<FileEntry>, s: Showing, kids: MutableMap<String, List<FileEntry>>) {
    val expanded = remember(loc) { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    val tick by vm.tick.collectAsStateWithLifecycle()
    // reload what's open after a change
    LaunchedEffect(tick, settings.showHidden, settings.sort) {
        for (p in expanded.filterValues { it }.keys) kids[p] = runCatching { vm.list(loc.at(p), settings) }.getOrDefault(emptyList())
    }
    val rows = remember(entries, expanded.toMap(), kids.toMap()) {
        buildList {
            fun add(list: List<FileEntry>, depth: Int) {
                for (e in list) {
                    add(e to depth)
                    if (e.isDir && expanded[e.path] == true) kids[e.path]?.let { add(it, depth + 1) }
                }
            }
            add(entries, 0)
        }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.first.path }) { (e, depth) ->
            EntryRow(
                e, s, ViewMode.COMPACT, 0, indent = depth,
                lead = {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                        if (e.isDir) {
                            val open = expanded[e.path] == true
                            IconButton(onClick = {
                                if (open) expanded[e.path] = false
                                else {
                                    expanded[e.path] = true
                                    if (kids[e.path] == null) scope.launch {
                                        kids[e.path] = runCatching { vm.list(loc.at(e.path), settings) }.getOrElse { emptyList() }
                                    }
                                }
                            }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight, if (open) tr("Plegar") else tr("Desplegar"),
                                    modifier = Modifier.rotate(if (open) 90f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EntryGrid(entries: List<FileEntry>, by: GroupBy, s: Showing, showNames: Boolean) {
    val haptic = LocalHapticFeedback.current
    val state = rememberLazyGridState()
    val rows = remember(entries, by) { rows(entries, by) }
    LaunchedEffect(s.reveal, rows) {
        if (s.reveal == null) return@LaunchedEffect
        val i = rows.indexOfFirst { it.key == s.reveal }
        if (i >= 0) {
            state.scrollToItem(i)
            s.onRevealed()
        }
    }
    val cell = if (showNames) 104.dp else 96.dp
    val gap = if (showNames) 8.dp else 3.dp
    BoxWithConstraints {
        // what each one has for its drawing and its name
        val w: Dp = (maxWidth - 16.dp + gap).let { it / (it / (cell + gap)).toInt().coerceAtLeast(1) - gap } - 8.dp
        val cards = showNames && LocalIcons.current == IconStyle.CARDS
        val letters = MaterialTheme.typography.bodySmall
        val measurer = rememberTextMeasurer(cacheSize = 16)
        val room = with(LocalDensity.current) { w.toPx() }
        val look = phoneLook()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(cell), state = state,
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(rows, key = { it.key }, contentType = { it is Row.Head }, span = { if (it is Row.Head) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { r ->
                if (r is Row.Head) return@items Heading(r)
                val e = (r as Row.Item).e
                val sel = e.path in s.selection
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp))
                        // of a card, it's the drawing that says it
                        .background(if (sel && !cards) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .combinedClickable(
                            onClick = { s.onClick(e) },
                            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); s.onLongClick(e) },
                        )
                        .padding(if (showNames) 4.dp else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (cards) Box {
                        CardIcon(e, w, s.local, look, sel, s.labels.tagOf(e.path))
                        Row(Modifier.align(Alignment.BottomEnd).padding(4.dp)) { Marks(s.labels, e.path, colour = false) }
                    } else Box {
                        // decoded at about the cell's width (3–4 columns on a phone), not more
                        FileIcon(e, if (showNames) 128.dp else 112.dp, s.local, square = true, corner = if (showNames) 10.dp else 4.dp)
                        if (e.kind == Kind.VIDEO) Icon(
                            Icons.Rounded.PlayCircle, null, tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.align(Alignment.Center).size(30.dp),
                        )
                        if (sel) SelectedBadge(Modifier.align(Alignment.TopEnd).padding(4.dp))
                        Row(Modifier.align(Alignment.BottomEnd).padding(4.dp), verticalAlignment = Alignment.CenterVertically) { Marks(s.labels, e.path) }
                    }
                    if (showNames) Text(
                        remember(e.name, letters, room) { breakable(e.name) { it.length <= 8 || measurer.measure(it, letters, softWrap = false, maxLines = 1).size.width <= room } },
                        style = letters, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp),
                    )
                    if (cards) Text(
                        s.sizes[e.path]?.let(::formatSize) ?: cardDetail(e, rememberCount(e, s.local, s.hidden), short = true),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
        }
        val first by remember { derivedStateOf { state.firstVisibleItemIndex } }
        FastScroll(rows.size, first, state.layoutInfo.visibleItemsInfo.size, state.isScrollInProgress, { state.scrollToItem(it) }, { hint(rows, it, by) }, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun SelectedBadge(modifier: Modifier) {
    Icon(
        Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp).then(modifier).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
    )
}

/**
 * A handle at the side of long lists to go through them in one drag, saying where you are.
 * It shows up while the list moves and goes away a moment later.
 */
@Composable
private fun FastScroll(count: Int, first: Int, inSight: Int, moving: Boolean, to: suspend (Int) -> Unit, hint: (Int) -> String, modifier: Modifier) {
    // less than a few screens doesn't need it
    if (count < 60 || count < inSight * 4) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var height by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf<Float?>(null) }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(moving, held != null) {
        if (moving || held != null) show = true
        else {
            delay(1_200)
            show = false
        }
    }
    val handle = 48.dp
    Box(modifier.padding(top = 4.dp, bottom = 100.dp).fillMaxHeight().width(200.dp).onSizeChanged { height = it.height }, contentAlignment = Alignment.TopEnd) {
        if (!show || height == 0) return@Box
        val room = (height - with(density) { handle.toPx() }).coerceAtLeast(1f)
        val last = (count - inSight).coerceAtLeast(1)
        val y = held ?: (room * first / last).coerceIn(0f, room)
        val drag = rememberDraggableState { d ->
            val now = ((held ?: y) + d).coerceIn(0f, room)
            held = now
            scope.launch { to((now / room * last).roundToInt().coerceIn(0, count - 1)) }
        }
        Row(Modifier.offset { IntOffset(0, y.roundToInt()) }, verticalAlignment = Alignment.CenterVertically) {
            val text = if (held != null) hint(first) else ""
            if (text.isNotEmpty()) Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp)) {
                Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 3.dp,
                modifier = Modifier.height(handle).width(30.dp).draggable(drag, Orientation.Vertical, onDragStarted = { held = y }, onDragStopped = { held = null }),
            ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.UnfoldMore, tr("Desplazamiento rápido"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) } }
        }
    }
}
