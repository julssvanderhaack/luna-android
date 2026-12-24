package io.github.julssvanderhaack.luna.ui

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import io.github.julssvanderhaack.luna.fs.Category
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Tag
import io.github.julssvanderhaack.luna.remote.Found
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.ui.desk.Pane

/** Where a file list comes from. */
sealed interface Loc {
    data class Local(val path: String) : Loc
    /** An empty [path] means the server's start folder, resolved on connect. */
    data class Remote(val serverId: String, val path: String = "") : Loc
    data class Media(val category: Category) : Loc
    /** Everything with a colour, or «Destacados» when [tag] is null. */
    data class Labelled(val tag: Tag?) : Loc
    /** The drives, like «Este equipo» on the desktop. The phone's interface has its home screen instead. */
    data object Computer : Loc
    /** The trash of every drive. The phone's interface has a screen of its own for it. */
    data object Bin : Loc
}

val Loc.path get() = when (this) {
    is Loc.Local -> path
    is Loc.Remote -> path
    else -> ""
}

/** A real folder, where things can be put; not a collection of files from all over. */
val Loc.isFolder get() = this is Loc.Local || this is Loc.Remote

/** The form favourites, visits and sessions are stored in. */
val Loc.key get() = when (this) {
    is Loc.Local -> path
    is Loc.Remote -> "sftp:$serverId:$path"
    is Loc.Media -> "media:${category.name}"
    is Loc.Labelled -> "label:${tag?.name.orEmpty()}"
    Loc.Computer -> "luna:computer"
    Loc.Bin -> "luna:trash"
}

fun locFromKey(key: String): Loc? = when {
    key.startsWith("sftp:") -> key.removePrefix("sftp:").split(':', limit = 2).takeIf { it.size == 2 }?.let { Loc.Remote(it[0], it[1]) }
    key.startsWith("media:") -> Category.entries.firstOrNull { it.name == key.removePrefix("media:") }?.let { Loc.Media(it) }
    key == "label:" -> Loc.Labelled(null)
    key.startsWith("label:") -> Tag.entries.firstOrNull { it.name == key.removePrefix("label:") }?.let { Loc.Labelled(it) }
    key == "luna:computer" -> Loc.Computer
    key == "luna:trash" -> Loc.Bin
    key.startsWith("/") -> Loc.Local(key)
    else -> null
}

/** A folder in the same place as [this] (a file from Recientes opens its real folder). */
fun Loc.at(path: String): Loc = when (this) {
    is Loc.Remote -> copy(path = path)
    else -> Loc.Local(path)
}

sealed interface Route {
    data object Home : Route
    data class Browse(val loc: Loc) : Route
    data object PhoneServer : Route
    /** Null = a new server, filled in from [found] when it came from the network. */
    data class EditServer(val id: String?, val found: Found? = null) : Route
    data object Settings : Route
    data object Themes : Route
    data class ThemeEditor(val base: String, val editing: Boolean) : Route
    data object Trash : Route
    data object Keys : Route
    data class Usage(val loc: Loc) : Route
    data class Duplicates(val roots: List<String>) : Route
    /** [b] null: still to be chosen. */
    data class Compare(val a: Loc, val b: Loc?) : Route
    /** What's running and what has been done. */
    data object Operations : Route
    /** The keyboard's shortcuts. */
    data object Shortcuts : Route

    /**
     * Luna's own photo viewer over [images], starting at [start]. Not a data class:
     * the back stack keys screens by toString, and a whole folder in there would be slow.
     */
    class Viewer(val loc: Loc, val images: List<FileEntry>, val start: Int) : Route {
        override fun toString() = "Viewer(${loc.key}|${images.getOrNull(start)?.path})"
    }

    /** Space-bar preview of desktop Luna: text, Markdown, PDF, archives, Office, songs; swipes through [files]. */
    class Preview(val loc: Loc, val files: List<FileEntry>, val start: Int) : Route {
        override fun toString() = "Preview(${loc.key}|${files.getOrNull(start)?.path})"
    }
}

/** Copied or cut files waiting for "Pegar". [vfsId] says which file system they're on. */
data class Clip(val vfsId: String, val entries: List<FileEntry>, val cut: Boolean)

/** A snackbar line, optionally with a button ("Deshacer"). */
data class Message(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null)

/** Files, or a piece of [text], that another app hands over to be kept. */
class Shared(val names: List<String>, val sizes: List<Long>, val uris: List<Uri>, val text: String? = null)

/** What went wrong in an operation, for the «Hubo problemas» dialog. */
data class Problems(val title: String, val errors: List<String>)

/** One tab: its own history of screens and, in desktop mode, one or two folders side by side. */
class Tab(val id: Int) {
    /** In desktop mode, home and what's open over the folders (Ajustes, Temas…). */
    val stack: SnapshotStateList<Route> = mutableStateListOf(Route.Home)

    /** Pinned ones go first and aren't closed until they're let go. */
    var pinned by mutableStateOf(false)

    val panes: SnapshotStateList<Pane> = mutableStateListOf()
    var active by mutableIntStateOf(0)

    /** How much of the width the first pane takes. */
    var split by mutableFloatStateOf(0.5f)

    val pane get() = panes[active.coerceIn(panes.indices)]
    val other get() = if (panes.size > 1) panes[1 - active.coerceIn(0, 1)] else null

    /** From the phone's screens to the desktop's: [here] is the folder that was open. */
    fun enterDesk(here: Loc, view: DeskView) {
        if (panes.isEmpty()) panes.add(Pane(here, view)) else if (pane.loc != here) pane.go(here)
        stack.removeAll { it is Route.Browse || it == Route.Trash }
    }

    fun leaveDesk() {
        val over = stack.drop(1)
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        when (val here = pane.loc) {
            Loc.Computer -> {}
            Loc.Bin -> stack.add(Route.Trash)
            else -> stack.add(Route.Browse(here))
        }
        stack.addAll(over)
    }

    fun state() = TabState(
        id, stack.mapNotNull { (it as? Route.Browse)?.loc }.ifEmpty { if (panes.isEmpty()) emptyList() else listOf(pane.loc) },
        pinned, panes.map { PaneState(it.loc, it.view) }, active, split,
    )
}
