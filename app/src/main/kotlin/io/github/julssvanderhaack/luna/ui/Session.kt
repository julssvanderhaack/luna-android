package io.github.julssvanderhaack.luna.ui

import io.github.julssvanderhaack.luna.fs.writeWhole
import io.github.julssvanderhaack.luna.settings.DeskView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** One folder of a tab in desktop mode. */
data class PaneState(val loc: Loc, val view: DeskView)

/**
 * What's remembered of a tab: the folders it has been through (the last one is where it is)
 * and, if it was used in desktop mode, its one or two panes.
 */
data class TabState(
    val id: Int,
    val places: List<Loc>,
    val pinned: Boolean = false,
    val panes: List<PaneState> = emptyList(),
    val active: Int = 0,
    val split: Float = 0.5f,
)

/** Some tabs and which one is on screen. */
data class Layout(val tabs: List<TabState>, val current: Int = 0) {
    /** Something that would be a pity to lose: one plain tab isn't. */
    val worthKeeping get() = tabs.size > 1 || tabs.any { it.pinned || it.panes.size > 1 }

    fun toJson(): JSONObject = JSONObject().put("current", current).put(
        "tabs",
        JSONArray(
            tabs.map { t ->
                JSONObject().put("id", t.id).put("pinned", t.pinned).put("active", t.active).put("split", t.split.toDouble())
                    .put("places", JSONArray(t.places.map { it.key }))
                    .put("panes", JSONArray(t.panes.map { JSONObject().put("loc", it.loc.key).put("view", it.view.name) }))
            },
        ),
    )

    companion object {
        /** Null if there's nothing in it that makes sense. */
        fun fromJson(o: JSONObject): Layout? {
            val a = o.optJSONArray("tabs") ?: return null
            val tabs = (0 until a.length()).mapNotNull { i ->
                val t = a.optJSONObject(i) ?: return@mapNotNull null
                val places = t.optJSONArray("places") ?: JSONArray()
                val panes = t.optJSONArray("panes") ?: JSONArray()
                TabState(
                    id = t.optInt("id", i),
                    places = (0 until places.length()).mapNotNull { locFromKey(places.optString(it)) },
                    pinned = t.optBoolean("pinned"),
                    panes = (0 until panes.length()).mapNotNull { j ->
                        val p = panes.optJSONObject(j) ?: return@mapNotNull null
                        val loc = locFromKey(p.optString("loc")) ?: return@mapNotNull null
                        PaneState(loc, DeskView.entries.firstOrNull { it.name == p.optString("view") } ?: DeskView.ICONS)
                    }.take(2),
                    active = t.optInt("active").coerceIn(0, 1),
                    split = t.optDouble("split", 0.5).toFloat().coerceIn(0.1f, 0.9f),
                )
            }
            if (tabs.isEmpty()) return null
            return Layout(tabs, o.optInt("current").coerceIn(tabs.indices))
        }
    }
}

/** «Espacio de trabajo»: some tabs with a name, to go back to. */
data class Workspace(val name: String, val layout: Layout)

/** The tabs of the last time (session.json) and the saved workspaces (workspaces.json). */
class SessionStore(dir: File) {
    private val session = File(dir, "session.json")
    private val spaces = File(dir, "workspaces.json")

    /** The tabs, and whether they're to come back when Luna is opened anew (and not only when Android had closed it). */
    fun last(): Pair<Layout, Boolean>? = runCatching {
        val o = JSONObject(session.readText())
        Layout.fromJson(o)?.let { it to o.optBoolean("again") }
    }.getOrNull()

    fun save(l: Layout, again: Boolean) {
        runCatching { session.writeWhole(l.toJson().put("again", again).toString()) }
    }

    fun workspaces(): List<Workspace> = runCatching { read() }.getOrDefault(emptyList())

    private fun read(): List<Workspace> {
        if (!spaces.exists()) return emptyList()
        val a = JSONArray(spaces.readText())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Layout.fromJson(o)?.let { Workspace(o.optString("name"), it) }
        }
    }

    /** One with that name is replaced. If the file can't be understood it isn't written over: that's an error. */
    @Synchronized
    fun saveWorkspace(w: Workspace) = write(read().filter { !it.name.equals(w.name, ignoreCase = true) } + w)

    @Synchronized
    fun deleteWorkspace(name: String) = write(read().filter { it.name != name })

    private fun write(list: List<Workspace>) {
        try {
            spaces.writeWhole(JSONArray(list.sortedBy { it.name.lowercase() }.map { it.layout.toJson().put("name", it.name) }).toString())
        } catch (e: org.json.JSONException) {
            throw IOException(e)
        }
    }
}
