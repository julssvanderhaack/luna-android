package io.github.julssvanderhaack.luna.ui.desk

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import io.github.julssvanderhaack.luna.fs.Archives
import io.github.julssvanderhaack.luna.fs.Category
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.Images
import io.github.julssvanderhaack.luna.fs.LocalVfs
import io.github.julssvanderhaack.luna.fs.MediaInfo
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.Renaming
import io.github.julssvanderhaack.luna.fs.SortBy
import io.github.julssvanderhaack.luna.fs.Tag
import io.github.julssvanderhaack.luna.fs.Volume
import io.github.julssvanderhaack.luna.fs.VolumeType
import io.github.julssvanderhaack.luna.remote.Found
import io.github.julssvanderhaack.luna.remote.Protocol
import io.github.julssvanderhaack.luna.settings.DeskSettings
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.theme.ResolvedPalette
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.FileActions
import io.github.julssvanderhaack.luna.ui.FileDialog
import io.github.julssvanderhaack.luna.ui.ImageViewer
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.MainViewModel
import io.github.julssvanderhaack.luna.ui.Opener
import io.github.julssvanderhaack.luna.ui.Previews
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.at
import io.github.julssvanderhaack.luna.ui.copyText
import io.github.julssvanderhaack.luna.ui.encrypted
import io.github.julssvanderhaack.luna.ui.homeDir
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.locFromKey
import io.github.julssvanderhaack.luna.ui.locTitle
import io.github.julssvanderhaack.luna.ui.openEntry
import io.github.julssvanderhaack.luna.ui.path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the side panel shows. */
enum class Side { PLACES, SEARCH, HISTORY }

/** The windows of desktop mode that aren't about files. */
sealed interface Ask {
    data object Jump : Ask
    data object Palette : Ask
    data object Workspace : Ask
    data object EmptyTrash : Ask
    data object About : Ask
}

/** Everything about the window that isn't files: what's open in it, and what its menus and keys do. */
@Stable
class Desk(val vm: MainViewModel, val context: Context) {
    val menus = Menus()

    /** The dialogs about files, and where the ones they're about are. */
    val actions = FileActions()
    var about by mutableStateOf<Loc>(Loc.Computer)
    var ask by mutableStateOf<Ask?>(null)
    var side by mutableStateOf(Side.PLACES)

    /** The panel with what's being copied, hanging from what opened it: the ring above or the note below. */
    var transfers by mutableStateOf(false)
        private set
    var transfersAt by mutableStateOf(Rect.Zero)
    var transfersBelow: Rect? = null
        private set

    fun toggleTransfers(from: Rect? = null) {
        transfersBelow = from
        transfers = !transfers
    }

    fun closeTransfers() {
        transfers = false
    }

    /** Which list of the path bar is open, if any: see [PathBar]. */
    var pathList by mutableStateOf<Int?>(null)

    /** The «Buscar» panel. */
    val finder = Finder(this)

    /** Text fields that have the keyboard now: then letters are for them. */
    var typing by mutableIntStateOf(0)

    /** Something else has it, reached with the tabulator: Intro and the arrows are for that. */
    var elsewhere = false

    /** What's over the window (a preview, a list of commands) gets the keys first. */
    var overKeys: ((android.view.KeyEvent) -> Boolean)? = null

    /** The rubber band of each pane. */
    val bands = ArrayList<Band>()

    val drag = Drag(this)

    /** The window, in its own coordinates. */
    var window = Rect.Zero

    /** Takes the keyboard back to the files, out of whatever field had it. */
    var keyboardHome: () -> Unit = {}

    /** What the view that's on screen says about itself, for the keys. */
    class Sight(
        val rows: List<FileEntry>,
        /** How many there are in a line, and lines on a page. */
        val across: Int,
        val page: Int,
        /** The lines go down and follow each other to the right (the compact view). */
        val sideways: Boolean = false,
        /** Where each group starts, if there are headings. */
        val breaks: List<Int>? = null,
        /** How deep each row of the tree is. */
        val depths: List<Int>? = null,
        val columns: Boolean = false,
    )

    val sights = HashMap<Int, Sight>()

    val tab get() = vm.tab
    val pane get() = tab.pane
    val settings get() = vm.settings.value

    fun sight(p: Pane = pane) = sights[p.id] ?: Sight(p.entries, 1, 10)

    fun picked(p: Pane = pane): List<FileEntry> {
        val rows = sight(p).rows
        return rows.filter { it.path in p.selected }.ifEmpty { (p.entries + p.kids.values.flatten()).filter { it.path in p.selected } }.distinctBy { it.path }
    }

    fun title(l: Loc) = when {
        l is Loc.Remote && l.path.length > 1 -> Paths.name(l.path)
        l is Loc.Local && l.path == "/" -> tr("Raíz (/)")
        else -> locTitle(vm, l)
    }

    /** The places of every day, as the side panel and the path bar list them. */
    fun usualPlaces(): List<Stop> = buildList {
        add(Stop(tr("Carpeta personal"), Loc.Local(homeDir)))
        listOf(
            "Documents" to tr("Documentos"), "Download" to tr("Descargas"), "Music" to tr("Música"),
            "Pictures" to tr("Imágenes"), "Movies" to tr("Vídeos"), "DCIM" to tr("Cámara"),
        ).filter { java.io.File(homeDir, it.first).isDirectory }.forEach { (dir, name) -> add(Stop(name, Loc.Local("$homeDir/$dir"))) }
        add(Stop(tr("Recientes"), Loc.Media(Category.RECENT)))
        add(Stop(tr("Destacados"), Loc.Labelled(null)))
    }

    /** As it's typed in the path bar: a path, or a server's address. */
    fun address(l: Loc): String = when (l) {
        is Loc.Local -> l.path
        is Loc.Remote -> vm.luna.servers.find(l.serverId)?.let { it.url.trimEnd('/') + l.path }.orEmpty()
        else -> ""
    }

    fun typePath() {
        pathList = null
        pane.typing = true
    }

    /** Where [text] says: a path (from here, if it doesn't say from where), or a server. */
    fun goAddress(text: String) {
        val t = text.trim()
        val here = pane.loc
        val url = ADDRESS.find(t)
        when {
            t.isEmpty() -> {}
            url != null -> goServer(url)
            // in a server, a path is one of that server's
            here is Loc.Remote -> go(here.copy(path = if (t.startsWith("/")) t else Paths.join(here.path, t)))
            else -> {
                val path = when {
                    t == "~" || t.startsWith("~/") -> homeDir + t.drop(1)
                    t.startsWith("/") -> t
                    else -> Paths.join(here.path.ifEmpty { homeDir }, t)
                }
                val f = java.io.File(path).let { runCatching { it.canonicalFile }.getOrDefault(it) }
                if (f.isDirectory) go(Loc.Local(f.path)) else if (f.exists()) vm.reveal(Loc.Local(f.parent ?: "/"), f.path) else vm.say(tr("No existe «%1»", t))
            }
        }
    }

    /** One of yours, if it's the same; otherwise it's a new one, half filled in. */
    private fun goServer(m: MatchResult) {
        val scheme = m.groupValues[1].lowercase()
        val protocol = Protocol.entries.firstOrNull { it.scheme == scheme } ?: Protocol.SFTP
        val (user, host) = m.groupValues[2] to m.groupValues[3]
        val port = m.groupValues[4].toIntOrNull()
        val path = m.groupValues[5]
        val share = if (protocol == Protocol.SMB) path.trim('/').substringBefore('/') else ""
        val s = vm.luna.servers.servers.value.firstOrNull {
            it.protocol == protocol && it.host.equals(host, true) && it.port == (port ?: protocol.defaultPort) && (user.isEmpty() || it.user == user) && (share.isEmpty() || it.share.equals(share, true))
        }
        if (s == null) vm.open(Route.EditServer(null, Found(host, protocol, host, port ?: protocol.defaultPort, user)))
        else go(Loc.Remote(s.id, if (share.isEmpty()) path.trimEnd('/') else path.trim('/').removePrefix(share)))
    }

    // ---- going places ----

    fun focus(i: Int) {
        if (i in tab.panes.indices && tab.active != i) tab.active = i
    }

    fun go(l: Loc) = vm.browse(l)
    fun goNewTab(l: Loc) = vm.newTab(Route.Browse(l), behind = true)

    /** In the other pane, opening it if there's only one. */
    fun goOther(l: Loc) {
        if (tab.panes.size == 1) split(l) else tab.other?.go(l)
        tab.active = 1 - tab.active
    }

    fun split(l: Loc? = null) {
        if (tab.panes.size > 1) {
            // the one with the keyboard stays
            val keep = pane
            tab.panes.removeAll { it !== keep }
            tab.active = 0
        } else tab.panes.add(Pane(l ?: pane.loc, pane.view))
        vm.remember()
    }

    fun otherPane() {
        if (tab.panes.size > 1) tab.active = 1 - tab.active
    }

    fun parent(l: Loc): Loc? = when (l) {
        Loc.Computer -> null
        is Loc.Local -> {
            val vol = vm.luna.volumes.of(l.path)
            if (l.path == "/" || vol?.path == l.path) Loc.Computer else l.copy(path = Paths.parent(l.path))
        }
        is Loc.Remote -> if (l.path == "/" || l.path.isEmpty()) Loc.Computer else l.copy(path = Paths.parent(l.path))
        else -> Loc.Computer
    }

    fun up() = parent(pane.loc)?.let(::go) ?: Unit

    fun back() {
        vm.clearSelection()
        pane.goBack()
        vm.remember()
    }

    fun forward() {
        pane.goForward()
        vm.remember()
    }

    // ---- how it looks ----

    fun show(v: DeskView) {
        pane.view = v
        vm.setDesk { it.copy(view = v) }
        vm.remember()
    }

    fun zoom(d: Int) = vm.setDesk { s ->
        if (pane.view == DeskView.ICONS) s.copy(iconZoom = (s.iconZoom + d).coerceIn(DeskSettings.ICON_SIZES.indices)) else s.copy(listZoom = (s.listZoom + d).coerceIn(DeskSettings.LIST_SIZES.indices))
    }

    fun toggleSide(which: Side = side) {
        val on = settings.desk.sidebar && side == which
        side = which
        vm.setDesk { it.copy(sidebar = !on) }
    }

    fun history() {
        side = Side.HISTORY
        if (!settings.desk.sidebar) vm.setDesk { it.copy(sidebar = true) }
    }

    fun search() {
        side = Side.SEARCH
        finder.focus++
        if (!settings.desk.sidebar) vm.setDesk { it.copy(sidebar = true) }
    }

    // ---- doing things with what's picked ----

    /**
     * Opens what's picked: folders here (or each in a tab, if there are several), files with Luna
     * or their app. [among] are the ones to go through with the arrows, if they're shown by Luna.
     */
    fun open(list: List<FileEntry> = picked(), newTab: Boolean = false, where: Loc = pane.loc, among: List<FileEntry> = sight().rows) {
        if (list.isEmpty() || where == Loc.Bin) return
        val dirs = list.filter { it.isDir }
        if (dirs.isNotEmpty()) {
            if (dirs.size == 1 && list.size == 1 && !newTab) go(where.at(dirs[0].path)) else dirs.take(20).forEach { goNewTab(where.at(it.path)) }
            return
        }
        about = where
        if (list.size == 1) openEntry(vm, context, where, list[0], among.filter { !it.isDir }, actions)
        else if (list.all { Previews.canShow(it) || ImageViewer.canShow(it) }) preview(list, where, among)
        else vm.localFiles(where, list) { files -> files.take(10).forEach { Opener.open(context, it) } }
    }

    /** The space bar: a look at what's picked, and with the arrows, at the rest. */
    fun preview(list: List<FileEntry> = picked(), where: Loc = pane.loc, among: List<FileEntry> = sight().rows) {
        val e = list.firstOrNull() ?: return
        if (e.isDir) return
        // one picked: the whole folder can be gone through; several: just those
        val all = (if (list.size > 1) list else among).filter { !it.isDir && (Previews.canShow(it) || ImageViewer.canShow(it)) }
        if (e in all) vm.open(Route.Preview(where, all, all.indexOf(e))) else vm.say(tr("Luna no tiene vista previa para «%1»", e.name))
    }

    fun copy(cut: Boolean, list: List<FileEntry> = picked(), where: Loc = pane.loc) {
        if (list.isNotEmpty() && where != Loc.Bin && where != Loc.Computer) vm.copy(where, list, cut)
    }

    fun canPaste(l: Loc = pane.loc) = l.isFolder && (vm.clip.value != null || vm.copiedOutside())

    fun paste(into: Loc = pane.loc) {
        if (canPaste(into)) vm.paste(into)
    }

    fun copyPath(paths: List<String> = picked().map { it.path }.ifEmpty { listOf(pane.loc.path) }) {
        val text = paths.filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { return }
        copyText(context, text)
        vm.say(if (paths.size > 1) tr("Rutas copiadas") else tr("Ruta copiada"))
    }

    /** One, in its place in the list ([found]: it isn't in one, so in a dialog); several, all at once. */
    fun rename(list: List<FileEntry> = picked(), where: Loc = pane.loc, found: Boolean = false) {
        when {
            list.isEmpty() || where == Loc.Bin || where == Loc.Computer -> {}
            list.size > 1 -> dialog(FileDialog.BatchRename(list), where)
            found -> dialog(FileDialog.Rename(list[0]), where)
            else -> {
                pane.pick(list[0].path)
                pane.renaming = list[0].path
            }
        }
    }

    fun commitRename(e: FileEntry, name: String) {
        pane.renaming = null
        keyboardHome()
        val n = name.trim()
        if (n == e.name || n.isEmpty()) return
        Renaming.invalid(n)?.let { return vm.say(it) }
        vm.rename(pane.loc.at(e.parent), e, n)
    }

    fun trash(list: List<FileEntry> = picked(), forever: Boolean = false, where: Loc = pane.loc) {
        if (list.isEmpty() || where == Loc.Computer) return
        if (where == Loc.Bin) return dialog(FileDialog.Purge(list.mapNotNull { vm.bin[it.path] }), where)
        if (!forever && vm.canTrash(where, list)) vm.delete(where, list) else dialog(FileDialog.Delete(list), where)
    }

    fun restore(list: List<FileEntry> = picked()) = list.mapNotNull { vm.bin[it.path] }.takeIf { it.isNotEmpty() }?.let { vm.restore(it) }

    fun create(folder: Boolean) {
        val p = pane
        if (!p.loc.isFolder) return
        // made straight away with a name to change, like on the desktop
        vm.create(p.loc, if (folder) tr("Carpeta nueva") else tr("Archivo nuevo.txt"), folder, exact = false) { path ->
            p.expected = setOf(path)
            p.naming = path
        }
    }

    fun properties(list: List<FileEntry> = picked(), where: Loc = pane.loc) {
        dialog(FileDialog.Properties(list.ifEmpty { if (where.isFolder) listOf(folderEntry(where)) else return }), where)
    }

    fun folderEntry(l: Loc) = FileEntry(Paths.name(l.path), l.path, true, 0, if (l is Loc.Local) java.io.File(l.path).lastModified() else 0)

    fun dialog(d: FileDialog, where: Loc = pane.loc) {
        about = where
        actions.dialog = d
    }

    fun selectAll() {
        val rows = sight().rows
        pane.pick(rows.map { it.path }.toSet(), pane.current ?: rows.firstOrNull()?.path)
    }

    fun invert() = pane.pick(sight().rows.map { it.path }.toSet() - pane.selected)

    fun refresh() {
        pane.attempt++
        vm.luna.sizes.stale()
        vm.reloadVolumes()
    }

    // ---- menus ----

    /** What can be done with what's picked. */
    fun itemMenu(p: Pane = pane): MenuBuilder.() -> Unit = {
        val sel = picked(p)
        val loc = p.loc
        val first = sel.firstOrNull()
        when {
            first == null -> backMenu(p)()
            loc == Loc.Bin -> {
                item(tr("Restaurar")) { restore(sel) }
                item(tr("Eliminar definitivamente")) { trash(sel) }
                sep()
                item(tr("Propiedades"), "Alt+Intro") { properties(sel) }
            }
            loc == Loc.Computer -> driveMenu(sel)
            else -> filesMenu(sel, loc)
        }
    }

    private fun MenuBuilder.driveMenu(sel: List<FileEntry>) {
        folderItems(sel, Loc.Computer)
        sep()
        item(tr("Copiar ruta"), "Ctrl+Mayús+C") { copyPath(sel.map { it.path }) }
        if (sel.size == 1) {
            bookmarkItem(Loc.Local(sel[0].path))
            vm.volumes.value.firstOrNull { it.path == sel[0].path && it.type != VolumeType.INTERNAL }?.let { v -> item(tr("Expulsar")) { eject(v) } }
        }
        sep()
        item(tr("Propiedades"), "Alt+Intro") { properties(sel) }
    }

    private fun MenuBuilder.folderItems(dirs: List<FileEntry>, loc: Loc) {
        item(tr("Abrir"), "Intro") { open(dirs, where = loc) }
        item(tr("Abrir en pestaña nueva"), "Ctrl+Intro") { open(dirs, newTab = true, where = loc) }
        val dir = dirs.singleOrNull() ?: return
        item(tr("Abrir en el otro panel")) { goOther(loc.at(dir.path)) }
        item(tr("Qué ocupa espacio")) { vm.open(Route.Usage(loc.at(dir.path))) }
        if (loc !is Loc.Remote) item(tr("Buscar duplicados…")) { vm.open(Route.Duplicates(listOf(dir.path))) }
    }

    /** For [sel], which are in [loc]; [found]: they come from a search, not from the folder that's open. */
    fun MenuBuilder.filesMenu(sel: List<FileEntry>, loc: Loc, found: Boolean = false) {
        if (sel.isEmpty()) return
        val remote = loc is Loc.Remote
        val one = sel.singleOrNull()
        val dirs = sel.count { it.isDir }
        val parent = loc.at(sel[0].parent)
        val together = sel.all { it.parent == sel[0].parent }
        if (dirs == sel.size) folderItems(sel, loc) else {
            // what opening it does, in the case of a program
            item(if (one?.ext == "apk") tr("Instalar") else tr("Abrir"), "Intro") { if (found) open(sel, where = loc, among = finder.entries()) else open(sel, where = loc) }
            if (dirs == 0) {
                if (one != null && (Previews.canShow(one) || ImageViewer.canShow(one))) item(tr("Vista previa"), "Espacio") { if (found) preview(sel, loc, finder.entries()) else preview(sel, loc) }
                item(tr("Abrir con…")) { vm.localFiles(loc, sel) { files -> Opener.open(context, files.first(), chooser = true) } }
                if (one != null) item(tr("Abrir como…")) { dialog(FileDialog.OpenAs(one), loc) }
                item(tr("Compartir")) { vm.localFiles(loc, sel) { Opener.share(context, it) } }
                if (remote) item(tr("Descargar en el móvil")) { vm.download(loc, sel) }
            }
        }
        if (one != null && (found || !loc.isFolder)) item(tr("Mostrar en la carpeta")) { vm.reveal(loc, one.path) }
        if (!remote && sel.all { Images.canEdit(it) }) sub(tr("Imagen")) {
            item(tr("Girar a la izquierda")) { vm.rotate(loc, sel, 270) }
            item(tr("Girar a la derecha")) { vm.rotate(loc, sel, 90) }
            sep()
            item(tr("Reducir tamaño…")) { dialog(FileDialog.Resize(sel), loc) }
            item(tr("Convertir a…")) { dialog(FileDialog.Convert(sel), loc) }
        }
        sep()
        item(tr("Cortar"), "Ctrl+X") { copy(true, sel, loc) }
        item(tr("Copiar"), "Ctrl+C") { copy(false, sel, loc) }
        if (one != null && one.isDir) item(tr("Pegar dentro"), on = canPaste(loc.at(one.path))) { paste(loc.at(one.path)) }
        item(tr("Copiar ruta"), "Ctrl+Mayús+C") { copyPath(sel.map { it.path }) }
        if (!remote) {
            val labels = vm.labels.value
            val starred = sel.all { labels.isStarred(it.path) }
            item(if (starred) tr("Quitar de destacados") else tr("Destacar")) { vm.star(sel, !starred) }
            sub(tr("Etiqueta")) {
                val now = sel.map { labels.tagOf(it.path) }.distinct()
                Tag.entries.forEach { t -> dot(t.label, vm.palette.value.tag(t), now.singleOrNull() == t) { vm.tag(sel, t) } }
                sep()
                item(tr("Quitar etiqueta"), on = now.any { it != null }) { vm.tag(sel, null) }
            }
        }
        sep()
        sub(tr("Mover a")) { transferMenu(sel, loc, true) }
        sub(tr("Copiar a")) { transferMenu(sel, loc, false) }
        sep()
        if (one != null || together) item(if (one != null) tr("Renombrar…") else tr("Renombrar en lote…"), "F2") { rename(sel, loc, found) }
        if (vm.canTrash(loc, sel)) item(tr("Mover a la papelera"), "Supr") { trash(sel, where = loc) }
        item(tr("Eliminar definitivamente"), "Mayús+Supr") { trash(sel, forever = true, where = loc) }
        sep()
        if (sel.all { !it.isDir && Archives.canOpen(it.name) }) {
            item(tr("Extraer aquí")) { vm.extract(loc, sel) }
            item(tr("Extraer en…")) { dialog(FileDialog.ExtractTo(sel), parent) }
        }
        if (together) item(tr("Comprimir…")) { dialog(FileDialog.Compress(sel), parent) }
        if (one != null && one.encrypted) item(tr("Descifrar aquí")) { dialog(FileDialog.Decrypt(one), parent) }
        else if (together) item(if (sel.size > 1 || dirs > 0) tr("Comprimir y cifrar…") else tr("Cifrar…")) { dialog(FileDialog.Encrypt(sel), parent) }
        if (one != null && one.isDir) bookmarkItem(loc.at(one.path))
        if (dirs == 2 && sel.size == 2) item(tr("Comparar las dos carpetas")) { vm.open(Route.Compare(loc.at(sel[0].path), loc.at(sel[1].path))) }
        sep()
        item(tr("Propiedades"), "Alt+Intro") { properties(sel, loc) }
    }

    private fun MenuBuilder.bookmarkItem(l: Loc) {
        if (vm.isFavorite(l)) item(tr("Quitar de marcadores")) { vm.toggleFavorite(l) } else item(tr("Añadir a marcadores")) { vm.toggleFavorite(l) }
    }

    /** The usual places, and any other. */
    private fun MenuBuilder.transferMenu(sel: List<FileEntry>, from: Loc, move: Boolean) {
        fun to(l: Loc) = vm.transfer(vm.vfsIdOf(from), sel, vm.vfsIdOf(l), l.path, move)
        tab.other?.loc?.takeIf { it.isFolder }?.let { l -> item(tr("El otro panel (%1)", title(l)), icon = Line.SPLIT) { to(l) } }
        item(tr("Descargas"), icon = Line.DOWNLOADS) { to(Loc.Local("$homeDir/Download")) }
        item(tr("Documentos"), icon = Line.DOCUMENTS) { to(Loc.Local("$homeDir/Documents")) }
        sep()
        vm.volumes.value.forEach { v -> item(v.label, icon = driveIcon(v.type)) { to(Loc.Local(v.path)) } }
        val marks = settings.favorites.mapNotNull { locFromKey(it) }.filter { it.isFolder }
        if (marks.isNotEmpty()) sep()
        marks.take(12).forEach { l -> item(title(l), icon = Line.BOOKMARK) { to(l) } }
        sep()
        item(tr("Otra carpeta…")) { dialog(FileDialog.Pick(sel, move), from) }
    }

    fun pathMenu(): MenuBuilder.() -> Unit = {
        val l = pane.loc
        if (l.isFolder) item(tr("Copiar la ruta")) { copyPath(listOf(address(l))) }
        item(tr("Escribir la ruta"), "Ctrl+L") { typePath() }
        sep()
        backMenu()()
    }

    /** The folder's own menu: in the empty part of a list and in the path bar. */
    fun backMenu(p: Pane = pane): MenuBuilder.() -> Unit = {
        val l = p.loc
        if (l == Loc.Bin) {
            item(tr("Vaciar papelera"), on = p.entries.isNotEmpty()) { ask = Ask.EmptyTrash }
            item(tr("Actualizar"), "F5") { refresh() }
        } else {
            undoItems()
            sep()
            if (l.isFolder) {
                item(tr("Nueva carpeta"), "Ctrl+Mayús+N") { create(true) }
                item(tr("Nuevo archivo vacío")) { create(false) }
                item(tr("Pegar"), "Ctrl+V", on = canPaste(l)) { paste(l) }
                sep()
                item(tr("Copiar ruta de la carpeta")) { copyPath(listOf(l.path)) }
                item(tr("Qué ocupa espacio")) { vm.open(Route.Usage(l)) }
                if (l is Loc.Local) item(tr("Buscar duplicados…")) { vm.open(Route.Duplicates(listOf(l.path))) }
                val other = tab.panes.firstOrNull { it !== p }?.loc?.takeIf { it.isFolder && it != l }
                if (other != null) item(tr("Comparar con el otro panel…")) { vm.open(Route.Compare(l, other)) }
                else item(tr("Comparar con otra carpeta…")) { vm.open(Route.Compare(l, null)) }
            }
            item(tr("Seleccionar todo"), "Ctrl+A") { selectAll() }
            item(tr("Actualizar"), "F5") { refresh() }
            sep()
            sub(tr("Vista")) { viewItems() }
            orderItems()
            check(tr("Mostrar archivos ocultos"), settings.showHidden, "Ctrl+H") { vm.setShowHidden(!settings.showHidden) }
            if (l.isFolder) {
                sep()
                if (!vm.isFavorite(l)) item(tr("Añadir carpeta a marcadores"), "Ctrl+D") { vm.toggleFavorite(l) }
                if (l is Loc.Remote) item(tr("Desconectar")) { disconnect(l.serverId) }
                item(tr("Propiedades de la carpeta")) { properties(emptyList()) }
            }
        }
    }

    val collections = listOf(
        tr("Todas las fotos") to Category.IMAGES, tr("Todos los vídeos") to Category.VIDEOS, tr("Toda la música") to Category.AUDIO,
        tr("Todos los documentos") to Category.DOCUMENTS, tr("Todos los comprimidos") to Category.ARCHIVES, tr("Instaladores APK") to Category.APKS,
    )

    /** What's inside [e], in a word, for the status bar. */
    suspend fun factOf(e: FileEntry): String? = withContext(Dispatchers.IO) { MediaInfo.brief(java.io.File(e.path), e.kind) }

    fun disconnect(id: String) {
        vm.disconnect(id)
        vm.tabs.forEach { t -> t.panes.forEach { p -> if ((p.loc as? Loc.Remote)?.serverId == id) p.go(Loc.Computer) } }
    }

    fun MenuBuilder.undoItems() {
        item(vm.undos.lastOrNull()?.let { tr("Deshacer %1", it.label) } ?: tr("Deshacer"), "Ctrl+Z", on = vm.undos.isNotEmpty()) { vm.undo() }
        item(vm.redos.lastOrNull()?.let { tr("Rehacer %1", it.label) } ?: tr("Rehacer"), "Ctrl+Y", on = vm.redos.isNotEmpty()) { vm.redo() }
    }

    fun MenuBuilder.viewItems() = DeskView.entries.forEachIndexed { i, v -> pick(v.label, pane.view == v, "Ctrl+${i + 1}") { show(v) } }

    fun MenuBuilder.orderItems() {
        val s = settings
        sub(tr("Ordenar por")) {
            listOf(SortBy.NAME to tr("Nombre"), SortBy.SIZE to tr("Tamaño"), SortBy.TYPE to tr("Tipo"), SortBy.DATE to tr("Fecha de modificación")).forEach { (by, name) ->
                pick(name, s.sort.by == by) { vm.setSort(s.sort.copy(by = by)) }
            }
            sep()
            check(tr("Descendente"), s.sort.descending) { vm.setSort(s.sort.copy(descending = !s.sort.descending)) }
            check(tr("Carpetas primero"), s.sort.foldersFirst) { vm.setSort(s.sort.copy(foldersFirst = !s.sort.foldersFirst)) }
        }
        // only the icons have headings, as on the desktop
        if (pane.view == DeskView.ICONS) sub(tr("Agrupar por")) {
            val media = (pane.loc as? Loc.Media)?.category?.media == true
            listOf(GroupBy.NONE to tr("Sin agrupar"), GroupBy.TYPE to tr("Tipo"), GroupBy.DATE to tr("Fecha de modificación"), GroupBy.MONTH to tr("Meses")).forEach { (g, name) ->
                pick(name, (if (media) s.groupMedia else s.group) == g) { if (media) vm.setGroupMedia(g) else vm.setGroup(g) }
            }
        }
    }

    fun mainMenu(): MenuBuilder.() -> Unit = {
        val s = settings
        item(tr("Pestaña nueva"), "Ctrl+T") { vm.newTab() }
        item(tr("Ventana nueva"), "Ctrl+N", on = vm.newWindow != null) { vm.newWindow?.invoke() }
        item(tr("Nueva carpeta"), "Ctrl+Mayús+N", on = pane.loc.isFolder) { create(true) }
        sub(tr("Pestañas y espacios de trabajo")) {
            item(tr("Recuperar la pestaña cerrada"), "Ctrl+Mayús+T", on = vm.canReopen) { vm.reopenTab() }
            sep()
            item(tr("Guardar espacio de trabajo…")) { ask = Ask.Workspace }
            sep()
            vm.workspaces.forEach { w -> pick(w.name, vm.workspace == w.name) { vm.openWorkspace(w) } }
            if (vm.workspaces.isNotEmpty()) {
                sep()
                sub(tr("Eliminar")) { vm.workspaces.forEach { w -> item(w.name) { vm.deleteWorkspace(w.name) } } }
            }
        }
        sep()
        undoItems()
        sep()
        sub(tr("Vista")) {
            viewItems()
            sep()
            item(tr("Iconos más grandes"), "Ctrl++") { zoom(1) }
            item(tr("Iconos más pequeños"), "Ctrl+−") { zoom(-1) }
            sep()
            check(tr("Espacio que ocupan las carpetas"), s.folderSizes) { vm.setFolderSizes(!s.folderSizes) }
            check(tr("Vista dividida"), tab.panes.size > 1, "F3") { split() }
            check(tr("Barra lateral"), s.desk.sidebar, "F9") { toggleSide() }
        }
        orderItems()
        check(tr("Mostrar archivos ocultos"), s.showHidden, "Ctrl+H") { vm.setShowHidden(!s.showHidden) }
        sep()
        item(tr("Paleta de comandos…"), "Ctrl+Mayús+P") { ask = Ask.Palette }
        item(tr("Ir a una carpeta…"), "Ctrl+P") { ask = Ask.Jump }
        item(tr("Conectar a un servidor…")) { vm.open(Route.EditServer(null)) }
        sub(tr("Ir a")) {
            item(tr("Recientes")) { go(Loc.Media(Category.RECENT)) }
            item(tr("Destacados")) { go(Loc.Labelled(null)) }
            item(tr("Papelera")) { go(Loc.Bin) }
            sep()
            // wherever they are in the phone
            collections.forEach { (name, c) -> item(name) { go(Loc.Media(c)) } }
        }
        sep()
        item(tr("Historial de operaciones")) { history() }
        item(tr("Ajustes"), "Ctrl+,") { vm.open(Route.Settings) }
        item(tr("Atajos de teclado")) { vm.open(Route.Shortcuts) }
        item(tr("Acerca de Luna")) { ask = Ask.About }
    }

    /** What can be done with a place of the side panel. */
    fun placeMenu(l: Loc, more: MenuBuilder.() -> Unit = {}): MenuBuilder.() -> Unit = {
        item(tr("Abrir")) { go(l) }
        item(tr("Abrir en pestaña nueva")) { goNewTab(l) }
        item(tr("Abrir en el otro panel")) { goOther(l) }
        sep()
        more()
    }

    fun tabMenu(i: Int): MenuBuilder.() -> Unit = {
        val t = vm.tabs[i]
        item(if (t.pinned) tr("Desfijar la pestaña") else tr("Fijar la pestaña")) { vm.pinTab(i) }
        sep()
        item(tr("Cerrar la pestaña"), if (i == vm.tabIndex) "Ctrl+W" else "", on = !t.pinned) { vm.closeTab(i) }
        item(tr("Cerrar las demás pestañas"), on = vm.tabs.withIndex().any { (j, o) -> j != i && !o.pinned }) { vm.closeOthers(i) }
        item(tr("Recuperar la pestaña cerrada"), "Ctrl+Mayús+T", on = vm.canReopen) { vm.reopenTab() }
        sep()
        item(tr("Guardar espacio de trabajo…")) { ask = Ask.Workspace }
    }

    fun eject(v: Volume) {
        vm.say(tr("Android solo deja expulsar «%1» desde sus ajustes de almacenamiento", v.label))
        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    // ---- drag and drop ----

    /** What dropping [list] from [from] on [to] does; null if nothing. */
    fun dropAction(list: List<FileEntry>, from: Loc, to: Loc, copy: Boolean, move: Boolean): Dropping? = when {
        list.isEmpty() || from == Loc.Computer || from == Loc.Bin -> null
        to == Loc.Bin -> Dropping(tr("Mover a la papelera")) { if (vm.canTrash(from, list)) vm.delete(from, list) else dialog(FileDialog.Delete(list), from) }.takeIf { from !is Loc.Remote }
        to is Loc.Labelled -> Dropping(if (to.tag == null) tr("Destacar") else tr("Etiqueta: %1", to.tag.label)) { if (to.tag == null) vm.star(list, true) else vm.tag(list, to.tag) }.takeIf { from !is Loc.Remote }
        !to.isFolder || to.path.isEmpty() -> null
        // on itself, inside itself, or where it already is
        vm.vfsIdOf(from) == vm.vfsIdOf(to) && list.any { it.isDir && Paths.isInside(to.path, it.path) } -> null
        vm.vfsIdOf(from) == vm.vfsIdOf(to) && list.all { it.parent == to.path } && !copy -> null
        else -> {
            // like every file manager: moved inside a drive, copied to another one
            val moves = move || !copy && sameDrive(from, list[0], to)
            Dropping(if (moves) tr("Mover a «%1»", title(to)) else tr("Copiar a «%1»", title(to))) { vm.transfer(vm.vfsIdOf(from), list, vm.vfsIdOf(to), to.path, moves) }
        }
    }

    /** Folders let go over the bookmarks are kept there; anything else isn't. */
    fun dropOnBookmarks(list: List<FileEntry>, from: Loc): Dropping? {
        val dirs = list.filter { it.isDir }.map { from.at(it.path) }.filter { !vm.isFavorite(it) }
        return if (dirs.isEmpty()) null else Dropping(tr("Añadir a marcadores")) { vm.addFavorites(dirs) }
    }

    private fun sameDrive(from: Loc, e: FileEntry, to: Loc): Boolean = when {
        vm.vfsIdOf(from) != vm.vfsIdOf(to) -> false
        vm.vfsIdOf(from) != LocalVfs.id -> true
        else -> vm.luna.volumes.of(e.path)?.path == vm.luna.volumes.of(to.path)?.path
    }

    private companion object {
        val ADDRESS = Regex("^(sftp|ssh|smb|ftps?)://(?:([^@/]*)@)?([^/:]+|\\[[^]]+])(?::(\\d+))?(/.*)?$", RegexOption.IGNORE_CASE)
    }
}

/** What letting go would do, in words, and doing it. */
class Dropping(val says: String, val run: () -> Unit)

val LocalDesk = staticCompositionLocalOf<Desk> { error("Fuera del modo escritorio") }

/** Where the pointer can let go of files, as each piece of the window says it is. */
class DropZone(val key: Any, val at: Rect, val to: Loc?, val bookmarks: Boolean = false)

fun driveIcon(t: VolumeType) = when (t) {
    VolumeType.INTERNAL -> Line.PHONE
    VolumeType.USB -> Line.USB
    VolumeType.SD -> Line.DRIVE
}

/** The icon of a place, for the side panel, the path bar and the menus. */
fun Desk.placeIcon(l: Loc): Line = when (l) {
    Loc.Computer -> Line.COMPUTER
    Loc.Bin -> Line.TRASH
    is Loc.Remote -> Line.NETWORK
    is Loc.Labelled -> if (l.tag == null) Line.STAR else Line.TAG
    is Loc.Media -> when (l.category) {
        Category.RECENT -> Line.RECENT
        Category.CAMERA -> Line.CAMERA
        Category.IMAGES -> Line.PICTURES
        Category.VIDEOS -> Line.VIDEOS
        Category.AUDIO -> Line.MUSIC
        Category.DOCUMENTS -> Line.DOCUMENTS
        Category.APKS -> Line.PACKAGE
        Category.ARCHIVES -> Line.ARCHIVE
    }
    is Loc.Local -> if (l.path == homeDir) Line.HOME else vm.volumes.value.firstOrNull { it.path == l.path }?.let { driveIcon(it.type) } ?: knownFolder(l.path) ?: if (l.path == "/") Line.DRIVE else Line.FOLDER
}

/** The folders every Android phone has, which are drawn with what they're for. */
fun knownFolder(path: String): Line? = when (path.removePrefix("$homeDir/")) {
    "Download" -> Line.DOWNLOADS
    "Documents" -> Line.DOCUMENTS
    "Music" -> Line.MUSIC
    "Pictures" -> Line.PICTURES
    "Movies" -> Line.VIDEOS
    "DCIM", "DCIM/Camera" -> Line.CAMERA
    else -> null
}

/** Folders are cyan, drives yellow and everything else magenta. */
fun Desk.tabColor(l: Loc, p: ResolvedPalette) = when (l) {
    Loc.Computer -> p.yellow
    is Loc.Local -> if (l.path == "/" || vm.volumes.value.any { it.path == l.path }) p.yellow else p.cyan
    is Loc.Remote -> if (l.path == "/" || l.path.isEmpty()) p.yellow else p.cyan
    else -> p.magenta
}
