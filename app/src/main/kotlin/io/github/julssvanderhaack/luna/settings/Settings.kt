package io.github.julssvanderhaack.luna.settings

import io.github.julssvanderhaack.luna.tr
import android.content.Context
import android.os.Environment
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.SortBy
import io.github.julssvanderhaack.luna.fs.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

private val Context.store by preferencesDataStore("settings")

/** The phone's own SFTP server, for the PC to connect to. */
data class ServerConfig(
    val port: Int = 2222,
    val user: String = "luna",
    val password: String = "",
    /** OpenSSH authorized_keys lines; with any, the PC can log in without the password. */
    val authorizedKeys: String = "",
    /** What the PC sees as "/". */
    val root: String = Environment.getExternalStorageDirectory().path,
    val readOnly: Boolean = false,
)

/** How ordinary folders are shown (photo and video shortcuts keep their own grid/list). */
enum class ViewMode(val label: String) {
    LIST(tr("Lista")),
    COMPACT(tr("Compacta")),
    DETAILS(tr("Detallada")),
    GRID(tr("Cuadrícula")),
    TREE(tr("Árbol")),
}

/** The interface of desktop Luna, for when the phone is on a big screen. */
enum class DeskMode(val label: String) {
    AUTO(tr("En DeX y otros escritorios")), ALWAYS(tr("Siempre")), NEVER(tr("Nunca"))
}

/** Its views, in the order of Ctrl+1…6. */
enum class DeskView(val label: String) {
    ICONS(tr("Iconos")), COMPACT(tr("Compacta")), LIST(tr("Lista")), DETAILS(tr("Lista detallada")), TREE(tr("Árbol")), COLUMNS(tr("Columnas"))
}

/** How desktop mode looks and behaves; the same defaults as desktop Luna. */
data class DeskSettings(
    val mode: DeskMode = DeskMode.AUTO,
    val view: DeskView = DeskView.ICONS,
    /** Steps of [ICON_SIZES] and [LIST_SIZES]. */
    val iconZoom: Int = 2,
    val listZoom: Int = 1,
    /** Letter size, 14 as it comes. */
    val font: Int = 14,
    val sidebar: Boolean = true,
    val sidebarWidth: Int = 230,
    /** One click opens instead of selecting. */
    val singleClick: Boolean = false,
    /** «Tarjetas»: the icon view in cards, and line icons in the lists. */
    val cards: Boolean = false,
) {
    val icon get() = ICON_SIZES[iconZoom.coerceIn(ICON_SIZES.indices)]
    val listIcon get() = LIST_SIZES[listZoom.coerceIn(LIST_SIZES.indices)]

    companion object {
        val ICON_SIZES = listOf(32, 48, 64, 96, 128, 192)
        val LIST_SIZES = listOf(16, 22, 32, 48)
    }
}

/** How files are drawn when they have no thumbnail; «Tarjetas» is also how they're laid out in a grid. */
enum class IconStyle(val label: String) {
    CID(tr("Los de Cid")),
    CARDS(tr("Tarjetas")),
    KIND(tr("Un dibujo por tipo")),
}

data class AppSettings(
    val theme: String = DEFAULT_THEME,
    val dynamicColor: Boolean = false,
    val showHidden: Boolean = false,
    val sort: SortOrder = SortOrder(),
    /** Grid or list, remembered apart for photo/video shortcuts and for ordinary folders. */
    val gridMedia: Boolean = true,
    val viewFiles: ViewMode = ViewMode.LIST,
    /** Text, Markdown, archives and Office files open in Luna's own preview on tap. */
    val openInLuna: Boolean = true,
    /** Delete moves to the trash; off = deleted for good straight away. */
    val useTrash: Boolean = true,
    /** What's been in the trash for longer than this many days goes for good; 0 = never. */
    val trashDays: Int = 0,
    /** Headings in ordinary folders, and in the camera, photo and video shortcuts. */
    val group: GroupBy = GroupBy.NONE,
    val groupMedia: GroupBy = GroupBy.MONTH,
    /** Lists say what each folder takes up, with a bar to compare them. */
    val folderSizes: Boolean = false,
    /** The tabs that were open come back when Luna starts. */
    val restoreTabs: Boolean = true,
    /** The phone's icons for files, without «Tarjetas»: Cid's, a badge with the language's letters in its usual colour; or a drawing of the kind. */
    val badges: Boolean = true,
    val desk: DeskSettings = DeskSettings(),
    /** Folder paths ("sftp:<id>:<path>" for remote ones), in the order they were added. */
    val favorites: List<String> = emptyList(),
    val server: ServerConfig = ServerConfig(),
) {
    val icons get() = if (desk.cards) IconStyle.CARDS else if (badges) IconStyle.CID else IconStyle.KIND

    companion object {
        const val DEFAULT_THEME = "cobalt2"
    }
}

class Settings(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val hidden = booleanPreferencesKey("show_hidden")
        val sortBy = stringPreferencesKey("sort_by")
        val sortDesc = booleanPreferencesKey("sort_desc")
        val foldersFirst = booleanPreferencesKey("folders_first")
        val gridMedia = booleanPreferencesKey("grid_media")
        val gridFiles = booleanPreferencesKey("grid_files")
        val viewFiles = stringPreferencesKey("view_files")
        val openInLuna = booleanPreferencesKey("open_in_luna")
        val useTrash = booleanPreferencesKey("use_trash")
        val trashDays = intPreferencesKey("trash_days")
        val group = stringPreferencesKey("group")
        val groupMedia = stringPreferencesKey("group_media")
        val folderSizes = booleanPreferencesKey("folder_sizes")
        val restoreTabs = booleanPreferencesKey("restore_tabs")
        val badges = booleanPreferencesKey("badges")
        val deskMode = stringPreferencesKey("desk_mode")
        val deskView = stringPreferencesKey("desk_view")
        val deskIconZoom = intPreferencesKey("desk_icon_zoom")
        val deskListZoom = intPreferencesKey("desk_list_zoom")
        val deskFont = intPreferencesKey("desk_font")
        val deskSidebar = booleanPreferencesKey("desk_sidebar")
        val deskSidebarWidth = intPreferencesKey("desk_sidebar_width")
        val deskSingleClick = booleanPreferencesKey("desk_single_click")
        val deskCards = booleanPreferencesKey("desk_cards")
        val favorites = stringPreferencesKey("favorites")
        val port = intPreferencesKey("server_port")
        val user = stringPreferencesKey("server_user")
        val password = stringPreferencesKey("server_password")
        val keys = stringPreferencesKey("server_keys")
        val root = stringPreferencesKey("server_root")
        val readOnly = booleanPreferencesKey("server_read_only")
    }

    /** The value called [name], or [default] if it isn't one (a setting from another version). */
    private inline fun <reified T : Enum<T>> named(name: String?, default: T): T = enumValues<T>().firstOrNull { it.name == name } ?: default

    val flow: Flow<AppSettings> = context.store.data.map { p ->
        val d = ServerConfig()
        val desk = DeskSettings()
        AppSettings(
            theme = p[K.theme] ?: AppSettings.DEFAULT_THEME,
            dynamicColor = p[K.dynamic] ?: false,
            showHidden = p[K.hidden] ?: false,
            sort = SortOrder(
                by = named(p[K.sortBy], SortBy.NAME),
                descending = p[K.sortDesc] ?: false,
                foldersFirst = p[K.foldersFirst] ?: true,
            ),
            gridMedia = p[K.gridMedia] ?: true,
            // 0.4 only had a grid/list switch
            viewFiles = named(p[K.viewFiles], if (p[K.gridFiles] == true) ViewMode.GRID else ViewMode.LIST),
            openInLuna = p[K.openInLuna] ?: true,
            useTrash = p[K.useTrash] ?: true,
            trashDays = p[K.trashDays] ?: 0,
            group = named(p[K.group], GroupBy.NONE),
            groupMedia = named(p[K.groupMedia], GroupBy.MONTH),
            folderSizes = p[K.folderSizes] ?: false,
            restoreTabs = p[K.restoreTabs] ?: true,
            badges = p[K.badges] ?: true,
            desk = DeskSettings(
                mode = named(p[K.deskMode], desk.mode),
                view = named(p[K.deskView], desk.view),
                iconZoom = p[K.deskIconZoom] ?: desk.iconZoom,
                listZoom = p[K.deskListZoom] ?: desk.listZoom,
                font = p[K.deskFont] ?: desk.font,
                sidebar = p[K.deskSidebar] ?: desk.sidebar,
                sidebarWidth = p[K.deskSidebarWidth] ?: desk.sidebarWidth,
                singleClick = p[K.deskSingleClick] ?: desk.singleClick,
                cards = p[K.deskCards] ?: desk.cards,
            ),
            favorites = p[K.favorites]?.lines()?.filter { it.isNotBlank() } ?: emptyList(),
            server = ServerConfig(
                port = p[K.port] ?: d.port,
                user = p[K.user] ?: d.user,
                password = p[K.password] ?: "",
                authorizedKeys = p[K.keys] ?: "",
                root = p[K.root] ?: d.root,
                readOnly = p[K.readOnly] ?: false,
            ),
        )
    }

    private suspend fun set(block: (MutablePreferences) -> Unit) {
        context.store.edit { block(it) }
    }

    suspend fun setTheme(name: String) = set { it[K.theme] = name }
    suspend fun setDynamicColor(on: Boolean) = set { it[K.dynamic] = on }
    suspend fun setShowHidden(on: Boolean) = set { it[K.hidden] = on }
    suspend fun setSort(s: SortOrder) = set {
        it[K.sortBy] = s.by.name
        it[K.sortDesc] = s.descending
        it[K.foldersFirst] = s.foldersFirst
    }
    suspend fun setGridMedia(on: Boolean) = set { it[K.gridMedia] = on }
    suspend fun setView(v: ViewMode) = set { it[K.viewFiles] = v.name }
    suspend fun setOpenInLuna(on: Boolean) = set { it[K.openInLuna] = on }
    suspend fun setUseTrash(on: Boolean) = set { it[K.useTrash] = on }
    suspend fun setTrashDays(days: Int) = set { it[K.trashDays] = days }
    suspend fun setGroup(g: GroupBy) = set { it[K.group] = g.name }
    suspend fun setGroupMedia(g: GroupBy) = set { it[K.groupMedia] = g.name }
    suspend fun setFolderSizes(on: Boolean) = set { it[K.folderSizes] = on }
    suspend fun setRestoreTabs(on: Boolean) = set { it[K.restoreTabs] = on }
    suspend fun setBadges(on: Boolean) = set { it[K.badges] = on }
    suspend fun setDesk(d: DeskSettings) = set {
        it[K.deskMode] = d.mode.name
        it[K.deskView] = d.view.name
        it[K.deskIconZoom] = d.iconZoom
        it[K.deskListZoom] = d.listZoom
        it[K.deskFont] = d.font
        it[K.deskSidebar] = d.sidebar
        it[K.deskSidebarWidth] = d.sidebarWidth
        it[K.deskSingleClick] = d.singleClick
        it[K.deskCards] = d.cards
    }
    suspend fun setFavorites(list: List<String>) = set { it[K.favorites] = list.joinToString("\n") }

    suspend fun setServer(c: ServerConfig) = set {
        it[K.port] = c.port
        it[K.user] = c.user
        it[K.password] = c.password
        it[K.keys] = c.authorizedKeys
        it[K.root] = c.root
        it[K.readOnly] = c.readOnly
    }

    /**
     * The server config, with a random password made up the first time. It goes through the same queue
     * as the changes, so that the server and its screen can't make up one each, and the server doesn't
     * start without what you've just written.
     */
    suspend fun serverConfig(): ServerConfig {
        set { if (it[K.password].isNullOrEmpty()) it[K.password] = newPassword() }
        return flow.first().server
    }

    companion object {
        /** Easy to type on a PC: no look-alikes (0/O, 1/l/I). */
        fun newPassword(): String {
            val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
            val r = SecureRandom()
            return (1..10).map { alphabet[r.nextInt(alphabet.length)] }.joinToString("")
        }
    }
}
