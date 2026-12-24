package io.github.julssvanderhaack.luna.ui

import android.app.Application
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.julssvanderhaack.luna.Finished
import io.github.julssvanderhaack.luna.LunaApp
import io.github.julssvanderhaack.luna.OperationsService
import io.github.julssvanderhaack.luna.fs.ArchiveFormat
import io.github.julssvanderhaack.luna.fs.Archives
import io.github.julssvanderhaack.luna.fs.Category
import io.github.julssvanderhaack.luna.fs.Compare
import io.github.julssvanderhaack.luna.fs.ContentSearch
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.FileOps
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.Hit
import io.github.julssvanderhaack.luna.fs.ImageFormat
import io.github.julssvanderhaack.luna.fs.Images
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.fs.Labels
import io.github.julssvanderhaack.luna.fs.LocalVfs
import io.github.julssvanderhaack.luna.fs.MediaQueries
import io.github.julssvanderhaack.luna.fs.NeedsException
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.Perms
import io.github.julssvanderhaack.luna.fs.Pgp
import io.github.julssvanderhaack.luna.fs.SearchFilter
import io.github.julssvanderhaack.luna.fs.SortBy
import io.github.julssvanderhaack.luna.fs.SortOrder
import io.github.julssvanderhaack.luna.fs.Tag
import io.github.julssvanderhaack.luna.fs.Tally
import io.github.julssvanderhaack.luna.fs.TextPattern
import io.github.julssvanderhaack.luna.fs.Trash
import io.github.julssvanderhaack.luna.fs.TrashItem
import io.github.julssvanderhaack.luna.fs.Undo
import io.github.julssvanderhaack.luna.fs.Undoer
import io.github.julssvanderhaack.luna.fs.Vfs
import io.github.julssvanderhaack.luna.fs.Visits
import io.github.julssvanderhaack.luna.fs.WrongPasswordException
import io.github.julssvanderhaack.luna.fs.dirSize
import io.github.julssvanderhaack.luna.fs.followed
import io.github.julssvanderhaack.luna.fs.reason
import io.github.julssvanderhaack.luna.fs.sortEntries
import io.github.julssvanderhaack.luna.fs.temporary
import io.github.julssvanderhaack.luna.fs.what
import io.github.julssvanderhaack.luna.remote.Found
import io.github.julssvanderhaack.luna.remote.Server
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.DeskSettings
import io.github.julssvanderhaack.luna.settings.IconStyle
import io.github.julssvanderhaack.luna.settings.ServerConfig
import io.github.julssvanderhaack.luna.settings.ViewMode
import io.github.julssvanderhaack.luna.theme.Palette
import io.github.julssvanderhaack.luna.theme.ResolvedPalette
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.Pane
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** The usual top-level folders of an Android root file system. */
private val ROOT_DIRS = listOf(
    "acct", "apex", "bin", "cache", "config", "d", "data", "data_mirror", "debug_ramdisk", "dev", "etc",
    "linkerconfig", "metadata", "mnt", "odm", "odm_dlkm", "oem", "postinstall", "proc", "product",
    "sdcard", "second_stage_resources", "storage", "sys", "system", "system_dlkm", "system_ext", "vendor", "vendor_dlkm",
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val luna = app as LunaApp
    val themes = luna.themes
    private val store = luna.settings

    /** Read before anything is drawn (they're a few lines in a file): the first frame has the right colours and, in DeX, the right view. */
    private val atStart = runBlocking { withTimeoutOrNull(1_000) { store.flow.first() } } ?: AppSettings()
    val settings: StateFlow<AppSettings> = store.flow.stateIn(viewModelScope, SharingStarted.Eagerly, atStart)
    private val paletteAtStart = (themes.one(atStart.theme) ?: themes.one(AppSettings.DEFAULT_THEME) ?: Palette("default", emptyMap())).resolve()
    val palette: StateFlow<ResolvedPalette> = combine(themes.themes, settings) { list, s ->
        if (list.isEmpty()) paletteAtStart else (list.firstOrNull { it.name == s.theme } ?: list.firstOrNull { it.name == AppSettings.DEFAULT_THEME } ?: Palette("default", emptyMap())).resolve()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, paletteAtStart)

    val volumes = luna.volumes.list
    val servers = luna.servers.servers
    val found = luna.discovery.found
    val labels = luna.labels.labels
    val operations = luna.operations
    val sizes = luna.sizes.sizes

    /** Bumped after anything that changes files, so open lists reload. */
    val tick get() = operations.changes

    // ---- tabs ----

    private var nextTab = 1
    val tabs = mutableStateListOf(Tab(0))
    var tabIndex by mutableIntStateOf(0)
        private set
    val tab get() = tabs[tabIndex.coerceIn(0, tabs.lastIndex)]
    val stack get() = tab.stack

    /** In desktop mode: the folder with the keyboard. */
    val pane get() = tab.pane

    /** Closed tabs and where they were, the last one at the end. */
    private val closed = mutableStateListOf<Pair<Int, TabState>>()
    val canReopen get() = closed.isNotEmpty()

    var workspaces by mutableStateOf(emptyList<Workspace>())
        private set

    /** The name of the one that's open, if any. */
    var workspace by mutableStateOf<String?>(null)
        private set

    /** On a big screen: desktop Luna's interface instead of the phone's. */
    var desk by mutableStateOf(false)
        private set

    /**
     * Changes between the phone's interface and the desktop's, as when the phone is plugged
     * into a screen: every tab stays in the folder it was in.
     */
    fun useDesk(on: Boolean) {
        if (on == desk) return
        clearSelection()
        for (t in tabs) {
            if (on) {
                val here = when (val r = t.stack.lastOrNull { it is Route.Browse || it == Route.Trash }) {
                    is Route.Browse -> r.loc
                    Route.Trash -> Loc.Bin
                    else -> Loc.Computer
                }
                t.enterDesk(here, settings.value.desk.view)
            } else t.leaveDesk()
        }
        desk = on
        remember()
    }

    /** Pinned ones always go first, in their order. */
    private fun arrange(shown: Tab) {
        val sorted = tabs.sortedBy { !it.pinned }
        if (sorted != tabs.toList()) {
            tabs.clear()
            tabs.addAll(sorted)
        }
        tabIndex = tabs.indexOf(shown).coerceAtLeast(0)
        remember()
    }

    /** In desktop mode it starts where you are; [behind]: it's there, and you stay where you were. */
    fun newTab(start: Route? = null, behind: Boolean = false) {
        if (!behind) clearSelection()
        val t = Tab(nextTab++)
        if (desk) t.enterDesk((start as? Route.Browse)?.loc ?: pane.loc, pane.view)
        else if (start != null) t.stack.add(start)
        tabs.add(t)
        if (!behind) tabIndex = tabs.lastIndex
        remember()
    }

    fun switchTab(i: Int) {
        clearSelection()
        tabIndex = i.coerceIn(0, tabs.lastIndex)
        remember()
    }

    /** The next one ([by] 1) or the one before (-1), going round. */
    fun stepTab(by: Int) = switchTab((tabIndex + by).mod(tabs.size))

    fun closeTab(i: Int) {
        val t = tabs.getOrNull(i) ?: return
        if (t.pinned) {
            say(tr("La pestaña está fijada: suéltala para cerrarla"))
            return
        }
        clearSelection()
        // the last one doesn't close: it goes back to the start
        if (tabs.size == 1) {
            if (desk) t.pane.go(Loc.Computer) else home()
            return
        }
        closed.add(i to t.state())
        if (closed.size > 20) closed.removeAt(0)
        tabs.removeAt(i)
        if (tabIndex >= i) tabIndex = (tabIndex - if (tabIndex > i || tabIndex > tabs.lastIndex) 1 else 0).coerceIn(tabs.indices)
        remember()
    }

    /** All but [i] and the pinned ones. */
    fun closeOthers(i: Int) {
        val keep = tabs.getOrNull(i) ?: return
        clearSelection()
        tabs.withIndex().filter { (_, t) -> t !== keep && !t.pinned }.forEach { (at, t) -> closed.add(at to t.state()) }
        while (closed.size > 20) closed.removeAt(0)
        tabs.removeAll { it !== keep && !it.pinned }
        tabIndex = tabs.indexOf(keep)
        remember()
    }

    fun reopenTab() {
        val (at, state) = closed.removeLastOrNull() ?: return
        clearSelection()
        val t = build(state.copy(id = nextTab++))
        tabs.add(at.coerceIn(0, tabs.size), t)
        arrange(t)
    }

    fun pinTab(i: Int) {
        val t = tabs.getOrNull(i) ?: return
        val shown = tab
        t.pinned = !t.pinned
        arrange(shown)
    }

    /** Drags a tab to another place; pinned ones don't mix with the rest. */
    fun moveTab(from: Int, to: Int) {
        val t = tabs.getOrNull(from) ?: return
        val shown = tab
        val pinned = tabs.count { it.pinned && it !== t }
        val at = if (t.pinned) to.coerceIn(0, pinned) else to.coerceIn(pinned, tabs.lastIndex)
        if (at == from) return
        tabs.removeAt(from)
        tabs.add(at, t)
        tabIndex = tabs.indexOf(shown)
        remember()
    }

    // ---- sessions and workspaces ----

    private fun build(s: TabState): Tab = Tab(s.id).also { t ->
        t.pinned = s.pinned
        s.places.forEach { t.stack.add(Route.Browse(it)) }
        t.panes += s.panes.map { Pane(it.loc, it.view) }
        t.active = s.active.coerceIn(0, maxOf(0, t.panes.lastIndex))
        t.split = s.split
        if (desk) {
            if (t.panes.isEmpty()) t.enterDesk(s.places.lastOrNull() ?: Loc.Computer, settings.value.desk.view)
            t.stack.removeAll { it is Route.Browse }
        }
    }

    fun layout() = Layout(tabs.map { it.state() }, tabIndex)

    private fun show(l: Layout) {
        clearSelection()
        val built = l.tabs.map { build(it.copy(id = nextTab++)) }
        tabs.clear()
        tabs.addAll(built)
        arrange(built[l.current.coerceIn(built.indices)])
    }

    /** «Ventana nueva»: one more besides the first, whose tabs are the ones that are remembered. */
    private var apart = false
    private var remembering: Job? = null

    /** Writes the tabs down a moment after they change. */
    fun remember() {
        if (apart) return
        remembering?.cancel()
        remembering = luna.scope.launch {
            delay(800)
            val l = layout()
            // one plain tab isn't worth skipping the home screen for
            val again = settings.value.restoreTabs && l.worthKeeping
            withContext(Dispatchers.IO) { luna.sessions.save(l, again) }
        }
    }

    /** The same, without waiting: Luna is leaving the screen and may not come back. */
    fun rememberNow() {
        if (apart) return
        remembering?.cancel()
        val l = layout()
        luna.sessions.save(l, settings.value.restoreTabs && l.worthKeeping)
    }

    /**
     * What desktop mode does with a key, before anything on screen has seen it; true if it was
     * for it. Set by [io.github.julssvanderhaack.luna.ui.desk.DeskRoot].
     */
    var deskKeys: ((android.view.KeyEvent) -> Boolean)? = null

    private var restored = false

    /**
     * The tabs of the last time. [same]: Android had closed Luna to free memory and it has to
     * come back as it was, whatever the settings say.
     */
    fun restore(same: Boolean) {
        if (restored) return
        restored = true
        val (l, again) = luna.sessions.last() ?: return
        if (same || again) put(l)
    }

    private fun put(l: Layout) {
        nextTab = (l.tabs.maxOf { it.id } + 1).coerceAtLeast(nextTab)
        val built = l.tabs.map { build(it) }
        tabs.clear()
        tabs.addAll(built)
        tabIndex = l.current.coerceIn(tabs.indices)
    }

    /** It's one of those windows. It starts in your folder or, if Android had closed it to free memory, with the tabs it had: [kept], as [layout] writes them. */
    fun startApart(kept: String?) {
        if (restored) return
        restored = true
        apart = true
        put(kept?.let { runCatching { Layout.fromJson(JSONObject(it)) }.getOrNull() } ?: Layout(listOf(TabState(0, listOf(Loc.Local(homeDir))))))
    }

    /** Opens another window. Set by [io.github.julssvanderhaack.luna.MainActivity]. */
    var newWindow: (() -> Unit)? by mutableStateOf(null)

    private fun workspaceJob(work: () -> Unit) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) { work() }
        } catch (e: IOException) {
            say(tr("No se han podido guardar los espacios de trabajo: %1", reason(e)))
        }
        workspaces = withContext(Dispatchers.IO) { luna.sessions.workspaces() }
    }

    fun saveWorkspace(name: String) {
        val l = layout()
        workspaceJob { luna.sessions.saveWorkspace(Workspace(name, l)) }
        workspace = name
        say(tr("Espacio de trabajo «%1» guardado", name))
    }

    /** Its tabs take the place of the ones there are, which can be brought back. */
    fun openWorkspace(w: Workspace) {
        tabs.forEachIndexed { i, t -> closed.add(i to t.state()) }
        while (closed.size > 20) closed.removeAt(0)
        show(w.layout)
        workspace = w.name
    }

    fun deleteWorkspace(name: String) {
        workspaceJob { luna.sessions.deleteWorkspace(name) }
        if (workspace == name) workspace = null
    }

    private val _recents = MutableStateFlow<List<FileEntry>?>(null)
    val recents: StateFlow<List<FileEntry>?> = _recents

    val clip: StateFlow<Clip?> = luna.clip

    private val _messages = MutableSharedFlow<Message>(extraBufferCapacity = 8)
    val messages: SharedFlow<Message> = _messages

    /** What went wrong in the last operation, until it's been read. */
    var problems by mutableStateOf<Problems?>(null)

    /** What another app has sent with «Compartir», waiting for a folder. */
    var shared by mutableStateOf<Shared?>(null)

    val undos get() = operations.undos
    val redos get() = operations.redos

    /** Paths selected in the current list. */
    var selection by mutableStateOf(emptySet<String>())

    /** "Selección múltiple": selection mode even with nothing picked yet, so taps select instead of open. */
    var selectMode by mutableStateOf(false)

    val selecting get() = selectMode || selection.isNotEmpty()

    fun clearSelection() {
        selection = emptySet()
        selectMode = false
    }

    init {
        viewModelScope.launch { themes.load() }
        viewModelScope.launch { workspaces = withContext(Dispatchers.IO) { luna.sessions.workspaces() } }
    }

    fun say(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
        _messages.tryEmit(Message(text, action, onAction))
    }

    // ---- navigation ----

    fun open(r: Route) {
        clearSelection()
        if (desk && r is Route.Browse) return browse(r.loc)
        if (desk && r == Route.Trash) return browse(Loc.Bin)
        // over the folders of desktop mode there's one thing at a time
        if (desk) while (stack.size > 1 && stack.last().alike(r)) stack.removeAt(stack.lastIndex)
        stack.add(r)
    }

    private fun Route.alike(o: Route) = this::class == o::class

    fun back() {
        clearSelection()
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        remember()
    }

    fun home() {
        clearSelection()
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        remember()
    }

    private fun visited(loc: Loc) {
        if (loc.isFolder && loc.path.isNotEmpty()) viewModelScope.launch(Dispatchers.IO) { luna.visits.add(loc.key) }
    }

    /** Opens a folder. Going up to one already in the history pops back to it instead of piling up. */
    fun browse(loc: Loc) {
        clearSelection()
        if (desk) {
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            pane.go(loc)
            visited(loc)
            remember()
            return
        }
        if (loc == Loc.Computer) return home()
        if (loc == Loc.Bin) return open(Route.Trash)
        visited(loc)
        val i = stack.indexOfLast { it is Route.Browse && it.loc == loc }
        if (i >= 0) {
            while (stack.size > i + 1) stack.removeAt(stack.lastIndex)
        } else {
            stack.add(Route.Browse(loc))
        }
        remember()
    }

    /** [file] in its folder, picked: «Mostrar en la carpeta». */
    fun reveal(loc: Loc, file: String) {
        browse(loc.at(Paths.parent(file)))
        if (desk) pane.expected = setOf(file) else {
            selection = setOf(file)
            shown = file
        }
    }

    /** A path the phone's list has to bring into view. */
    var shown by mutableStateOf<String?>(null)

    fun replaceTop(r: Route) {
        stack[stack.lastIndex] = r
        remember()
    }

    override fun onCleared() {
        operations.leave(this)
        luna.visits.save()
    }

    // ---- listing ----

    fun vfsIdOf(loc: Loc) = if (loc is Loc.Remote) "sftp:${loc.serverId}" else LocalVfs.id

    /** Paths in the trash → what they are, from the last time it was listed. */
    var bin by mutableStateOf(emptyMap<String, TrashItem>())
        private set

    /** Blocking; may throw HostKeyException/AuthException for remote folders. */
    fun vfs(loc: Loc): Vfs = vfsById(vfsIdOf(loc))

    private fun vfsById(id: String): Vfs {
        if (id == LocalVfs.id) return LocalVfs
        val serverId = id.removePrefix("sftp:")
        val s = luna.servers.find(serverId) ?: throw IOException(tr("Ese servidor ya no está guardado"))
        return luna.remotes.connect(s)
    }

    /** The real folder of [loc] once connected (a remote "" becomes the server's start folder). */
    suspend fun resolve(loc: Loc): Loc = withContext(Dispatchers.IO) {
        if (loc is Loc.Remote && loc.path.isEmpty()) {
            val s = luna.servers.find(loc.serverId) ?: return@withContext loc
            loc.copy(path = luna.remotes.connect(s).home)
        } else loc
    }

    /** Last listing of each folder: shown at once when you come back, while a fresh one loads. */
    private val listings = LruCache<String, List<FileEntry>>(48)

    private fun listingKey(loc: Loc, s: AppSettings) = "${loc.key}|${s.showHidden}|${s.sort}"

    /** Folders sorted by what they hold, once that's known. */
    fun bySize(list: List<FileEntry>, s: AppSettings, sizes: Map<String, Long>): List<FileEntry> =
        if (!s.folderSizes || s.sort.by != SortBy.SIZE || sizes.isEmpty()) list
        else sortEntries(list, s.sort) { if (it.isDir) sizes[it.path] ?: -1 else it.size }

    /** Measures the folders in [list] if the setting is on. */
    fun measure(loc: Loc, list: List<FileEntry>) {
        if (settings.value.folderSizes && loc !is Loc.Remote && loc != Loc.Bin) luna.sizes.want(list)
    }

    fun cachedList(loc: Loc, s: AppSettings): List<FileEntry>? = listings.get(listingKey(loc, s))

    suspend fun list(loc: Loc, s: AppSettings): List<FileEntry> = withContext(Dispatchers.IO) {
        listUncached(loc, s).also { listings.put(listingKey(loc, s), it) }
    }

    private fun listUncached(loc: Loc, s: AppSettings): List<FileEntry> =
        when (loc) {
            is Loc.Media -> MediaQueries.query(getApplication(), loc.category)
                .filter { File(it.path).exists() }
                .let { if (loc.category == Category.RECENT || loc.category.media) it else sortEntries(it, s.sort) }
            // what's on a pendrive that isn't plugged in stays in the list, out of sight
            is Loc.Labelled -> labels.value.let { l -> if (loc.tag == null) l.starred else l.with(loc.tag) }
                .mapNotNull { LocalVfs.stat(it) }.let { sortEntries(it, s.sort) }
            Loc.Computer -> volumes.value.map { it.entry }
            Loc.Bin -> {
                val items = volumes.value.flatMap { runCatching { Trash.list(it.path) }.getOrDefault(emptyList()) }
                viewModelScope.launch { bin = items.associateBy { it.entry.path } }
                sortEntries(items.map { it.entry.copy(name = Paths.name(it.originalPath), modified = it.deleted) }, s.sort)
            }
            else -> {
                val listed = runCatching { vfs(loc).list(loc.path) }
                val known = if (loc is Loc.Local) mountedChildren(loc.path) else emptyList()
                val got = listed.getOrElse { if (known.isEmpty()) throw it else emptyList() }
                val all = got + known.filter { k -> got.none { it.name == k.name } }
                // the trash folder is reached from the menu, not by browsing into it
                val visible = all.filter { it.name != Trash.DIR && (s.showHidden || !it.hidden) }
                sortEntries(visible, s.sort)
            }
        }

    /**
     * Folders on the way to a mounted volume that sit directly in [dir]. Android
     * won't let apps list /storage/emulated, so browsing down from "/" would
     * dead-end before reaching internal storage or a USB drive without these.
     */
    private fun mountedChildren(dir: String): List<FileEntry> {
        val d = dir.trimEnd('/').ifEmpty { "/" }
        // apps can't list "/" either, but can stat what's in it; only offer what opens
        val rootDirs = if (d == "/") ROOT_DIRS.map { "/$it" }.filter { File(it).list() != null } else emptyList()
        return (rootDirs + volumes.value.map { it.path })
            .flatMap { p -> generateSequence(p) { if (it == "/") null else Paths.parent(it) }.toList() }
            .filter { it != "/" && Paths.parent(it) == d }
            .distinct()
            .map { File(it).let { f -> FileEntry(f.name, f.path, true, 0, f.lastModified()) } }
    }

    fun loadRecents() {
        viewModelScope.launch(Dispatchers.IO) {
            _recents.value = runCatching { MediaQueries.query(getApplication(), Category.RECENT, 60) }
                .getOrDefault(emptyList()).filter { File(it.path).exists() }.take(20)
        }
    }

    /**
     * Names containing [query] (accents and case ignored) anywhere below [root],
     * or files whose text contains it with [filter].contents; local folders only.
     */
    suspend fun search(root: String, query: String, showHidden: Boolean, filter: SearchFilter, onBatch: (List<FileEntry>) -> Unit) =
        look(Loc.Local(root), TextPattern(query), showHidden, filter, max = 500) { hits -> onBatch(hits.map { it.entry }) }

    /**
     * Looks for [pattern] from [root] down, in names or (on the phone and its drives) inside the
     * files; [onBatch] gets all there is so far, every little while and at the end. True if it
     * stopped at [max].
     */
    suspend fun look(
        root: Loc, pattern: TextPattern, showHidden: Boolean, filter: SearchFilter, subfolders: Boolean = true, lines: Int = 1, max: Int = 2000, onBatch: (List<Hit>) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        if (pattern.isEmpty && !filter.narrows) return@withContext false
        val found = ArrayList<Hit>()
        var count = 0
        var last = System.nanoTime()
        val now = System.currentTimeMillis()
        suspend fun tell() {
            val snap = found.toList()
            withContext(Dispatchers.Main) { onBatch(snap) }
        }
        // a name is enough to leave most files out, so on the phone the rest isn't asked about them
        fun hit(name: String, entry: () -> FileEntry): Hit? {
            if (!filter.contents) {
                if (!pattern.matchesName(name)) return null
                return entry().takeIf { !filter.narrows || filter.keeps(it, now) }?.let { Hit(it) }
            }
            val e = entry().takeIf { ContentSearch.worth(it) && filter.keeps(it, now) } ?: return null
            if (pattern.isEmpty) return Hit(e)
            return ContentSearch.lines(File(e.path), pattern, lines).takeIf { it.isNotEmpty() }?.let { Hit(e, it) }
        }
        val v = if (root is Loc.Remote) vfs(root) else null
        val queue = ArrayDeque<String>().apply { add(root.path) }
        while (queue.isNotEmpty() && count < max) {
            currentCoroutineContext().ensureActive()
            val path = queue.removeFirst()
            if (v != null) {
                for (e in runCatching { v.list(path) }.getOrDefault(emptyList())) {
                    if (!showHidden && e.hidden) continue
                    if (e.isDir && !e.isLink && subfolders) queue.add(e.path)
                    hit(e.name) { e }?.let { found += it; count++ }
                }
            } else {
                val dir = File(path)
                // Android/data and Android/obb are other apps' and unreadable anyway
                if (dir.name == "Android" && dir.parentFile?.parentFile?.path == "/storage/emulated") continue
                if (dir.name == Trash.DIR) continue
                for (f in dir.listFiles() ?: continue) {
                    if (!showHidden && f.name.startsWith('.')) continue
                    if (subfolders && f.isDirectory) queue.add(f.path)
                    hit(f.name) { LocalVfs.entry(f) }?.let {
                        found += it
                        count += maxOf(1, it.lines.size)
                    }
                    if (count >= max) break
                }
            }
            if (System.nanoTime() - last > 250_000_000) {
                last = System.nanoTime()
                tell()
            }
        }
        tell()
        count >= max
    }

    /** "Ir a una carpeta": frequent folders, favourites, volumes and the folders in the home, for [query]. */
    suspend fun jumpCandidates(query: String): List<Loc> = withContext(Dispatchers.Default) {
        val names = HashMap<String, String>()
        val serverTitles = luna.servers.servers.value.associate { it.id to it.title }
        fun add(key: String) {
            val loc = locFromKey(key) ?: return
            if (!loc.isFolder) return
            names[key] = when (loc) {
                is Loc.Remote -> "${serverTitles[loc.serverId] ?: return}:${loc.path}"
                else -> loc.path
            }
        }
        val scores = luna.visits.scores()
        scores.keys.forEach(::add)
        settings.value.favorites.forEach(::add)
        volumes.value.forEach { add(it.path) }
        // the first two levels of every volume, so a folder you've never opened can be found too
        for (v in volumes.value) File(v.path).listFiles()?.filter { it.isDirectory && !it.name.startsWith('.') && it.name != "Android" }?.forEach { d ->
            add(d.path)
            d.listFiles()?.filter { it.isDirectory && !it.name.startsWith('.') }?.forEach { add(it.path) }
        }
        val boosted = scores + settings.value.favorites.associateWith { (scores[it] ?: 0.0) + 2.0 }
        Visits.rank(query, names, boosted).take(40).mapNotNull { locFromKey(it) }
    }

    fun forgetVisit(loc: Loc) = viewModelScope.launch(Dispatchers.IO) { luna.visits.forget(loc.key) }

    // ---- settings ----

    fun setTheme(name: String) = viewModelScope.launch { store.setTheme(name) }
    fun setDynamicColor(on: Boolean) = viewModelScope.launch { store.setDynamicColor(on) }
    fun setShowHidden(on: Boolean) = viewModelScope.launch { store.setShowHidden(on) }
    fun setSort(s: SortOrder) = viewModelScope.launch { store.setSort(s) }
    fun setGridMedia(on: Boolean) = viewModelScope.launch { store.setGridMedia(on) }
    fun setView(v: ViewMode) = viewModelScope.launch { store.setView(v) }
    fun setOpenInLuna(on: Boolean) = viewModelScope.launch { store.setOpenInLuna(on) }
    fun setUseTrash(on: Boolean) = viewModelScope.launch { store.setUseTrash(on) }
    fun setTrashDays(days: Int) = viewModelScope.launch { store.setTrashDays(days) }
    fun setGroup(g: GroupBy) = viewModelScope.launch { store.setGroup(g) }
    fun setGroupMedia(g: GroupBy) = viewModelScope.launch { store.setGroupMedia(g) }
    fun setFolderSizes(on: Boolean) = viewModelScope.launch { store.setFolderSizes(on) }
    fun setRestoreTabs(on: Boolean) = viewModelScope.launch {
        store.setRestoreTabs(on)
        remember()
    }
    fun setIcons(i: IconStyle) = viewModelScope.launch {
        store.setDesk(settings.value.desk.copy(cards = i == IconStyle.CARDS))
        if (i != IconStyle.CARDS) store.setBadges(i == IconStyle.CID)
    }
    fun setDesk(change: (DeskSettings) -> DeskSettings) = viewModelScope.launch { store.setDesk(change(settings.value.desk)) }
    fun setServerConfig(c: ServerConfig) = viewModelScope.launch { store.setServer(c) }
    suspend fun serverConfig() = store.serverConfig()

    fun isFavorite(loc: Loc) = loc.key in settings.value.favorites

    fun toggleFavorite(loc: Loc) = viewModelScope.launch {
        val f = settings.value.favorites
        store.setFavorites(if (loc.key in f) f - loc.key else f + loc.key)
    }

    fun addFavorites(list: List<Loc>) = viewModelScope.launch { store.setFavorites((settings.value.favorites + list.map { it.key }).distinct()) }

    /** Puts a favourite before [before], or last. */
    fun moveFavorite(key: String, before: String?) = viewModelScope.launch {
        val f = settings.value.favorites - key
        val at = before?.let { f.indexOf(it) }?.takeIf { it >= 0 } ?: f.size
        store.setFavorites(f.take(at) + key + f.drop(at))
    }

    // ---- stars and colours ----

    fun star(entries: List<FileEntry>, on: Boolean) = label { if (on) it.star(entries.map { e -> e.path }) else it.unstar(entries.map { e -> e.path }) }

    fun tag(entries: List<FileEntry>, tag: Tag?) = label { it.tag(entries.map { e -> e.path }, tag) }

    private fun label(how: (Labels) -> Labels) = viewModelScope.launch {
        withContext(Dispatchers.IO) { luna.labels.change(how) }
        operations.changed()
    }

    /** What was moved or renamed takes its star, its colour, its place in the favourites and its score along, and open tabs go after it. */
    private suspend fun follow(from: String, to: String, pairs: List<Pair<String, String>>) {
        if (pairs.isEmpty()) return
        if (from == LocalVfs.id && to == LocalVfs.id) withContext(Dispatchers.IO) { luna.labels.change { it.follow(pairs) } }
        fun key(id: String, path: String) = if (id == LocalVfs.id) path else "$id:$path"
        val moves = pairs.map { (a, b) -> key(from, a) to key(to, b) }
        withContext(Dispatchers.IO) { luna.visits.follow(moves) }
        val f = settings.value.favorites
        val g = f.map { followed(it, moves) }
        if (f != g) store.setFavorites(g)
        fun moved(l: Loc) = followed(l.key, moves).takeIf { it != l.key }?.let { locFromKey(it) }
        for (t in tabs) {
            t.panes.forEach { p -> moved(p.loc)?.let { p.relocate(it) } }
            t.stack.forEachIndexed { i, r -> if (r is Route.Browse) moved(r.loc)?.let { t.stack[i] = Route.Browse(it) } }
        }
    }

    fun saveTheme(p: Palette, replacing: String?) = viewModelScope.launch {
        val name = themes.save(p, replacing)
        store.setTheme(name)
    }

    fun deleteTheme(name: String) = viewModelScope.launch {
        themes.delete(name)
        if (settings.value.theme == name) store.setTheme(AppSettings.DEFAULT_THEME)
    }

    fun importTheme(uri: Uri, fileName: String?, done: (String?) -> Unit) = viewModelScope.launch {
        val suggested = fileName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() && it != "colors" } ?: "importado"
        done(themes.import(uri, suggested))
    }

    fun exportTheme(p: Palette, uri: Uri) = viewModelScope.launch { themes.export(p, uri) }

    // ---- servers ----

    fun saveServer(s: Server, key: Uri?) = viewModelScope.launch(Dispatchers.IO) {
        var server = s
        if (key != null) {
            luna.servers.keyDir.mkdirs()
            getApplication<Application>().contentResolver.openInputStream(key)?.use { input ->
                luna.servers.keyFile(s.id).outputStream().use { input.copyTo(it) }
            }
            server = server.copy(hasKey = true)
        }
        luna.remotes.disconnect(s.id)
        luna.servers.save(server)
    }

    fun deleteServer(id: String) = viewModelScope.launch(Dispatchers.IO) {
        luna.remotes.disconnect(id)
        luna.servers.delete(id)
        store.setFavorites(settings.value.favorites.filter { !it.startsWith("sftp:$id:") })
    }

    fun disconnect(id: String) = viewModelScope.launch(Dispatchers.IO) { luna.remotes.disconnect(id) }

    fun trustHost(hostPort: String, fingerprint: String) {
        luna.servers.trust(hostPort, fingerprint)
    }

    fun typedPassword(serverId: String, pw: String) {
        luna.remotes.typedPasswords[serverId] = pw
    }

    /** A server found on the network: open it if it's saved already, else fill in a new one. */
    fun openFound(f: Found) {
        val saved = luna.servers.servers.value.firstOrNull { it.protocol == f.protocol && it.host == f.host && it.port == f.port }
        if (saved != null) browse(Loc.Remote(saved.id)) else open(Route.EditServer(null, f))
    }

    // ---- operations ----

    /**
     * What an operation did: what to say, how to undo it, and what goes in the history. [made]
     * are the new things, to pick them in desktop mode.
     */
    private class Done(
        val text: String? = null,
        val undo: Undo? = null,
        val paths: List<Pair<String, String>> = emptyList(),
        val made: List<String> = emptyList(),
        /** On the main thread, when it's over. */
        val then: suspend () -> Unit = {},
        /** The snackbar's button; «Deshacer» if there's something to undo. */
        val action: Pair<String, () -> Unit>? = null,
    )

    /**
     * Runs a file operation on the app's scope: any number of them at once, and they go on if
     * you leave Luna. What fails is told in a dialog; cancelling keeps, and lets you undo, what
     * had been done.
     */
    private fun run(block: suspend (FileOps) -> Done?) = operations.start(this) { op ->
        val ops = FileOps({ op.progress.value = it }, { operations.ask(op, it) })
        val where = if (desk) pane else null
        var done: Done? = null
        var failure: String? = null
        var stopped = false
        try {
            // kept before leaving: a cancelled withContext throws even when there's a result
            withContext(Dispatchers.IO) { done = block(ops) }
        } catch (_: CancellationException) {
            stopped = true
        } catch (e: Exception) {
            failure = e.message?.takeIf { it.isNotBlank() } ?: reason(e)
        }
        withContext(NonCancellable) {
            stopped = stopped || ops.cancelled
            val d = done
            val errors = ops.errors + listOfNotNull(failure)
            val title = op.progress.value.title
            d?.then?.invoke()
            d?.undo?.let {
                undos.add(it)
                if (undos.size > 100) undos.removeAt(0)
                redos.clear()
            }
            if (title.isNotEmpty()) operations.record(
                title,
                if (stopped) Finished.Ending.CANCELLED else if (errors.isEmpty()) Finished.Ending.DONE else Finished.Ending.PROBLEMS,
                d?.paths.orEmpty(), errors,
            )
            operations.changed()
            loadRecents()
            if (where != null && !d?.made.isNullOrEmpty()) where.expected = d.made.toSet()
            val button = d?.action ?: d?.undo?.let { tr("Deshacer") to ::undo }
            when {
                ops.errors.isNotEmpty() -> problems = Problems(title, errors)
                stopped -> say(tr("Cancelado"), button?.first, button?.second)
                failure != null -> say(failure)
                d?.text != null -> say(d.text, button?.first, button?.second)
            }
            if (!luna.visible && op.age > 5_000 && title.isNotEmpty()) {
                OperationsService.tellFinished(luna, title, if (stopped) tr("Cancelado") else if (errors.isEmpty()) tr("Terminado") else tr("Hubo problemas"))
            }
        }
    }

    /** Tells MediaStore so Recientes, Imágenes, the gallery… see the change. */
    private fun scan(paths: Collection<String>) {
        val local = paths.filter { it.startsWith("/") }
        if (local.isEmpty()) return
        val expanded = local.asSequence().flatMap { p -> File(p).let { f -> if (f.isDirectory) f.walkTopDown().map { it.path } else sequenceOf(p) } }
        MediaScannerConnection.scanFile(getApplication(), expanded.take(5000).toList().toTypedArray(), null, null)
    }

    private fun scanIfLocal(vfsId: String, paths: Collection<String>) {
        if (vfsId == LocalVfs.id) scan(paths)
    }

    fun copy(loc: Loc, entries: List<FileEntry>, cut: Boolean) {
        luna.clip.value = Clip(vfsIdOf(loc), entries, cut)
        luna.clipAt = System.currentTimeMillis()
        // next to the windows of other apps, to be pasted in them too; on the phone there's «Compartir»
        if (desk && !cut && loc !is Loc.Remote && entries.none { it.isDir }) Clipboard.put(getApplication(), entries.map { File(it.path) })
        clearSelection()
    }

    fun clearClip() {
        luna.clip.value = null
    }

    /** Another app has copied files, and later than Luna. */
    fun copiedOutside() = Clipboard.hasFiles(getApplication(), luna.clipAt)

    fun paste(dest: Loc) {
        if (copiedOutside()) Clipboard.files(getApplication())?.let { return saveShared(it, dest) }
        val c = luna.clip.value ?: return
        if (c.cut) clearClip()
        transfer(c.vfsId, c.entries, vfsIdOf(dest), dest.path, c.cut)
    }

    /** "Copiar a…" / "Mover a…", dropping and paste: [entries] from [srcId] into [dir] on [dstId]. */
    fun transfer(srcId: String, entries: List<FileEntry>, dstId: String, dir: String, move: Boolean) {
        clearSelection()
        run { ops ->
            val t = ops.transfer(vfsById(srcId), entries, vfsById(dstId), dir, move)
            scanIfLocal(dstId, t.created)
            if (move) scanIfLocal(srcId, t.pairs.map { it.first })
            if (t.pairs.isEmpty()) return@run Done(if (ops.errors.isEmpty()) tr("No se ha pegado nada") else null)
            val names = if (entries.size == 1) what(listOf(entries[0].name)) else what(t.pairs.map { Paths.name(it.first) })
            val place = Paths.name(dir)
            val text = when {
                move && entries.size == 1 -> tr("%1 movido a «%2»", names, place)
                move -> tr("%1 movidos a «%2»", names, place)
                entries.size == 1 -> tr("%1 copiado en «%2»", names, place)
                else -> tr("%1 copiados en «%2»", names, place)
            }
            Done(
                if (t.replaced.isEmpty()) text else text + tr(" (lo reemplazado no se puede recuperar)"),
                // a copy that took the place of something stays: there'd be nothing to put back
                if (move) Undo.Moved(tr("mover %1", names), srcId, dstId, t.pairs, half = t.half)
                else (t.created - t.replaced).takeIf { it.isNotEmpty() }?.let { Undo.Made(tr("copiar %1", names), dstId, it, Undo.Again.Copy(srcId, entries, dir)) },
                t.pairs, t.created,
                then = { if (move) follow(srcId, dstId, t.pairs) },
            )
        }
    }

    private fun rootOf(path: String): String? = luna.volumes.of(path)?.path

    /** Eliminar: to the trash for local files (unless turned off or [forever]), for good otherwise. */
    fun delete(loc: Loc, entries: List<FileEntry>, forever: Boolean = false) {
        clearSelection()
        val id = vfsIdOf(loc)
        val toTrash = !forever && settings.value.useTrash && id == LocalVfs.id && entries.all { rootOf(it.path) != null }
        run { ops ->
            if (toTrash) {
                val items = ops.trash(entries, ::rootOf)
                val gone = items.map { it.originalPath }
                scan(gone)
                if (items.isEmpty()) return@run Done()
                val names = what(gone.map { Paths.name(it) })
                Done(tr("%1 a la papelera", names), Undo.Trashed(tr("mover a la papelera %1", names), items), gone.map { it to it })
            } else {
                val gone = ops.delete(vfsById(id), entries).map { it.path }
                scanIfLocal(id, gone)
                if (gone.isEmpty()) return@run Done()
                val names = what(gone.map { Paths.name(it) })
                Done(if (gone.size == 1) tr("%1 eliminado", names) else tr("%1 eliminados", names), paths = gone.map { it to it })
            }
        }
    }

    fun canTrash(loc: Loc, entries: List<FileEntry>) =
        settings.value.useTrash && loc !is Loc.Remote && entries.all { rootOf(it.path) != null }

    fun rename(loc: Loc, e: FileEntry, newName: String) = renameMany(loc, listOf(e to newName))

    /** Renombrar en lote too: all at once, so names can be swapped. */
    fun renameMany(loc: Loc, renames: List<Pair<FileEntry, String>>) {
        clearSelection()
        val id = vfsIdOf(loc)
        val todo = renames.filter { (e, n) -> e.name != n }.map { (e, n) -> e.path to Paths.join(e.parent, n) }
        if (todo.isEmpty()) return
        run { ops ->
            val names = what(todo.map { Paths.name(it.first) })
            ops.begin(tr("Renombrando %1", names))
            val done = ops.rename(vfsById(id), todo)
            scanIfLocal(id, done.flatMap { listOf(it.first, it.second) })
            if (done.isEmpty()) return@run Done()
            Done(
                if (done.size == 1) tr("Renombrado a «%1»", Paths.name(done[0].second)) else tr("%1 renombrados", what(done.map { it.first })),
                Undo.Moved(tr("renombrar %1", names), id, id, done, renamed = true), done, done.map { it.second },
                then = { follow(id, id, done) },
            )
        }
    }

    /** [exact]: that name or nothing; otherwise «nombre (2)» if it's taken. [then] gets the path. */
    fun create(loc: Loc, name: String, folder: Boolean, exact: Boolean = true, then: (String) -> Unit = {}) {
        val id = vfsIdOf(loc)
        run { ops ->
            val v = vfsById(id)
            ops.begin(tr("Creando «%1»", name))
            val target = Paths.join(loc.path, if (exact) name else Paths.freeName(name, folder) { v.exists(Paths.join(loc.path, it)) })
            if (v.exists(target)) throw IOException(tr("Ya existe «%1»", name))
            if (folder) v.mkdir(target) else v.createFile(target)
            scanIfLocal(id, listOf(target))
            Done(
                undo = Undo.Made(tr("crear «%1»", Paths.name(target)), id, listOf(target), Undo.Again.Empty(folder)),
                paths = listOf(target to target), made = listOf(target), then = { then(target) },
            )
        }
    }

    private var reversing = false

    fun undo() = step(undos, redos, undo = true)
    fun redo() = step(redos, undos, undo = false)

    private fun step(from: SnapshotStateList<Undo>, to: SnapshotStateList<Undo>, undo: Boolean) {
        if (reversing) return
        val u = from.removeLastOrNull() ?: return
        reversing = true
        run { ops ->
            val work = Undoer(::vfsById, ::rootOf) { settings.value.useTrash }
            val next = work.reverse(ops, u, undo)
            scan(work.touched)
            Done(
                if (undo) tr("Deshecho: %1", u.label) else tr("Rehecho: %1", u.label),
                paths = work.touched.map { it to it },
                then = {
                    next?.let { to.add(it) }
                    work.moved.groupBy({ it.first }, { it.second }).forEach { (id, pairs) -> follow(id, id, pairs) }
                },
                action = next?.let { if (undo) tr("Rehacer") to ::redo else tr("Deshacer") to ::undo },
            )
        }.whenOver { reversing = false }
    }

    // ---- trash ----

    suspend fun trashItems(): List<TrashItem> = withContext(Dispatchers.IO) {
        volumes.value.flatMap { runCatching { Trash.list(it.path) }.getOrDefault(emptyList()) }.sortedByDescending { it.deleted }
    }

    fun restore(items: List<TrashItem>) = run { ops ->
        val back = ops.restore(items)
        val paths = back.map { it.second }
        scan(paths)
        if (back.isEmpty()) return@run Done()
        val names = what(back.map { Paths.name(it.first.originalPath) })
        Done(
            if (back.size == 1) tr("%1 restaurado en %2", names, Paths.parent(paths[0])) else tr("%1 restaurados", names),
            Undo.Made(tr("restaurar %1", names), LocalVfs.id, paths), back.map { it.first.originalPath to it.second },
        )
    }

    fun purge(items: List<TrashItem>) = run { ops ->
        val names = what(items.map { Paths.name(it.originalPath) })
        ops.begin(tr("Eliminando de la papelera %1", names), items.size.toLong())
        val gone = items.filter { i ->
            currentCoroutineContext().ensureActive()
            ops.current(Paths.name(i.originalPath))
            Trash.purge(i).also { ok ->
                if (!ok) ops.errors += tr("No se ha podido eliminar «%1»: %2", Paths.name(i.originalPath), tr("no hay permiso"))
                ops.next()
            }
        }
        Done(if (gone.size == 1) tr("%1 eliminado para siempre", names) else tr("%1 eliminados para siempre", what(gone.map { it.originalPath })), paths = gone.map { it.originalPath to it.originalPath })
    }

    // ---- archives ----

    fun compress(loc: Loc, entries: List<FileEntry>, name: String, format: ArchiveFormat) {
        clearSelection()
        val id = vfsIdOf(loc)
        run { ops ->
            val v = vfsById(id)
            val dir = entries.first().parent
            val file = Paths.freeName(if (name.endsWith(format.ext, true)) name else name + format.ext, false) { v.exists(Paths.join(dir, it)) }
            val target = Paths.join(dir, file)
            ops.compress(v, entries, target, format)
            scanIfLocal(id, listOf(target))
            Done(
                tr("Creado «%1»", file), Undo.Made(tr("comprimir %1", what(entries.map { it.name })), id, listOf(target)),
                entries.map { it.path to target }, listOf(target),
            )
        }
    }

    /** «Extraer aquí» and «Extraer en…»: each of [list] in a folder of its own, next to it or in [into]. */
    fun extract(loc: Loc, list: List<FileEntry>, into: Loc? = null) {
        clearSelection()
        val id = vfsIdOf(into ?: loc)
        run { ops ->
            val v = vfsById(id)
            val made = ArrayList<Pair<String, String>>()
            for (e in list) try {
                currentCoroutineContext().ensureActive()
                made += e.path to ops.extract(v, e, fetch(ops, loc, e), into?.path ?: e.parent)
            } catch (x: CancellationException) {
                if (made.isEmpty()) throw x
                ops.cancelled = true
                break
            } catch (x: Exception) {
                if (list.size == 1) throw x
                ops.errors += "${e.name}: ${reason(x)}"
            }
            if (made.isEmpty()) return@run null
            val out = made.map { it.second }
            scanIfLocal(id, out)
            val names = what(made.map { Paths.name(it.first) })
            Done(
                if (made.size == 1) tr("Extraído en «%1»", Paths.name(out[0])) else tr("%1 extraídos", names),
                Undo.Made(tr("extraer %1", names), id, out), made, out,
            )
        }
    }

    /** A local file for [e]: itself, or a fresh download into the cache with the progress card. */
    private suspend fun fetch(ops: FileOps, loc: Loc, e: FileEntry): File {
        if (loc !is Loc.Remote) return File(e.path)
        val target = File(getApplication<Application>().cacheDir, "sftp/${loc.serverId}/${e.path.trimStart('/')}")
        if (target.length() == e.size && target.lastModified() == e.modified) return target
        target.parentFile?.mkdirs()
        target.delete()
        ops.transfer(vfs(loc), listOf(e), LocalVfs, target.parent!!, move = false)
        return target
    }

    /** One member of an archive into the cache, then [then] with it (to open it). */
    fun extractMember(archive: File, path: String, then: (File) -> Unit) = run {
        val out = File(getApplication<Application>().cacheDir, "archivos/${archive.name}/$path")
        if (!out.exists()) Archives.extractOne(archive, path, out)
        Done(then = { then(out) })
    }

    // ---- encryption ----

    /**
     * «Cifrar…»: one file → «nombre.gpg», a folder or several → «nombre.tar.gpg»,
     * with [password] and/or for [recipients] (fingerprints in Luna's keyring).
     */
    fun encrypt(loc: Loc, entries: List<FileEntry>, name: String, password: String?, recipients: List<String>, deleteOriginals: Boolean) {
        clearSelection()
        val id = vfsIdOf(loc)
        run { ops ->
            val v = vfsById(id)
            val keys = recipients.map { luna.keyring.recipient(it) ?: throw IOException(tr("Una de las claves ya no puede cifrar")) }
            val dir = entries.first().parent
            val tarred = entries.size > 1 || entries[0].isDir
            val base = name.removeSuffix(".gpg").removeSuffix(".tar")
            val file = Paths.freeName(if (tarred) "$base.tar.gpg" else "$base.gpg", false) { v.exists(Paths.join(dir, it)) }
            val target = Paths.join(dir, file)
            ops.begin(tr("Cifrando %1", what(entries.map { it.name })), ops.tally(v, entries).bytes, bytes = true)
            val compress = !tarred && entries[0].kind !in setOf(Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.ARCHIVE, Kind.APK)
            try {
                v.openWrite(target).buffered().use { out ->
                    Pgp.encrypt(out, if (tarred) "$base.tar" else entries[0].name, entries[0].modified, password?.toCharArray(), keys, compress || tarred) { plain ->
                        if (tarred) {
                            val tar = Archives.tar(plain)
                            Archives.writeTar(v, entries, tar, ops)
                            tar.finish()
                        } else v.openRead(entries[0].path).use { ops.pump(it, plain) }
                    }
                }
            } catch (t: Throwable) {
                runCatching { v.deleteOne(target, false) }
                throw t
            }
            if (deleteOriginals) {
                if (id == LocalVfs.id && settings.value.useTrash && entries.all { rootOf(it.path) != null }) ops.trash(entries, ::rootOf)
                else ops.delete(v, entries)
                scanIfLocal(id, entries.map { it.path })
            }
            scanIfLocal(id, listOf(target))
            Done(
                tr("Cifrado en «%1»", file),
                if (deleteOriginals) null else Undo.Made(tr("cifrar %1", what(entries.map { it.name })), id, listOf(target)),
                entries.map { it.path to target }, listOf(target),
            )
        }
    }

    /** What opening [e] needs (a password, a secret key Luna lacks…), checked before asking. */
    suspend fun decryptNeeds(loc: Loc, e: FileEntry): NeedsException = withContext(Dispatchers.IO) {
        val f = mediaFile(loc, e) ?: throw IOException(tr("No se ha podido leer «%1»", e.name))
        f.inputStream().buffered().use { Pgp.needs(it, luna.keyring) }
    }

    /**
     * «Descifrar aquí»: next to [e], with the name stored inside; a .tar becomes
     * its folder again. [onWrong] runs when the password or passphrase was wrong.
     */
    fun decrypt(loc: Loc, e: FileEntry, password: String?, keyPassphrase: String?, onWrong: () -> Unit) {
        val id = vfsIdOf(loc)
        run { ops ->
            val v = vfsById(id)
            val src = fetch(ops, loc, e)
            val dir = e.parent
            var result = ""
            ops.begin(tr("Descifrando «%1»", e.name), src.length(), bytes = true)
            try {
                src.inputStream().buffered().use { input ->
                    Pgp.decrypt(input, password?.toCharArray(), luna.keyring, keyPassphrase?.toCharArray()) { inner, modified, plain ->
                        // only a name, never a path from inside the file
                        val stored = Paths.name(inner.replace('\\', '/')).takeIf { it.isNotBlank() && it != "/" && it != ".." }
                            ?: e.name.removeSuffix(".gpg").removeSuffix(".pgp").removeSuffix(".asc")
                        if (stored.endsWith(".tar", true) || e.name.endsWith(".tar.gpg", true)) {
                            result = untar(ops, v, dir, stored.removeSuffix(".tar"), plain)
                        } else {
                            val name = Paths.freeName(stored, false) { v.exists(Paths.join(dir, it)) }
                            val target = Paths.join(dir, name)
                            try {
                                v.openWrite(target).use { ops.pump(plain, it) }
                            } catch (t: Throwable) {
                                runCatching { v.deleteOne(target, false) }
                                throw t
                            }
                            if (modified > 0) runCatching { v.setModified(target, modified) }
                            result = target
                        }
                    }
                }
            } catch (w: WrongPasswordException) {
                withContext(Dispatchers.Main) { onWrong() }
                throw w
            }
            scanIfLocal(id, listOf(result))
            Done(tr("Descifrado en «%1»", Paths.name(result)), Undo.Made(tr("descifrar «%1»", e.name), id, listOf(result)), listOf(e.path to result), listOf(result))
        }
    }

    /** A tar into a new folder [stem]; if everything was inside one folder of that name, that folder is the result. */
    private suspend fun untar(ops: FileOps, v: Vfs, dir: String, stem: String, input: java.io.InputStream): String {
        val out = Paths.join(dir, Paths.freeName(stem, true) { v.exists(Paths.join(dir, it)) })
        v.mkdir(out)
        try {
            Archives.readTar(input, v, out, ops)
        } catch (t: Throwable) {
            runCatching { v.delete(FileEntry(Paths.name(out), out, true, 0, 0)) }
            throw t
        }
        // carpeta.tar.gpg holds carpeta/…: don't leave carpeta/carpeta/…
        val inside = v.list(out)
        val only = inside.singleOrNull()
        if (only != null && only.isDir && only.name == stem) {
            val tmp = Paths.join(dir, ".luna-${System.nanoTime()}")
            if (v.move(only.path, tmp)) {
                v.deleteOne(out, true)
                if (v.move(tmp, out)) return out
                v.move(tmp, only.path)
            }
        }
        return out
    }

    fun importKeys(uri: Uri) = run {
        val n = getApplication<Application>().contentResolver.openInputStream(uri)?.use { luna.keyring.import(it) } ?: 0
        Done(if (n == 1) tr("Clave importada") else tr("%1 claves importadas", n))
    }

    fun deleteKey(fingerprint: String) = run {
        luna.keyring.delete(fingerprint)
        Done(tr("Clave borrada"))
    }

    // ---- images ----

    /** One after another; the ones that can't be done are noted and the rest go on. */
    private suspend fun <T> eachImage(ops: FileOps, title: String, entries: List<FileEntry>, work: (File) -> T): List<Pair<FileEntry, T>> {
        ops.begin(title, entries.size.toLong())
        return entries.mapNotNull { e ->
            currentCoroutineContext().ensureActive()
            ops.current(e.name)
            val made = try {
                e to work(File(e.path))
            } catch (x: IOException) {
                ops.errors += tr("No se ha podido con «%1»: %2", e.name, reason(x))
                null
            }
            ops.next()
            made
        }
    }

    fun rotate(loc: Loc, entries: List<FileEntry>, degrees: Int) {
        clearSelection()
        run { ops ->
            val names = what(entries.map { it.name })
            val done = eachImage(ops, tr("Girando %1", names), entries) { Images.rotate(it, degrees) }.map { it.first }
            scan(done.map { it.path })
            Done(if (done.size == 1) tr("«%1» girada", done[0].name) else tr("%1 imágenes giradas", done.size), paths = done.map { it.path to it.path })
        }
    }

    fun resize(loc: Loc, entries: List<FileEntry>, maxSide: Int) = copies(entries, tr("Reduciendo %1", what(entries.map { it.name }))) { Images.resize(it, maxSide) }

    fun convert(loc: Loc, entries: List<FileEntry>, format: ImageFormat) = copies(entries, tr("Convirtiendo %1", what(entries.map { it.name }))) { Images.convert(it, format) }

    private fun copies(entries: List<FileEntry>, title: String, work: (File) -> File) {
        clearSelection()
        run { ops ->
            val made = eachImage(ops, title, entries, work).map { (e, f) -> e.path to f.path }
            val paths = made.map { it.second }
            scan(paths)
            if (made.isEmpty()) return@run Done()
            val names = what(paths.map { Paths.name(it) })
            Done(if (made.size == 1) tr("Creada %1", names) else tr("Creadas %1 imágenes", made.size), Undo.Made(tr("crear %1", names), LocalVfs.id, paths), made, paths)
        }
    }

    // ---- properties ----

    suspend fun tally(loc: Loc, entries: List<FileEntry>): Tally = withContext(Dispatchers.IO) {
        FileOps().tally(vfs(loc), entries)
    }

    suspend fun permissions(loc: Loc, e: FileEntry): Perms? = withContext(Dispatchers.IO) {
        runCatching { vfs(loc).permissions(e.path) }.getOrNull()
    }

    /** chmod, on [e] or (with [recursive]) everything inside it too. */
    fun chmod(loc: Loc, e: FileEntry, mode: Int, recursive: Boolean) = run { ops ->
        val v = vfs(loc)
        ops.begin(tr("Cambiando los permisos de «%1»", e.name))
        suspend fun apply(x: FileEntry) {
            currentCoroutineContext().ensureActive()
            ops.current(x.name)
            // what's inside: folders also get x wherever they get r, or they couldn't be entered
            val m = if (x.path != e.path && x.isDir) mode or ((mode and 0b100100100) shr 2) else mode
            v.chmod(x.path, m)
            if (recursive && x.isDir && !x.isLink) v.list(x.path).forEach { apply(it) }
        }
        apply(e)
        Done(tr("Permisos cambiados"))
    }

    /** "Qué ocupa espacio": each item in [loc] with its size (folders added up), biggest first. */
    suspend fun usage(loc: Loc, onPartial: (List<Pair<FileEntry, Long>>) -> Unit): Unit = withContext(Dispatchers.IO) {
        val v = vfs(loc)
        val kids = v.list(loc.path).filter { it.name != Trash.DIR }
        val sizes = kids.associateWith { if (it.isDir && !it.isLink) -1L else it.size }.toMutableMap()
        var last = 0L
        fun emit() {
            val snap = sizes.entries.map { it.key to it.value }.sortedByDescending { it.second }
            viewModelScope.launch(Dispatchers.Main) { onPartial(snap) }
        }
        emit()
        for (k in kids.filter { it.isDir && !it.isLink }) {
            currentCoroutineContext().ensureActive()
            sizes[k] = if (v === LocalVfs) dirSize(File(k.path)) else FileOps().tally(v, listOf(k)).bytes
            if (System.nanoTime() - last > 200_000_000) {
                last = System.nanoTime()
                emit()
            }
        }
        emit()
    }

    /** The names there are in each of [dirs], for the batch rename to see which ones are taken. */
    suspend fun namesIn(loc: Loc, dirs: List<String>): Map<String, Set<String>> = withContext(Dispatchers.IO) {
        val v = vfs(loc)
        dirs.associateWith { d -> runCatching { v.list(d).mapTo(HashSet()) { it.name } }.getOrDefault(emptySet<String>()) }
    }

    /**
     * Local files for [entries], downloading remote ones to the cache first
     * (with the progress card), then [then] on the main thread.
     */
    fun localFiles(loc: Loc, entries: List<FileEntry>, then: (List<File>) -> Unit) {
        if (loc !is Loc.Remote) {
            then(entries.map { File(it.path) })
            return
        }
        run { ops ->
            val out = entries.map { e ->
                val target = File(getApplication<Application>().cacheDir, "sftp/${loc.serverId}/${e.path.trimStart('/')}")
                target.parentFile?.mkdirs()
                // a fresh download each time: the server copy may have changed
                target.delete()
                ops.transfer(vfs(loc), listOf(e), LocalVfs, target.parent!!, move = false)
                target
            }
            // one that didn't come has already said why
            Done(then = { if (ops.errors.isEmpty() && !ops.cancelled) then(out) })
        }
    }

    /**
     * A local copy of [e] for the viewer and Propiedades, without the progress card.
     * Remote files land in the cache and are fetched again only when they changed;
     * null when bigger than [maxBytes] or unreachable.
     */
    suspend fun mediaFile(loc: Loc, e: FileEntry, maxBytes: Long = Long.MAX_VALUE): File? = withContext(Dispatchers.IO) {
        if (loc !is Loc.Remote) return@withContext File(e.path)
        if (e.size > maxBytes) return@withContext null
        runCatching {
            val target = File(getApplication<Application>().cacheDir, "sftp/${loc.serverId}/${e.path.trimStart('/')}")
            if (target.length() != e.size || target.lastModified() != e.modified) {
                target.parentFile?.mkdirs()
                val part = File(target.path + ".part")
                vfs(loc).openRead(e.path).use { input -> part.outputStream().use { input.copyTo(it) } }
                part.renameTo(target)
                if (e.modified > 0) target.setLastModified(e.modified)
            }
            target
        }.getOrNull()
    }

    /** "Descargar": remote files to the phone's Download folder. */
    fun download(loc: Loc, entries: List<FileEntry>) = run { ops ->
        val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
        val t = ops.transfer(vfs(loc), entries, LocalVfs, dl, move = false)
        scan(t.created)
        if (t.pairs.isEmpty()) return@run Done()
        val names = what(entries.map { it.name })
        Done(tr("Descargado en Descargas"), Undo.Made(tr("descargar %1", names), LocalVfs.id, t.created - t.replaced), t.pairs)
    }

    // ---- other apps ----

    /** «Guardar en Luna»: what another app shares, copied into [dest]. */
    fun saveShared(s: Shared, dest: Loc) {
        shared = null
        val id = vfsIdOf(dest)
        run { ops ->
            val v = vfsById(id)
            ops.begin(tr("Guardando %1", what(s.names)), s.sizes.filter { it > 0 }.sum(), bytes = true)
            val made = ArrayList<String>()
            for ((i, name) in s.names.withIndex()) {
                currentCoroutineContext().ensureActive()
                ops.current(name)
                val target = Paths.join(dest.path, Paths.freeName(name, false) { v.exists(Paths.join(dest.path, it)) })
                val tmp = temporary(v, target)
                try {
                    val input = if (s.text != null) s.text.byteInputStream() else getApplication<Application>().contentResolver.openInputStream(s.uris[i]) ?: throw IOException(tr("ya no está"))
                    input.use { from -> v.openWrite(tmp).use { to -> ops.pump(from, to) } }
                    if (!v.move(tmp, target)) throw IOException(tr("no se ha podido poner en su sitio"))
                    made += target
                } catch (e: Exception) {
                    runCatching { v.deleteOne(tmp, false) }
                    if (e is CancellationException) throw e
                    ops.errors += tr("No se ha podido guardar «%1»: %2", name, reason(e))
                }
            }
            scanIfLocal(id, made)
            if (made.isEmpty()) return@run Done()
            val names = what(made.map { Paths.name(it) })
            Done(
                if (made.size == 1) tr("%1 guardado en «%2»", names, Paths.name(dest.path)) else tr("%1 guardados en «%2»", names, Paths.name(dest.path)),
                Undo.Made(tr("guardar %1", names), id, made), made.map { it to it }, made, then = { if (made.isNotEmpty()) reveal(dest, made[0]) },
            )
        }
    }

    /** A file or a folder that another app asks Luna to open. */
    fun openFromOutside(uri: Uri, mime: String?) = viewModelScope.launch {
        val app = getApplication<Application>()
        val path = withContext(Dispatchers.IO) { Outside.path(app, uri) }
        val f = path?.let(::File)
        when {
            f?.isDirectory == true -> browse(Loc.Local(f.path))
            else -> {
                val local = withContext(Dispatchers.IO) { f?.takeIf { it.canRead() } ?: Outside.copy(app, uri, mime) }
                    ?: return@launch say(tr("No se puede abrir lo que ha mandado la otra aplicación"))
                val e = LocalVfs.entry(local)
                val loc = Loc.Local(Paths.parent(local.path))
                when {
                    ImageViewer.canShow(e) -> open(Route.Viewer(loc, listOf(e), 0))
                    Previews.canShow(e) -> open(Route.Preview(loc, listOf(e), 0))
                    // nothing to show it with: at least its folder, if it has one
                    f != null -> reveal(loc, f.path)
                    else -> say(tr("Luna no tiene vista previa para «%1»", e.name))
                }
            }
        }
    }

    // ---- comparing folders ----

    /** Both sides, connected and with their real paths. */
    suspend fun compare(a: Loc, b: Loc, hidden: Boolean, contents: Boolean, step: (Int) -> Unit): List<Compare.Item> = withContext(Dispatchers.IO) {
        Compare.compare(vfs(a), a.path, vfs(b), b.path, hidden, contents, step)
    }

    /**
     * Copies what's only in [from], or newer there, to [to], over what there is. Nothing is
     * deleted, and only what replaced nothing can be undone: there'd be nothing to put back.
     */
    fun copyCompared(from: Loc, to: Loc, pairs: List<Pair<String, String>>) = run { ops ->
        val dst = vfsIdOf(to)
        val t = ops.copyOver(vfsById(vfsIdOf(from)), pairs, vfsById(dst), tr("Copiando a «%1»", Paths.name(to.path)))
        scanIfLocal(dst, t.created)
        if (t.pairs.isEmpty()) return@run Done()
        val names = what(t.pairs.map { Paths.name(it.first) })
        Done(
            if (t.pairs.size == 1) tr("%1 copiado en «%2»", names, Paths.name(to.path)) else tr("%1 copiados en «%2»", names, Paths.name(to.path)),
            (t.created - t.replaced).takeIf { it.isNotEmpty() }?.let { Undo.Made(tr("copiar %1", names), dst, it) }, t.pairs,
        )
    }

    fun reloadVolumes() = luna.volumes.refresh()
}
