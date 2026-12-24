package io.github.julssvanderhaack.luna.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.Operation
import io.github.julssvanderhaack.luna.fs.Compare
import io.github.julssvanderhaack.luna.fs.Duplicates
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.reason
import io.github.julssvanderhaack.luna.keys
import io.github.julssvanderhaack.luna.theme.LocalPalette
import io.github.julssvanderhaack.luna.theme.compose
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.LocalLook
import io.github.julssvanderhaack.luna.ui.desk.SHORTCUT_LIST
import io.github.julssvanderhaack.luna.ui.desk.Tick
import io.github.julssvanderhaack.luna.ui.desk.mono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Box(on: Boolean, onChange: () -> Unit) {
    if (LocalLook.current != null) Tick(on, Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onChange)) else Checkbox(on, { onChange() })
}

/** What's going on, with a wheel while it is. */
@Composable
private fun Status(busy: Boolean, text: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (busy) CircularProgressIndicator(Modifier.padding(end = 10.dp).size(16.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Foot(content: @Composable () -> Unit) {
    val desk = LocalLook.current != null
    FlowRow(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).then(if (desk) Modifier.padding(top = 14.dp) else Modifier.navigationBarsPadding().padding(16.dp, 8.dp)),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

/** Desktop Luna's «Buscar duplicados»: groups of equal files, with every copy but the oldest ticked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DuplicatesScreen(vm: MainViewModel, roots: List<String>) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var hidden by remember { mutableStateOf(settings.showHidden) }
    var min by remember { mutableStateOf(1024L) }
    var attempt by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf(emptyList<Duplicates.Group>()) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    val gone by vm.tick.collectAsStateWithLifecycle()
    LaunchedEffect(attempt, hidden, min) {
        searching = true
        groups = emptyList()
        picked = emptySet()
        status = tr("Buscando…")
        try {
            val found = withContext(Dispatchers.IO) {
                Duplicates.find(roots, Duplicates.Options(hidden, min)) { s ->
                    status = when (s) {
                        is Duplicates.Step.Seen -> tr("Mirando… %1", plural(s.files, "archivo", "archivos"))
                        is Duplicates.Step.Reading -> tr("Comparando %1 de %2…", s.done, s.total)
                    }
                }
            }
            groups = found
            picked = found.flatMap { g -> g.files.drop(1).map { it.path } }.toSet()
            status = if (found.isEmpty()) tr("No hay archivos repetidos.")
            else tr("%1 y %2 de más", plural(found.size, "grupo de archivos iguales", "grupos de archivos iguales"), formatSize(found.sumOf { it.waste }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = tr("No se ha podido buscar: %1", reason(e))
        }
        searching = false
    }
    // what has been thrown away since, here or elsewhere, leaves the list
    LaunchedEffect(gone) {
        if (groups.isEmpty()) return@LaunchedEffect
        val left = withContext(Dispatchers.IO) { groups.map { g -> g.copy(files = g.files.filter { java.io.File(it.path).exists() }) }.filter { it.files.size > 1 } }
        groups = left
        picked = picked intersect left.flatMap { g -> g.files.map { it.path } }.toSet()
    }
    // a group with every copy ticked would lose the file altogether
    val whole = remember(groups, picked) { groups.any { g -> g.files.all { it.path in picked } } }
    val bytes = remember(groups, picked) { groups.sumOf { g -> g.size * g.files.count { it.path in picked } } }
    val desk = LocalLook.current != null
    val marks = @Composable {
        DialogButton(tr("Marcar todos menos el más antiguo"), enabled = groups.isNotEmpty(), main = false) { picked = groups.flatMap { g -> g.files.drop(1).map { it.path } }.toSet() }
        DialogButton(tr("No marcar ninguno"), enabled = picked.isNotEmpty(), main = false) { picked = emptySet() }
    }
    BackScaffold(
        tr("Archivos duplicados"), vm::back, subtitle = roots.joinToString(" · "),
        bottomBar = {
            Foot {
                if (desk) marks()
                LunaButton(
                    if (picked.isEmpty()) tr("Mover a la papelera") else tr("Mover %1 a la papelera (%2)", picked.size, formatSize(bytes)), enabled = picked.isNotEmpty() && !whole,
                ) { vm.delete(Loc.Local("/"), groups.flatMap { it.files }.filter { it.path in picked }) }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = if (desk) 0.dp else 16.dp, end = if (desk) 10.dp else 16.dp, bottom = 72.dp)) {
            item {
                CheckLine(tr("Incluir archivos ocultos"), hidden) { hidden = it }
                Text(tr("Tamaño mínimo"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                OptionChips(listOf(1L to tr("Cualquiera"), 1024L to "1 kB", 100_000L to "100 kB", 1_000_000L to "1 MB", 10_000_000L to "10 MB"), min) { min = it }
                Status(searching, status)
                if (!searching && groups.isEmpty()) DialogButton(tr("Buscar de nuevo")) { attempt++ }
                if (!desk && groups.isNotEmpty()) FlowRow(Modifier.offset(x = (-12).dp)) { marks() }
                if (whole) Text(tr("Deja al menos una copia de cada grupo sin marcar"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            groups.forEach { g ->
                item(key = "g:" + g.files[0].path) {
                    Text(
                        tr("%1 iguales · %2 cada uno", g.files.size, formatSize(g.size)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
                    )
                }
                items(g.files, key = { it.path }) { e -> CopyRow(vm, e, roots, e.path in picked) { picked = if (e.path in picked) picked - e.path else picked + e.path } }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CopyRow(vm: MainViewModel, e: FileEntry, roots: List<String>, on: Boolean, onToggle: () -> Unit) {
    val rel = roots.firstNotNullOfOrNull { r -> e.path.takeIf { it.startsWith(r.trimEnd('/') + "/") }?.removePrefix(r.trimEnd('/') + "/") } ?: e.path
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = onToggle, onLongClick = { vm.reveal(Loc.Local(e.parent), e.path) }).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(on, onToggle)
        FileIcon(e, 36.dp, local = true, modifier = Modifier.padding(start = 4.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(rel, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(formatWhen(e.modified), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DialogButton(tr("Ver"), main = false) { vm.reveal(Loc.Local(e.parent), e.path) }
    }
}

/** Desktop Luna's «Comparar carpetas»: what each side lacks and what's newer, and copying it across. Here a side can be on a server too. */
@Composable
fun CompareScreen(vm: MainViewModel, r: Route.Compare) {
    if (r.b == null) {
        FolderPickerDialog(vm, tr("Comparar «%1» con…", Paths.name(r.a.path)), tr("Comparar con esta"), start = null, onDismiss = vm::back) { vm.replaceTop(Route.Compare(r.a, it)) }
        return
    }
    val settings by vm.settings.collectAsStateWithLifecycle()
    var hidden by remember { mutableStateOf(settings.showHidden) }
    var contents by remember { mutableStateOf(false) }
    var showSame by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var items by remember { mutableStateOf(emptyList<Compare.Item>()) }
    var off by remember { mutableStateOf(emptySet<String>()) }
    var a by remember { mutableStateOf(r.a) }
    var b by remember { mutableStateOf(r.b) }
    LaunchedEffect(attempt, hidden, contents) {
        busy = true
        items = emptyList()
        off = emptySet()
        status = tr("Comparando…")
        try {
            a = vm.resolve(a)
            b = vm.resolve(b)
            if (a == b) throw IllegalArgumentException(tr("Es la misma carpeta"))
            items = vm.compare(a, b, hidden, contents) { n -> status = tr("Comparando… %1", n) }
            val different = items.count { it.state != Compare.State.SAME }
            status = if (different == 0) tr("Las dos carpetas tienen lo mismo.") else tr("%1 y %2 iguales", plural(different, "diferencia", "diferencias"), items.size - different)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            status = e.message.orEmpty()
        } catch (e: Exception) {
            status = tr("No se han podido comparar: %1", reason(e))
        }
        busy = false
    }
    val nameA = sideName(vm, a, b)
    val nameB = sideName(vm, b, a)
    val chosen = items.filter { it.state.copyable && it.rel !in off }
    var copying by remember { mutableIntStateOf(0) }
    fun copy(toB: Boolean, toA: Boolean) {
        fun follow(op: Operation) {
            copying++
            op.whenOver {
                copying--
                if (copying == 0) attempt++
            }
        }
        val forth = Compare.copies(chosen, a.path, b.path, toB = true)
        val back = Compare.copies(chosen, a.path, b.path, toB = false)
        if (toB && forth.isNotEmpty()) follow(vm.copyCompared(a, b, forth))
        if (toA && back.isNotEmpty()) follow(vm.copyCompared(b, a, back))
    }
    val idle = !busy && copying == 0
    BackScaffold(
        tr("Comparar carpetas"), vm::back, subtitle = tr("«%1» y «%2»", nameA, nameB),
        bottomBar = {
            Foot {
                DialogButton(tr("← Copiar a «%1»", short(nameA)), enabled = idle && chosen.any { it.state.toA }, main = false) { copy(toB = false, toA = true) }
                DialogButton(tr("Copiar a «%1» →", short(nameB)), enabled = idle && chosen.any { it.state.toB }, main = false) { copy(toB = true, toA = false) }
                LunaButton(tr("Sincronizar las dos"), enabled = idle && chosen.isNotEmpty()) { copy(toB = true, toA = true) }
            }
        },
    ) { pad ->
        val shown = if (showSame) items else items.filter { it.state != Compare.State.SAME }
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = if (LocalLook.current != null) 0.dp else 16.dp, end = if (LocalLook.current != null) 10.dp else 16.dp, bottom = 72.dp)) {
            item {
                CheckLine(tr("Incluir archivos ocultos"), hidden, enabled = copying == 0) { hidden = it }
                CheckLine(tr("Mostrar también los iguales"), showSame) { showSame = it }
                CheckLine(tr("Comparar también el contenido"), contents, enabled = copying == 0) { contents = it }
                Status(!idle, if (copying > 0) tr("Copiando…") else status)
                Text(
                    tr("Se copia lo marcado que falta en un lado o es más nuevo en el otro; lo más viejo se reemplaza. Nada se borra."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            items(shown, key = { it.rel }) { it ->
                DifferenceRow(it, nameA, nameB, it.rel !in off, enabled = copying == 0) { off = if (it.rel in off) off - it.rel else off + it.rel }
            }
        }
    }
}

/** The folder's name; with where it is if the other one is called the same. */
private fun sideName(vm: MainViewModel, l: Loc, other: Loc): String {
    val name = Paths.name(l.path)
    if (name != Paths.name(other.path) && name != "/") return name
    return when (l) {
        is Loc.Remote -> "${vm.luna.servers.find(l.serverId)?.title ?: tr("Servidor")}: $name"
        else -> "${vm.luna.volumes.of(l.path)?.label ?: Paths.parent(l.path)}: $name"
    }
}

private fun short(name: String) = if (name.length <= 26) name else name.take(25).trimEnd() + "…"

@Composable
private fun DifferenceRow(it: Compare.Item, nameA: String, nameB: String, on: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val p = LocalPalette.current
    val (text, color) = when (it.state) {
        Compare.State.ONLY_A -> tr("Solo en «%1»", nameA) to p.green.compose()
        Compare.State.ONLY_B -> tr("Solo en «%1»", nameB) to p.green.compose()
        Compare.State.NEWER_A -> tr("Más nuevo en «%1»", nameA) to p.yellow.compose()
        Compare.State.NEWER_B -> tr("Más nuevo en «%1»", nameB) to p.yellow.compose()
        Compare.State.DIFFERS -> tr("Distintos y con la misma fecha: decide tú cuál vale") to p.red.compose()
        Compare.State.KINDS -> tr("En un lado es una carpeta y en el otro un archivo") to p.red.compose()
        Compare.State.SAME -> tr("Iguales") to Color.Unspecified
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled && it.state.copyable, onClick = onToggle).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 40.dp, height = 28.dp), contentAlignment = Alignment.Center) { if (it.state.copyable) Box(on) { if (enabled) onToggle() } }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(
                if (it.isDir) it.rel + "/" else it.rel, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = if (it.state.copyable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text, style = MaterialTheme.typography.bodySmall, color = color)
            if (it.a != null && it.b != null && it.state != Compare.State.SAME) Text(
                "$nameA: ${side(it.a)}  ·  $nameB: ${side(it.b)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun side(e: FileEntry) = formatDate(e.modified) + if (e.isDir) "" else ", " + formatSize(e.size)

/** The keyboard's shortcuts in desktop mode. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShortcutsScreen(vm: MainViewModel) {
    var filter by remember { mutableStateOf("") }
    BackScaffold(tr("Atajos de teclado"), vm::back) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = if (LocalLook.current != null) 0.dp else 16.dp)) {
            LunaField(filter, { filter = it }, Modifier.fillMaxWidth(), hint = tr("Buscar un atajo"))
            val want = io.github.julssvanderhaack.luna.fs.fold(filter.trim())
            val rows = SHORTCUT_LIST.filter { (combo, what) -> want.isEmpty() || want in io.github.julssvanderhaack.luna.fs.fold("${keys(combo)} $what") }
            LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(rows) { (combo, what) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        FlowRow(Modifier.weight(0.42f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            keys(combo).split(", ").forEach {
                                Text(
                                    it, style = MaterialTheme.typography.bodySmall.mono(),
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Text(what, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.58f))
                    }
                }
                if (rows.isEmpty()) item { Text(tr("Ningún atajo casa con eso"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
