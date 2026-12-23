package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Desktop Luna's seven colours, in its order. */
enum class Tag(val label: String) {
    RED(tr("Rojo")), ORANGE(tr("Naranja")), YELLOW(tr("Amarillo")), GREEN(tr("Verde")), BLUE(tr("Azul")), PURPLE(tr("Morado")), GRAY(tr("Gris"))
}

/** If [path] is [old] or inside it, where that is under [new]; null if it has nothing to do with it. */
fun rebase(path: String, old: String, new: String): String? = when {
    path == old -> new
    Paths.isInside(path, old) -> new.trimEnd('/') + path.substring(old.trimEnd('/').length)
    else -> null
}

/** [path] after [moves], worked out all at once so two that swap names don't both end up in one. */
fun followed(path: String, moves: List<Pair<String, String>>): String = moves.firstNotNullOfOrNull { (old, new) -> rebase(path, old, new) } ?: path

/** Which files are starred («Destacados») and which have a colour, newest first; at most one colour each. */
data class Labels(val starred: List<String> = emptyList(), val tags: List<Pair<String, Tag>> = emptyList()) {
    private val stars = starred.toHashSet()
    private val colours = HashMap<String, Tag>().apply { tags.forEach { (p, t) -> putIfAbsent(p, t) } }

    fun isStarred(path: String) = path in stars
    fun tagOf(path: String): Tag? = colours[path]
    fun with(tag: Tag): List<String> = tags.filter { it.second == tag }.map { it.first }

    /** Colours something has. */
    val used: List<Tag> = colours.values.toSortedSet().toList()

    fun star(paths: List<String>) = copy(starred = paths.filter { it !in stars }.distinct() + starred)
    fun unstar(paths: List<String>) = paths.toSet().let { gone -> copy(starred = starred.filter { it !in gone }) }

    /** Null takes the colour away. The one it already had leaves it where it was in the list. */
    fun tag(paths: List<String>, tag: Tag?): Labels {
        val changing = paths.filter { tag == null || colours[it] != tag }.distinct()
        val gone = changing.toSet()
        return copy(tags = (if (tag == null) emptyList() else changing.map { it to tag }) + tags.filter { it.first !in gone })
    }

    /** Files moved or renamed inside Luna take their star and their colour along, and so does what's in a folder that moves. */
    fun follow(moves: List<Pair<String, String>>): Labels {
        if (moves.isEmpty() || starred.isEmpty() && tags.isEmpty()) return this
        return Labels(starred.map { followed(it, moves) }.distinct(), tags.map { (p, t) -> followed(p, moves) to t }.distinctBy { it.first })
    }
}

/** [Labels] in a file of the app's own: nothing is written into the files themselves. */
class LabelStore(dir: File) {
    private val file = File(dir, "labels.json")
    private val _labels = MutableStateFlow(load())
    val labels: StateFlow<Labels> = _labels

    private fun load(): Labels = runCatching {
        val o = JSONObject(file.readText())
        val s = o.optJSONArray("starred") ?: JSONArray()
        val t = o.optJSONArray("tags") ?: JSONArray()
        Labels(
            (0 until s.length()).map { s.getString(it) },
            (0 until t.length()).mapNotNull { i ->
                val pair = t.getJSONArray(i)
                Tag.entries.getOrNull(pair.getInt(1))?.let { pair.getString(0) to it }
            },
        )
    }.getOrDefault(Labels())

    /** Blocking (a small file). */
    @Synchronized
    fun change(how: (Labels) -> Labels) {
        val new = how(_labels.value)
        if (new == _labels.value) return
        _labels.value = new
        val o = JSONObject().put("starred", JSONArray(new.starred)).put("tags", JSONArray(new.tags.map { (p, t) -> JSONArray().put(p).put(t.ordinal) }))
        runCatching { file.writeWhole(o.toString()) }
    }
}

/** Written aside and renamed, so being killed half-way leaves the old one and not half of the new one. */
fun File.writeWhole(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        tmp.delete()
        writeText(text)
    }
}
