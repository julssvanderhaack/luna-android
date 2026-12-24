package io.github.julssvanderhaack.luna.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlipToBack
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.fs.Age
import io.github.julssvanderhaack.luna.fs.Category
import io.github.julssvanderhaack.luna.fs.Family
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.NamePattern
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.SearchFilter
import io.github.julssvanderhaack.luna.fs.SizeRange
import io.github.julssvanderhaack.luna.fs.SortBy
import io.github.julssvanderhaack.luna.remote.AuthException
import io.github.julssvanderhaack.luna.remote.HostKeyException
import io.github.julssvanderhaack.luna.remote.NoNetworkException
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.ViewMode
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.mono
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private sealed interface ListState {
    data object Loading : ListState
    data class Ready(val entries: List<FileEntry>) : ListState
    data class Failed(val message: String) : ListState
    data class HostKey(val e: HostKeyException) : ListState
    data class Password(val wrong: Boolean) : ListState
    data class NoNetwork(val message: String) : ListState
}

fun ViewMode.icon(): ImageVector = when (this) {
    ViewMode.LIST -> Icons.AutoMirrored.Rounded.ViewList
    ViewMode.COMPACT -> Icons.Rounded.ViewHeadline
    ViewMode.DETAILS -> Icons.Rounded.TableRows
    ViewMode.GRID -> Icons.Rounded.GridView
    ViewMode.TREE -> Icons.Rounded.AccountTree
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(vm: MainViewModel, loc: Loc) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val tick by vm.tick.collectAsStateWithLifecycle()
    val clip by vm.clip.collectAsStateWithLifecycle()
    val servers by vm.servers.collectAsStateWithLifecycle()
    val server = (loc as? Loc.Remote)?.let { l -> servers.firstOrNull { it.id == l.serverId } }
    val labels by vm.labels.collectAsStateWithLifecycle()
    val sizes by vm.sizes.collectAsStateWithLifecycle()
    val actions = remember(loc) { FileActions() }

    // coming back to a folder shows its last listing straight away; the fresh one replaces it
    var state by remember(loc) { mutableStateOf(vm.cachedList(loc, settings)?.let { ListState.Ready(it) } ?: ListState.Loading) }
    var attempt by remember(loc) { mutableIntStateOf(0) }
    var refreshing by remember(loc) { mutableStateOf(false) }
    var typedOnce by remember(loc) { mutableStateOf(false) }

    LaunchedEffect(loc, tick, settings.showHidden, settings.sort, attempt) {
        if (state !is ListState.Ready) state = ListState.Loading
        state = try {
            if (loc is Loc.Remote && loc.path.isEmpty()) {
                vm.replaceTop(Route.Browse(vm.resolve(loc)))
                return@LaunchedEffect
            }
            ListState.Ready(vm.list(loc, settings))
        } catch (e: CancellationException) {
            throw e
        } catch (e: HostKeyException) {
            ListState.HostKey(e)
        } catch (e: AuthException) {
            if (server?.password != null && !typedOnce) ListState.Failed(tr("El servidor no acepta el usuario, la contraseña o la clave guardados"))
            else ListState.Password(wrong = typedOnce)
        } catch (e: NoNetworkException) {
            ListState.NoNetwork(e.message.orEmpty())
        } catch (e: Exception) {
            ListState.Failed(e.message ?: e.javaClass.simpleName)
        }
        refreshing = false
    }

    // search: a filter on this folder, plus subfolders (and contents) for local ones
    var searching by remember(loc) { mutableStateOf(false) }
    var query by remember(loc) { mutableStateOf("") }
    var filter by remember(loc) { mutableStateOf(SearchFilter()) }
    var sorting by remember { mutableStateOf(false) }
    var deep by remember(loc) { mutableStateOf<List<FileEntry>?>(null) }
    LaunchedEffect(query, searching, filter) {
        deep = null
        if (!searching || loc !is Loc.Local) return@LaunchedEffect
        if (query.trim().length < 2 && !(filter.narrows && query.isBlank() && !filter.contents)) return@LaunchedEffect
        delay(300)
        vm.search(loc.path, query, settings.showHidden, filter) { deep = it }
    }

    val all = (state as? ListState.Ready)?.entries.orEmpty()
    val shown = remember(all, searching, query, deep, filter, sizes, settings.folderSizes, settings.sort) {
        when {
            !searching -> vm.bySize(all, settings, sizes)
            deep != null -> deep!!
            filter.contents && loc is Loc.Local -> emptyList()
            else -> NamePattern(query).let { p -> all.filter { p.matches(it.name) && filter.keeps(it) } }
        }
    }
    LaunchedEffect(all, settings.folderSizes) { vm.measure(loc, all) }
    val flat = !loc.isFolder || (searching && deep != null)
    val mediaGrid = loc is Loc.Media && loc.category.media
    val group = when {
        searching || loc is Loc.Media && loc.category == Category.RECENT -> GroupBy.NONE
        mediaGrid -> settings.groupMedia
        else -> settings.group
    }
    val view = when {
        mediaGrid -> if (settings.gridMedia) ViewMode.GRID else ViewMode.LIST
        flat && settings.viewFiles == ViewMode.TREE -> ViewMode.LIST
        else -> settings.viewFiles
    }
    val selection = vm.selection
    val selecting = vm.selecting
    val selected = remember(shown, selection) { shown.filter { it.path in selection } }
    var jump by remember { mutableStateOf(false) }
    val scrolls = rememberSaveableStateHolder()
    // the tree view shows what's inside open folders too: selecting those must work
    val treeKids = remember(loc) { mutableStateMapOf<String, List<FileEntry>>() }
    val selectable = remember(shown, treeKids.toMap()) { shown + treeKids.values.flatten() }
    val selectedAll = remember(selectable, selection) { selectable.filter { it.path in selection }.distinctBy { it.path } }

    BackHandler(enabled = selecting) { vm.clearSelection() }
    BackHandler(enabled = searching && !selecting) { searching = false; query = ""; filter = SearchFilter() }

    fun toggle(e: FileEntry) {
        vm.selection = if (e.path in selection) selection - e.path else selection + e.path
    }

    val title = when (loc) {
        is Loc.Remote -> if (loc.path == "/" || loc.path.isEmpty()) server?.title ?: tr("Servidor") else Paths.name(loc.path)
        else -> locTitle(vm, loc)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            when {
                selecting -> TopAppBar(
                    title = {
                        Column {
                            Text(if (selection.isEmpty()) tr("Toca para seleccionar") else plural(selection.size, "seleccionado", "seleccionados"))
                            val bytes = selectedAll.filter { !it.isDir }.sumOf { it.size }
                            if (bytes > 0) Text(formatSize(bytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    navigationIcon = { IconButton(onClick = { vm.clearSelection() }) { Icon(Icons.Rounded.Close, tr("Salir de la selección")) } },
                    actions = {
                        IconButton(onClick = { vm.selection = shown.map { it.path }.toSet() - selection }) { Icon(Icons.Rounded.FlipToBack, tr("Invertir la selección")) }
                        IconButton(onClick = { vm.selection = shown.map { it.path }.toSet() }) { Icon(Icons.Rounded.SelectAll, tr("Seleccionar todo")) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                )
                searching -> Column {
                    SearchBar(query, { query = it }, local = loc is Loc.Local, contents = filter.contents) { searching = false; query = ""; filter = SearchFilter() }
                    SearchFilters(filter, canContents = loc is Loc.Local) { filter = it }
                }
                else -> TopAppBar(
                    title = {
                        Column {
                            Text(title.ifEmpty { "/" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            if (loc is Loc.Remote && server != null) Text(
                                server.url, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                    },
                    // back is the system gesture; the breadcrumbs go up; ☰ goes anywhere
                    navigationIcon = { DrawerButton() },
                    actions = {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, tr("Buscar")) }
                        ViewMenu(vm, view, mediaGrid)
                        TabsButton(vm)
                        FolderMenu(vm, loc, settings, actions, onJump = { jump = true }, onSort = { sorting = true }, onSelectAll = { vm.selection = shown.map { it.path }.toSet() })
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        bottomBar = {
            when {
                // nothing picked yet: no actions to offer
                selecting -> if (selectedAll.isNotEmpty()) SelectionBar(
                    canShare = selectedAll.none { it.isDir },
                    onCopy = { vm.copy(loc, selectedAll, cut = false) },
                    onCut = { vm.copy(loc, selectedAll, cut = true) },
                    onShare = { vm.localFiles(loc, selectedAll) { Opener.share(context, it) } },
                    onDelete = { if (vm.canTrash(loc, selectedAll)) vm.delete(loc, selectedAll) else actions.dialog = FileDialog.Delete(selectedAll) },
                    onMore = { actions.sheet = selectedAll },
                )
                clip != null && loc.isFolder -> PasteBar(clip!!.entries.size, clip!!.cut, vm::clearClip) { vm.paste(loc) }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!searching && loc.isFolder) Breadcrumbs(vm, loc, server?.title)
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { refreshing = true; attempt++ },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (val s = state) {
                    ListState.Loading -> Centered { DelayedSpinner() }
                    is ListState.Failed -> Centered {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(s.message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { attempt++ }) { Text(tr("Reintentar")) }
                                if (loc is Loc.Remote) TextButton(onClick = { vm.open(Route.EditServer(loc.serverId)) }) { Text(tr("Editar servidor")) }
                            }
                        }
                    }
                    is ListState.NoNetwork -> {
                        val ask = rememberNetworkAsk(vm) { state = ListState.Loading; attempt++ }
                        LaunchedEffect(Unit) { ask(false) }
                        Centered {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(s.message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { ask(true) }) { Text(tr("Dar permiso")) }
                            }
                        }
                    }
                    is ListState.HostKey -> {
                        Centered { CircularProgressIndicator() }
                        HostKeyDialog(s.e.hostPort, s.e.fingerprint, s.e.changed, onDismiss = vm::back) {
                            vm.trustHost(s.e.hostPort, s.e.fingerprint)
                            state = ListState.Loading
                            attempt++
                        }
                    }
                    is ListState.Password -> {
                        Centered { CircularProgressIndicator() }
                        PasswordDialog(server?.title ?: tr("Servidor"), s.wrong, onDismiss = vm::back) {
                            vm.typedPassword((loc as Loc.Remote).serverId, it)
                            typedOnce = true
                            state = ListState.Loading
                            attempt++
                        }
                    }
                    is ListState.Ready -> {
                        if (shown.isEmpty()) {
                            Centered {
                                Text(
                                    when {
                                        searching && filter.contents && deep == null && loc is Loc.Local ->
                                            if (query.trim().length < 2) tr("Escribe lo que buscas dentro de los archivos") else tr("Buscando dentro de los archivos…")
                                        searching && query.isNotBlank() -> tr("Nada coincide con «%1»", query)
                                        searching && filter.narrows -> tr("Nada con esos filtros")
                                        loc is Loc.Labelled -> tr("Mantén pulsado un archivo y elige «Destacar» o un color: aparecerá aquí")
                                        loc is Loc.Media -> tr("No hay nada aquí todavía")
                                        else -> tr("Carpeta vacía")
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            val onClick = { e: FileEntry -> if (selecting) toggle(e) else openEntry(vm, context, loc, e, shown, actions) }
                            val onLong = { e: FileEntry -> if (selecting) toggle(e) else actions.sheet = listOf(e) }
                            val menu = { e: FileEntry -> actions.sheet = listOf(e) }
                            val local = loc !is Loc.Remote
                            val showing = Showing(selection, labels, if (settings.folderSizes && local) sizes else emptyMap(), local, flat, settings.showHidden, vm.shown, onClick, onLong, menu) { vm.shown = null }
                            // what's found is seen from the top, and the folder is where it was when the search is over
                            scrolls.SaveableStateProvider(if (searching && (query.isNotBlank() || filter.narrows)) "$query $filter" else "") {
                                when (view) {
                                    ViewMode.GRID -> EntryGrid(shown, group, showing, showNames = !mediaGrid)
                                    ViewMode.TREE -> EntryTree(vm, loc, settings, shown, showing, treeKids)
                                    else -> EntryList(shown, group, showing, view)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    FileActionsHost(vm, loc, actions, siblings = shown, onSelect = { vm.selection = setOf(it.path) })
    if (jump) JumpDialog(vm) { jump = false }
    if (sorting) SortSheet(vm, settings, media = mediaGrid) { sorting = false }
}

/** What a list is called: in its title bar, its tab and the drawer. */
fun locTitle(vm: MainViewModel, loc: Loc): String = when (loc) {
    is Loc.Media -> loc.category.title
    is Loc.Local -> vm.luna.volumes.of(loc.path)?.takeIf { it.path == loc.path }?.label ?: Paths.name(loc.path)
    is Loc.Remote -> vm.luna.servers.find(loc.serverId)?.let { s -> if (loc.path.isEmpty() || loc.path == "/") s.title else "${Paths.name(loc.path)} · ${s.title}" } ?: tr("Servidor")
    is Loc.Labelled -> loc.tag?.label ?: tr("Destacados")
    Loc.Computer -> tr("Este equipo")
    Loc.Bin -> tr("Papelera")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, local: Boolean, contents: Boolean, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        title = {
            TextField(
                value = query, onValueChange = onQuery, singleLine = true,
                placeholder = { Text(if (contents) tr("Texto dentro de los archivos") else if (local) tr("Buscar aquí y en subcarpetas") else tr("Filtrar esta carpeta")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Cerrar búsqueda")) } },
        actions = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, tr("Borrar")) } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

/** Desktop Luna's search options as chips: inside the files, modified since, size. */
@Composable
private fun SearchFilters(f: SearchFilter, canContents: Boolean, onChange: (SearchFilter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (canContents) FilterChip(f.contents, { onChange(f.copy(contents = !f.contents)) }, { Text(tr("Dentro de los archivos")) })
        ChipMenu(f.family.label, f.family != Family.ANY, Family.entries.map { it.label }) { onChange(f.copy(family = Family.entries[it])) }
        ChipMenu(f.age.label, f.age != Age.ANY, Age.entries.map { it.label }) { onChange(f.copy(age = Age.entries[it])) }
        ChipMenu(f.size.label, f.size != SizeRange.ANY, SizeRange.entries.map { it.label }) { onChange(f.copy(size = SizeRange.entries[it])) }
    }
}

@Composable
private fun ChipMenu(label: String, active: Boolean, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(active, { open = true }, { Text(label) }, trailingIcon = { Icon(Icons.Rounded.ExpandMore, null, modifier = Modifier.size(18.dp)) })
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o) }, { open = false; onPick(i) }) }
        }
    }
}

/**
 * Volume (or server) first, then each folder; tap one to jump there.
 * The pencil turns it into a path to type, like Ctrl+L on the desktop.
 */
@Composable
private fun Breadcrumbs(vm: MainViewModel, loc: Loc, serverTitle: String?) {
    val path = loc.path
    if (path.isEmpty()) return
    var editing by remember(loc) { mutableStateOf(false) }
    if (editing) {
        PathField(path, onCancel = { editing = false }) { typed ->
            editing = false
            val p = typed.trim().let { if (it.length > 1) it.trimEnd('/') else it }
            if (p.isEmpty() || p == path) return@PathField
            if (loc is Loc.Local && !java.io.File(p).isDirectory) vm.say(tr("No existe la carpeta «%1»", p))
            else vm.browse(loc.at(if (p.startsWith("/")) p else Paths.join(path, p)))
        }
        return
    }
    val crumbs: List<Pair<String, String>> = when (loc) {
        is Loc.Local -> {
            val vol = vm.luna.volumes.of(path)
            val base = vol?.path ?: "/"
            val rest = path.removePrefix(base).split('/').filter { it.isNotEmpty() }
            // "/" first, so the whole tree is one tap away, then the volume by its name
            val head = if (vol == null) listOf("/" to "/") else listOf("/" to "/", vol.label to base)
            head + rest.runningFold(base) { acc, p -> "${acc.trimEnd('/')}/$p" }.drop(1).zip(rest) { full, name -> name to full }
        }
        else -> {
            val rest = path.split('/').filter { it.isNotEmpty() }
            listOf((serverTitle ?: "/") to "/") + rest.runningFold("") { acc, p -> "$acc/$p" }.drop(1).zip(rest) { full, name -> name to full }
        }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(path) { scroll.scrollTo(scroll.maxValue) }
    LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(scroll).padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { i, (name, full) ->
                val last = i == crumbs.lastIndex
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (last) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (last) editing = true else vm.browse(loc.at(full)) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                )
                if (!last) Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        IconButton(onClick = { editing = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.Edit, tr("Escribir una ruta"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PathField(path: String, onCancel: () -> Unit, onGo: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(path, TextRange(path.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = onCancel)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value, { value = it }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.mono(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { onGo(value.text) }),
            colors = TextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, tr("Cancelar")) }
    }
}

@Composable
private fun ViewMenu(vm: MainViewModel, view: ViewMode, mediaGrid: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { if (mediaGrid) vm.setGridMedia(view != ViewMode.GRID) else open = true }) { Icon(view.icon(), tr("Vista: %1", view.label)) }
        DropdownMenu(open, { open = false }) {
            ViewMode.entries.forEach { m ->
                DropdownMenuItem(
                    { Text(m.label) }, { open = false; vm.setView(m) },
                    leadingIcon = { Icon(m.icon(), null) },
                    trailingIcon = { if (m == view) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
                )
            }
        }
    }
}

@Composable
private fun FolderMenu(vm: MainViewModel, loc: Loc, s: AppSettings, actions: FileActions, onJump: () -> Unit, onSort: () -> Unit, onSelectAll: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, tr("Más opciones")) }
        DropdownMenu(open, { open = false }) {
            fun pick(what: () -> Unit) {
                open = false
                what()
            }
            if (loc.isFolder) {
                DropdownMenuItem({ Text(tr("Nueva carpeta")) }, { pick { actions.dialog = FileDialog.Create(folder = true) } })
                DropdownMenuItem({ Text(tr("Nuevo archivo vacío")) }, { pick { actions.dialog = FileDialog.Create(folder = false) } })
                if (remember { vm.copiedOutside() }) DropdownMenuItem({ Text(tr("Pegar lo copiado en otra aplicación")) }, { pick { vm.paste(loc) } })
                HorizontalDivider()
            }
            vm.undos.lastOrNull()?.let { u -> DropdownMenuItem({ Text(tr("Deshacer %1", u.label), maxLines = 2, overflow = TextOverflow.Ellipsis) }, { pick(vm::undo) }) }
            vm.redos.lastOrNull()?.let { u -> DropdownMenuItem({ Text(tr("Rehacer %1", u.label), maxLines = 2, overflow = TextOverflow.Ellipsis) }, { pick(vm::redo) }) }
            DropdownMenuItem({ Text(tr("Ir a una carpeta…")) }, { pick(onJump) })
            DropdownMenuItem({ Text(tr("Nueva pestaña")) }, { pick { vm.newTab(Route.Browse(loc)) } })
            HorizontalDivider()
            DropdownMenuItem({ Text(tr("Selección múltiple")) }, { pick { vm.selectMode = true } })
            DropdownMenuItem({ Text(tr("Seleccionar todo")) }, { pick(onSelectAll) })
            DropdownMenuItem({ Text(tr("Ordenar y agrupar…")) }, { pick(onSort) })
            if (loc.isFolder) {
                DropdownMenuItem(
                    { Text(tr("Mostrar archivos ocultos")) }, { vm.setShowHidden(!s.showHidden) },
                    leadingIcon = { Checkbox(checked = s.showHidden, onCheckedChange = null) },
                )
                HorizontalDivider()
                DropdownMenuItem({ Text(if (vm.isFavorite(loc)) tr("Quitar de favoritos") else tr("Añadir a favoritos")) }, { pick { vm.toggleFavorite(loc) } })
                DropdownMenuItem({ Text(tr("Qué ocupa espacio")) }, { pick { vm.open(Route.Usage(loc)) } })
                if (loc is Loc.Local) DropdownMenuItem({ Text(tr("Buscar duplicados…")) }, { pick { vm.open(Route.Duplicates(listOf(loc.path))) } })
                DropdownMenuItem({ Text(tr("Comparar con otra carpeta…")) }, { pick { vm.open(Route.Compare(loc, null)) } })
                DropdownMenuItem({ Text(tr("Propiedades de la carpeta")) }, {
                    pick { actions.dialog = FileDialog.Properties(listOf(FileEntry(Paths.name(loc.path), loc.path, true, 0, java.io.File(loc.path).lastModified()))) }
                })
            }
            if (loc is Loc.Local) DropdownMenuItem({ Text(tr("Papelera")) }, { pick { vm.open(Route.Trash) } })
            if (loc is Loc.Remote) DropdownMenuItem({ Text(tr("Desconectar")) }, { pick { vm.disconnect(loc.serverId); vm.home() } })
        }
    }
}

@Composable
private fun SelectionBar(canShare: Boolean, onCopy: () -> Unit, onCut: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit, onMore: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            BarButton(Icons.Rounded.ContentCopy, tr("Copiar"), onCopy)
            BarButton(Icons.Rounded.ContentCut, tr("Mover"), onCut)
            if (canShare) BarButton(Icons.Rounded.Share, tr("Compartir"), onShare)
            BarButton(Icons.Rounded.Delete, tr("Eliminar"), onDelete)
            BarButton(Icons.Rounded.MoreHoriz, tr("Más"), onMore)
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun PasteBar(count: Int, cut: Boolean, onCancel: () -> Unit, onPaste: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (cut) tr("%1 para mover", plural(count, "elemento", "elementos")) else tr("%1 para copiar", plural(count, "elemento", "elementos")),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text(tr("Cancelar")) }
            Spacer(Modifier.width(4.dp))
            Button(onClick = onPaste) {
                Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (cut) tr("Mover aquí") else tr("Pegar aquí"))
            }
        }
    }
}

/** How files are sorted and grouped, and what else lists say; the phone's version of the desktop's «Ordenar por» and «Agrupar por». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortSheet(vm: MainViewModel, s: AppSettings, media: Boolean, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            // the photo grids are always by date: only their headings can be chosen
            if (!media) {
                SectionTitle(tr("Ordenar por"))
                OptionChips(listOf(SortBy.NAME to tr("Nombre"), SortBy.DATE to tr("Fecha"), SortBy.SIZE to tr("Tamaño"), SortBy.TYPE to tr("Tipo")), s.sort.by, Modifier.padding(horizontal = 20.dp)) { vm.setSort(s.sort.copy(by = it)) }
                SwitchRow(tr("Descendente"), when (s.sort.by) {
                    SortBy.NAME -> tr("De la Z a la A")
                    SortBy.DATE -> tr("Lo más nuevo arriba")
                    SortBy.SIZE -> tr("Lo más grande arriba")
                    SortBy.TYPE -> null
                }, s.sort.descending) { vm.setSort(s.sort.copy(descending = it)) }
                SwitchRow(tr("Carpetas primero"), null, s.sort.foldersFirst) { vm.setSort(s.sort.copy(foldersFirst = it)) }
            }
            SectionTitle(tr("Agrupar"))
            if (media) OptionChips(listOf(GroupBy.NONE, GroupBy.DATE, GroupBy.MONTH).map { it to it.label }, s.groupMedia, Modifier.padding(horizontal = 20.dp)) { vm.setGroupMedia(it) }
            else OptionChips(GroupBy.entries.map { it to it.label }, s.group, Modifier.padding(horizontal = 20.dp)) { vm.setGroup(it) }
            if (!media) {
                Spacer(Modifier.height(8.dp))
                SwitchRow(tr("Tamaño de las carpetas"), tr("Lo que ocupa cada una con todo lo que lleva dentro"), s.folderSizes) { vm.setFolderSizes(it) }
            }
        }
    }
}

/** Most folders load in a blink: only show a spinner if it takes long enough to notice. */
@Composable
fun DelayedSpinner() {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(250)
        show = true
    }
    if (show) CircularProgressIndicator()
}
