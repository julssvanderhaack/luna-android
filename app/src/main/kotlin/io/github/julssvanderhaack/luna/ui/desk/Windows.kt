package io.github.julssvanderhaack.luna.ui.desk

import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.R
import io.github.julssvanderhaack.luna.fs.Category
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.fs.Mime
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.fold
import io.github.julssvanderhaack.luna.keys
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.ImageViewer
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.OperationCard
import io.github.julssvanderhaack.luna.ui.PreviewBody
import io.github.julssvanderhaack.luna.ui.Previews
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.TakeKeyboard
import io.github.julssvanderhaack.luna.ui.at
import io.github.julssvanderhaack.luna.ui.formatSize
import io.github.julssvanderhaack.luna.ui.formatWhen
import io.github.julssvanderhaack.luna.ui.homeDir
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.path

/** Something in the middle of the window, which goes dark; [onOutside], if clicking there does anything. */
@Composable
fun Modal(onOutside: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val out by rememberUpdatedState(onOutside)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (look.p.dark) 0.5f else 0.25f)).pointerInput(Unit) { detectTapGestures { out?.invoke() } },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.pointerInput(Unit) { detectTapGestures { } }, content = content) }
}

/** The keys for what's over the window, while it is. */
@Composable
private fun Keys(desk: Desk, handle: (KeyEvent) -> Boolean) {
    val h by rememberUpdatedState(handle)
    DisposableEffect(desk) {
        val mine: (KeyEvent) -> Boolean = { h(it) }
        desk.overKeys = mine
        onDispose { if (desk.overKeys === mine) desk.overKeys = null }
    }
}

// ---- preview ----

/** The space bar's window: what a file has inside, and the arrows go on to the next one, which is picked too. */
@Composable
fun DeskPreview(desk: Desk, loc: Loc, files: List<FileEntry>, start: Int) {
    val l = look
    val vm = desk.vm
    var i by remember { mutableIntStateOf(start.coerceIn(files.indices)) }
    val e = files[i]
    fun turn(d: Int) {
        val to = i + d
        if (to !in files.indices) return
        i = to
        val p = desk.pane
        if (p.entries.any { it.path == files[to].path } && p.selected.size <= 1) {
            p.pick(files[to].path)
            p.reveal++
        }
    }
    fun openIt() {
        vm.back()
        vm.localFiles(loc, listOf(e)) { io.github.julssvanderhaack.luna.ui.Opener.open(desk.context, it.first()) }
    }
    Keys(desk) { k ->
        when (k.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP -> true.also { turn(-1) }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN -> true.also { turn(1) }
            KeyEvent.KEYCODE_SPACE -> true.also { if (k.repeatCount == 0) vm.back() }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> true.also { openIt() }
            else -> false
        }
    }
    Modal(vm::back) {
        BoxWithConstraints {
            Column(Modifier.size(maxOf(maxWidth * 0.7f, minOf(520.dp, maxWidth - 24.dp)), maxOf(maxHeight * 0.8f, minOf(400.dp, maxHeight - 24.dp))).panel(l).padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Hint(e.path, Modifier.weight(1f)) { Say(e.name, l.text(1.15f, bold = true), Modifier.fillMaxWidth()) }
                    FlatButton(Line.CLOSE, tr("Cerrar"), vm::back, Modifier.padding(start = 8.dp), size = l.bh * 0.8f)
                }
                Say(
                    listOfNotNull(Mime.describe(e.name), formatSize(e.size), formatWhen(e.modified).takeIf { it.isNotEmpty() }?.let { tr("modificado %1", it) }).joinToString("  ·  "),
                    l.text(0.95f, l.muted), Modifier.padding(top = 4.dp, bottom = 9.dp),
                )
                val framed = !ImageViewer.canShow(e) && Previews.canShow(e) && e.kind != Kind.AUDIO && e.kind != Kind.PDF
                Box(
                    Modifier.weight(1f).fillMaxWidth().onRightClick { at -> desk.menus.at(at) { with(desk) { filesMenu(listOf(e), loc, found = true) } } }
                        .then(if (framed) Modifier.border(1.dp, l.border, RoundedCornerShape(8.dp)) else Modifier).clip(RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) { androidx.compose.runtime.key(e.path) { PreviewBody(vm, loc, e, active = true) } }
                Say(
                    if (files.size > 1) tr("←/→ anterior y siguiente  ·  Intro abrir  ·  Espacio o Esc cerrar") else tr("Intro abrir  ·  Espacio o Esc cerrar"), l.text(0.9f, l.muted),
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
                )
            }
        }
    }
}

// ---- lists to type in ----

/** [name] with what's been typed marked in it. */
fun marked(name: String, query: String, plain: SpanStyle, hit: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(name)
    addStyle(plain, 0, name.length)
    val folded = name.map { fold(it.toString()) }
    for (w in fold(query).split(' ').filter { it.isNotEmpty() }) for (i in name.indices) {
        var rest = w
        var j = i
        while (rest.isNotEmpty() && j < name.length && folded[j].isNotEmpty() && rest.startsWith(folded[j])) rest = rest.removePrefix(folded[j++])
        if (rest.isEmpty()) addStyle(hit, i, j)
    }
}

/** A field and what matches it: the arrows go along the list without leaving the field, and Intro takes the one they're on. */
@Composable
private fun <T> Chooser(
    desk: Desk, title: String, hint: String, wide: Float, list: (String) -> List<T>, foot: String? = null, empty: String, onPick: (T) -> Unit, row: @Composable RowScope.(T, String, Boolean) -> Unit,
) {
    val l = look
    var query by remember { mutableStateOf("") }
    val shown = list(query)
    var at by remember(query) { mutableIntStateOf(0) }
    val state = rememberLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(at, shown.size) { if (at in shown.indices) state.show(at) }
    fun take(i: Int) {
        val t = shown.getOrNull(i) ?: return
        desk.ask = null
        onPick(t)
    }
    Keys(desk) { k ->
        val step = when (k.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            KeyEvent.KEYCODE_DPAD_UP -> -1
            KeyEvent.KEYCODE_PAGE_DOWN -> 10
            KeyEvent.KEYCODE_PAGE_UP -> -10
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return@Keys true.also { take(at) }
            else -> return@Keys false
        }
        if (shown.isNotEmpty()) at = (at + step).coerceIn(shown.indices)
        true
    }
    Modal({ desk.ask = null }) {
        BoxWithConstraints {
            Column(
                Modifier.size(minOf(maxOf(560.dp * l.k, maxWidth * wide), maxWidth - 24.dp), minOf(440.dp * l.k, maxHeight - 24.dp)).panel(l).padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 18.dp),
            ) {
                Say(title, l.text(1.15f, bold = true), Modifier.padding(bottom = 14.dp))
                DeskField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 10.dp).focusRequester(focus), hint = hint)
                TakeKeyboard(focus)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (shown.isEmpty()) Say(empty, l.text(color = l.muted), Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    LazyColumn(Modifier.fillMaxSize(), state) {
                        itemsIndexed(shown) { i, t ->
                            val taps = remember { MutableInteractionSource() }
                            val hot by taps.collectIsHoveredAsState()
                            val on = i == at
                            Row(
                                Modifier.fillMaxWidth().height(l.em(2.05f)).clip(l.shape).background(if (on) l.accent else if (hot) l.raised else Color.Transparent).clickable(taps, null) { take(i) }.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) { row(t, query, on) }
                        }
                    }
                    ScrollBar(rememberScrolling(state), Modifier.align(Alignment.CenterEnd))
                }
                if (foot != null) Say(foot, l.text(0.9f, l.muted), Modifier.padding(start = 2.dp, top = 8.dp))
            }
        }
    }
}

@Composable
private fun Look.soft(on: Boolean) = if (on) mix(p.onAccent, p.accent, 0.2) else muted

@Composable
private fun Found(name: String, query: String, on: Boolean, modifier: Modifier) {
    val l = look
    val style = l.text(bold = on, color = if (on) l.onAccent else l.fg)
    BasicText(
        marked(name, query, SpanStyle(), SpanStyle(color = if (on) l.onAccent else l.accent, fontWeight = FontWeight.Bold)), modifier, style, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false,
    )
}

/** «Ir a una carpeta»: any folder you've been in, your bookmarks and the first ones of each drive. */
@Composable
fun JumpDialog(desk: Desk) {
    val l = look
    var found by remember { mutableStateOf(emptyList<Loc>()) }
    var asked by remember { mutableStateOf("") }
    LaunchedEffect(asked) { found = desk.vm.jumpCandidates(asked) }
    Chooser(
        desk, tr("Ir a una carpeta"), tr("Escribe partes de la ruta, p. ej. «cámara 2024»"), 0.5f, { q -> asked = q; found }, tr("Las carpetas que más visitas y tus marcadores  ·  Intro abre  ·  Esc cierra"), tr("Sin coincidencias"),
        onPick = { desk.go(it) },
    ) { loc, q, on ->
        val e = FileEntry(desk.title(loc), loc.path, true, 0, 0)
        if (on) LineIcon(Line.FOLDER, l.em(1.1f), l.onAccent) else GlyphIcon(e, l.em(1.1f))
        Found(e.name, q, on, Modifier.weight(1f).padding(start = 9.dp, end = 16.dp))
        Say(if (loc is Loc.Remote) desk.address(loc) else Paths.parent(loc.path).replaceFirst(homeDir, "~"), l.text(0.92f, l.soft(on)), Modifier.widthIn(max = 300.dp))
    }
}

private class Command(val name: String, val keys: String, val icon: Line, val run: () -> Unit)

/** «Paleta de comandos»: everything Luna can do here and now, by its name. */
@Composable
fun PaletteDialog(desk: Desk) {
    val l = look
    val all = remember { desk.commands() }
    Chooser(
        desk, tr("Paleta de comandos"), tr("Escribe lo que quieres hacer"), 0.45f,
        { q ->
            val words = fold(q).split(' ').filter { it.isNotEmpty() }
            all.filter { c -> fold(c.name).let { n -> words.all { it in n } } }.sortedBy { c ->
                // the ones that start like that go first, and then the ones with a word that does
                val n = fold(c.name)
                if (words.isEmpty() || n.startsWith(words[0])) 0 else if (n.contains(" " + words[0]) || n.contains("«" + words[0])) 1 else 2
            }
        },
        empty = tr("Sin coincidencias"), onPick = { it.run() },
    ) { c, q, on ->
        LineIcon(c.icon, l.em(1.1f), l.soft(on))
        Found(c.name, q, on, Modifier.weight(1f).padding(start = 9.dp))
        if (c.keys.isNotEmpty()) Say(keys(c.keys), l.text(0.92f, l.soft(on)), Modifier.padding(start = 16.dp))
    }
}

private fun Desk.commands(): List<Command> = buildList {
    fun add(name: String, keys: String = "", icon: Line, run: () -> Unit) = add(Command(name, keys, icon, run))
    val p = pane
    val l = p.loc
    val sel = picked()
    if (sel.isNotEmpty() && l == Loc.Bin) {
        add(tr("Restaurar"), icon = Line.LEFT) { restore(sel) }
        add(tr("Eliminar definitivamente"), icon = Line.TRASH) { trash(sel) }
    } else if (sel.isNotEmpty() && l != Loc.Computer) {
        add(tr("Abrir"), "Intro", Line.FILE) { open(sel) }
        if (sel.none { it.isDir }) add(tr("Vista previa"), "Espacio", Line.EYE) { preview(sel) }
        add(tr("Copiar"), "Ctrl+C", Line.FILE) { copy(false, sel) }
        add(tr("Cortar"), "Ctrl+X", Line.FILE) { copy(true, sel) }
        add(if (sel.size == 1) tr("Renombrar…") else tr("Renombrar en lote…"), "F2", Line.EDIT) { rename(sel) }
        add(tr("Mover a la papelera"), "Supr", Line.TRASH) { trash(sel) }
        add(tr("Eliminar definitivamente"), "Mayús+Supr", Line.TRASH) { trash(sel, forever = true) }
        if (sel.all { it.parent == sel[0].parent }) {
            add(tr("Comprimir…"), icon = Line.ARCHIVE) { dialog(io.github.julssvanderhaack.luna.ui.FileDialog.Compress(sel), l.at(sel[0].parent)) }
            add(tr("Cifrar…"), icon = Line.FILE) { dialog(io.github.julssvanderhaack.luna.ui.FileDialog.Encrypt(sel), l.at(sel[0].parent)) }
        }
    }
    if (canPaste()) add(tr("Pegar"), "Ctrl+V", Line.FILE) { paste() }
    add(tr("Copiar la ruta"), "Ctrl+Mayús+C", Line.FILE) { copyPath() }
    add(tr("Propiedades"), "Alt+Intro", Line.FILE) { properties() }
    if (l == Loc.Bin) add(tr("Vaciar papelera"), icon = Line.TRASH) { ask = Ask.EmptyTrash }
    if (l.isFolder) {
        add(tr("Nueva carpeta"), "Ctrl+Mayús+N", Line.FOLDER) { create(true) }
        add(tr("Nuevo archivo vacío"), icon = Line.FILE) { create(false) }
    }
    add(tr("Seleccionar todo"), "Ctrl+A", Line.CHECK) { selectAll() }
    add(tr("Invertir la selección"), "Ctrl+Mayús+I", Line.CHECK) { invert() }
    vm.undos.lastOrNull()?.let { u -> add(tr("Deshacer %1", u.label), "Ctrl+Z", Line.RECENT) { vm.undo() } }
    vm.redos.lastOrNull()?.let { u -> add(tr("Rehacer %1", u.label), "Ctrl+Y", Line.RECENT) { vm.redo() } }
    add(tr("Ir a una carpeta…"), "Ctrl+P", Line.FOLDER) { ask = Ask.Jump }
    add(tr("Escribir la ruta"), "Ctrl+L", Line.EDIT) { typePath() }
    add(tr("Buscar archivos o texto"), "Ctrl+F", Line.SEARCH) { search() }
    if (p.back.isNotEmpty()) add(tr("Atrás"), "Alt+←", Line.LEFT) { back() }
    if (p.forward.isNotEmpty()) add(tr("Adelante"), "Alt+→", Line.RIGHT) { forward() }
    if (parent(l) != null) add(tr("Carpeta superior"), "Alt+↑", Line.UP) { up() }
    add(tr("Carpeta personal"), "Alt+Inicio", Line.HOME) { go(Loc.Local(homeDir)) }
    for ((name, loc) in listOf(tr("Este equipo") to Loc.Computer, tr("Recientes") to Loc.Media(Category.RECENT), tr("Destacados") to Loc.Labelled(null), tr("Papelera") to Loc.Bin) + collections.map { it.first to Loc.Media(it.second) }) {
        if (l.key != loc.key) add(tr("Ir a «%1»", name), icon = placeIcon(loc)) { go(loc) }
    }
    add(tr("Conectar a un servidor…"), icon = Line.NETWORK) { vm.open(Route.EditServer(null)) }
    add(tr("Compartir este móvil"), icon = Line.PHONE) { vm.open(Route.PhoneServer) }
    if (l.isFolder) add(if (vm.isFavorite(l)) tr("Quitar de marcadores") else tr("Añadir a marcadores"), "Ctrl+D", Line.BOOKMARK) { vm.toggleFavorite(l) }
    add(tr("Actualizar"), "F5", Line.RECENT) { refresh() }
    add(tr("Pestaña nueva"), "Ctrl+T", Line.PLUS) { vm.newTab() }
    if (tab.pinned) add(tr("Desfijar la pestaña"), icon = Line.PIN) { vm.pinTab(vm.tabIndex) }
    else {
        add(tr("Fijar la pestaña"), icon = Line.PIN) { vm.pinTab(vm.tabIndex) }
        add(tr("Cerrar la pestaña"), "Ctrl+W", Line.CLOSE) { vm.closeTab(vm.tabIndex) }
    }
    if (vm.canReopen) add(tr("Recuperar la última pestaña cerrada"), "Ctrl+Mayús+T", Line.RECENT) { vm.reopenTab() }
    if (vm.tabs.withIndex().any { (i, t) -> i != vm.tabIndex && !t.pinned }) add(tr("Cerrar las demás pestañas"), icon = Line.CLOSE) { vm.closeOthers(vm.tabIndex) }
    vm.newWindow?.let { add(tr("Ventana nueva"), "Ctrl+N", Line.DESKTOP, it) }
    add(tr("Guardar espacio de trabajo…"), icon = Line.BOOKMARK) { ask = Ask.Workspace }
    vm.workspaces.forEach { w -> add(tr("Abrir el espacio de trabajo «%1»", w.name), icon = Line.SPLIT) { vm.openWorkspace(w) } }
    vm.workspaces.forEach { w -> add(tr("Eliminar el espacio de trabajo «%1»", w.name), icon = Line.TRASH) { vm.deleteWorkspace(w.name) } }
    DeskView.entries.forEachIndexed { i, v -> if (v != p.view) add(tr("Vista: %1", v.label), "Ctrl+${i + 1}", v.icon) { show(v) } }
    add(if (tab.panes.size > 1) tr("Dejar un solo panel") else tr("Dividir la vista"), "F3", Line.SPLIT) { split() }
    tab.other?.loc?.let { o ->
        add(tr("Pasar al otro panel"), "F6", Line.SPLIT) { otherPane() }
        if (o.isFolder && l.isFolder && o != l) add(tr("Comparar las dos carpetas"), icon = Line.SPLIT) { vm.open(Route.Compare(l, o)) }
    }
    val s = settings
    add(if (s.desk.sidebar) tr("Esconder la barra lateral") else tr("Mostrar la barra lateral"), "F9", Line.SIDEBAR) { toggleSide() }
    add(if (s.showHidden) tr("Esconder los archivos ocultos") else tr("Mostrar archivos ocultos"), "Ctrl+H", Line.EYE) { vm.setShowHidden(!s.showHidden) }
    add(if (s.folderSizes) tr("Dejar de medir lo que ocupan las carpetas") else tr("Ver lo que ocupan las carpetas"), icon = Line.FOLDER) { vm.setFolderSizes(!s.folderSizes) }
    add(tr("Iconos más grandes"), "Ctrl++", Line.PLUS) { zoom(1) }
    add(tr("Iconos más pequeños"), "Ctrl+−", Line.MINUS) { zoom(-1) }
    if (l.isFolder) add(tr("Qué ocupa espacio"), icon = Line.DRIVE) { vm.open(Route.Usage(l)) }
    if (l is Loc.Local) add(tr("Buscar duplicados…"), icon = Line.SEARCH) { vm.open(Route.Duplicates(listOf(l.path))) }
    add(tr("Historial de operaciones"), icon = Line.RECENT) { history() }
    add(tr("Claves OpenPGP"), icon = Line.FILE) { vm.open(Route.Keys) }
    add(tr("Temas"), icon = Line.EYE) { vm.open(Route.Themes) }
    add(tr("Ajustes"), "Ctrl+,", Line.GEAR) { vm.open(Route.Settings) }
    add(tr("Atajos de teclado"), icon = Line.GEAR) { vm.open(Route.Shortcuts) }
    add(tr("Acerca de Luna"), icon = Line.FILE) { ask = Ask.About }
}

// ---- small ones ----

@Composable
fun WorkspaceDialog(desk: Desk) {
    val vm = desk.vm
    val close = { desk.ask = null }
    var name by remember { mutableStateOf(vm.workspace.orEmpty()) }
    val focus = remember { FocusRequester() }
    fun save() {
        if (name.isBlank()) return
        close()
        vm.saveWorkspace(name.trim())
    }
    DeskDialog(close, { Say(tr("Guardar espacio de trabajo"), look.text(1.15f, bold = true)) }, {
        OutlineButton(tr("Guardar"), ::save, primary = true, enabled = name.isNotBlank())
        OutlineButton(tr("Cancelar"), close)
    }) {
        Column {
            TakeKeyboard(focus)
            Say(tr("Las pestañas y las carpetas que tienes abiertas, para volver a ellas cuando quieras."), look.text(color = look.muted), Modifier.padding(bottom = 12.dp), lines = 3)
            DeskField(
                name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus), hint = tr("Nombre"), keyboard = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                actions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
            )
            if (vm.workspaces.any { it.name == name.trim() }) Say(tr("Ya hay uno que se llama así: lo sustituye."), look.text(0.92f, look.yellow), Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun AboutDialog(desk: Desk) {
    val l = look
    val c = desk.context
    val version = remember { runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull().orEmpty() }
    fun web(url: String) = runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    DeskDialog({ desk.ask = null }, null, { OutlineButton(tr("Cerrar"), { desk.ask = null }, primary = true) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_luna), null, Modifier.size(84.dp))
            Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Say("Luna $version", l.text(1.3f, bold = true))
                Say(tr("El explorador de archivos, en el móvil y en el escritorio."), l.text(), lines = 3)
                Say(tr("Software libre, con licencia GPL-3.0."), l.text(color = l.muted), lines = 2)
                DeskLink("github.com/julssvanderhaack/luna-android", { web("https://github.com/julssvanderhaack/luna-android") })
                DeskLink("github.com/julssvanderhaack/luna", { web("https://github.com/julssvanderhaack/luna") })
            }
        }
    }
}

// ---- transfers ----

/** What's being copied, with its chart, hanging from the ring at the top or from the note at the foot. */
@Composable
fun TransfersPanel(desk: Desk) {
    val l = look
    val ops = busyWith(desk).filter { it.progress.value.bytes }
    LaunchedEffect(ops.isEmpty()) { if (ops.isEmpty()) desk.closeTransfers() }
    if (ops.isEmpty()) return
    val density = LocalDensity.current
    val at = desk.transfersBelow ?: desk.transfersAt
    val beat by desk.vm.operations.beat.collectAsStateWithLifecycle()
    // clicking anywhere else puts it away
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { desk.closeTransfers() } }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = minOf((400.dp * l.k).coerceIn(320.dp, 560.dp), maxWidth - 16.dp)
            val (left, right, top, bottom) = with(density) { listOf(at.left - desk.window.left, at.right - desk.window.left, at.top - desk.window.top, at.bottom - desk.window.top).map { it.toDp() } }
            val x = (if ((left + right) / 2 > maxWidth / 2) right - w else left).coerceIn(8.dp, maxOf(8.dp, maxWidth - w - 8.dp))
            val above = desk.transfersBelow != null
            Box(
                Modifier.align(if (above) Alignment.BottomStart else Alignment.TopStart).offset(x, if (above) top - maxHeight - 4.dp else bottom + 4.dp).width(w)
                    .heightIn(max = (if (above) top else maxHeight - bottom) - 16.dp).pointerInput(Unit) { detectTapGestures { } }
                    .shadow(8.dp, l.shape).clip(l.shape).background(l.surface).border(1.dp, l.border, l.shape).padding(12.dp),
            ) {
                ScrollBox {
                    Column {
                        ops.forEachIndexed { i, op ->
                            if (i > 0) Rule(Modifier.padding(vertical = 8.dp))
                            OperationCard(op, beat)
                        }
                    }
                }
            }
        }
    }
}
