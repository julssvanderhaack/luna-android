package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import java.io.File

enum class Age(val label: String, val millis: Long) {
    ANY(tr("Cualquier fecha"), 0),
    DAY(tr("Últimas 24 horas"), 86_400_000),
    WEEK(tr("Última semana"), 7 * 86_400_000L),
    MONTH(tr("Último mes"), 30 * 86_400_000L),
    YEAR(tr("Último año"), 365 * 86_400_000L),
}

enum class SizeRange(val label: String, val min: Long, val max: Long) {
    ANY(tr("Cualquier tamaño"), 0, Long.MAX_VALUE),
    SMALL(tr("Menos de 1 MB"), 0, 1_000_000),
    MEDIUM(tr("De 1 a 100 MB"), 1_000_000, 100_000_000),
    LARGE(tr("Más de 100 MB"), 100_000_000, Long.MAX_VALUE),
    HUGE(tr("Más de 1 GB"), 1_000_000_000, Long.MAX_VALUE),
}

/**
 * What's typed in the search bar against a name: part of it, whatever its accents and
 * capitals, or the whole of it if it has wildcards: *.jp?g, IMG_202[3-5]*. Brackets on their
 * own are just brackets: there are many songs with something [like this] in their name.
 */
class NamePattern(query: String) {
    private val part = fold(query.trim())
    private val glob = if (part.any { it == '*' || it == '?' }) part else null

    val isEmpty get() = part.isEmpty()

    fun matches(name: String): Boolean = if (glob == null) fold(name).contains(part) else glob(glob, fold(name))

    private companion object {
        fun glob(p: String, s: String): Boolean {
            var i = 0
            var j = 0
            // where the last * was, and how much it's swallowing
            var star = -1
            var mark = 0
            while (j < s.length) {
                if (i < p.length) {
                    val c = p[i]
                    if (c == '*') {
                        star = i++
                        mark = j
                        continue
                    }
                    if (c == '[') {
                        val set = oneOf(p, i, s[j])
                        if (set != null && set.first) {
                            i = set.second
                            j++
                            continue
                        }
                        if (set == null && s[j] == '[') {
                            i++
                            j++
                            continue
                        }
                    } else if (c == '?' || c == s[j]) {
                        i++
                        j++
                        continue
                    }
                }
                if (star < 0) return false
                i = star + 1
                j = ++mark
            }
            while (i < p.length && p[i] == '*') i++
            return i == p.length
        }

        /** [abc], [a-z], [!x]: whether [c] is in it, and where it ends; null if it's never closed. */
        fun oneOf(p: String, start: Int, c: Char): Pair<Boolean, Int>? {
            var i = start + 1
            val not = i < p.length && (p[i] == '!' || p[i] == '^')
            if (not) i++
            var hit = false
            var first = true
            while (i < p.length && (p[i] != ']' || first)) {
                first = false
                if (i + 2 < p.length && p[i + 1] == '-' && p[i + 2] != ']') {
                    if (c in p[i]..p[i + 2]) hit = true
                    i += 3
                } else {
                    if (p[i] == c) hit = true
                    i++
                }
            }
            return if (i >= p.length) null else (hit != not) to i + 1
        }
    }
}

/** The families of files a search can be kept to. */
enum class Family(val label: String, val kinds: Set<Kind>) {
    ANY(tr("Cualquier tipo"), emptySet()),
    FOLDERS(tr("Carpetas"), setOf(Kind.FOLDER)),
    IMAGES(tr("Imágenes"), setOf(Kind.IMAGE)),
    VIDEOS(tr("Vídeos"), setOf(Kind.VIDEO)),
    AUDIO(tr("Audio"), setOf(Kind.AUDIO)),
    DOCUMENTS(tr("Documentos"), setOf(Kind.PDF, Kind.TEXT, Kind.DOCUMENT, Kind.SHEET, Kind.SLIDES, Kind.EBOOK)),
    ARCHIVES(tr("Comprimidos"), setOf(Kind.ARCHIVE, Kind.APK)),
}

/** Desktop Luna's search options: inside the files, type, modified since, size. */
data class SearchFilter(val contents: Boolean = false, val age: Age = Age.ANY, val size: SizeRange = SizeRange.ANY, val family: Family = Family.ANY) {
    val narrows get() = age != Age.ANY || size != SizeRange.ANY || family != Family.ANY

    fun keeps(e: FileEntry, now: Long = System.currentTimeMillis()): Boolean {
        if (family != Family.ANY && e.kind !in family.kinds) return false
        if (age != Age.ANY && now - e.modified > age.millis) return false
        // a size limit is about files: folders don't have one
        if (size != SizeRange.ANY && (e.isDir || e.size < size.min || e.size >= size.max)) return false
        return true
    }
}

/** Desktop Luna's switches: how strictly to look. */
data class SearchHow(val subfolders: Boolean = true, val ignoreCase: Boolean = true, val wholeWord: Boolean = false, val regex: Boolean = false)

/** A line of a file with what was looked for in it, at [ranges] of [text]. */
class LineHit(val line: Int, val text: String, val ranges: List<IntRange>)

/** Something found; [lines] is where, when it was looked for inside the files. */
class Hit(val entry: FileEntry, val lines: List<LineHit> = emptyList())

/**
 * [query] as [how] says, in names and in lines of text. Without capitals it doesn't mind
 * accents either. Throws [java.util.regex.PatternSyntaxException] if it's a wrong expression.
 */
class TextPattern(query: String, private val how: SearchHow = SearchHow()) {
    private val wanted = query.trim()
    private val loose = how.ignoreCase && !how.regex
    private val names = NamePattern(wanted)
    private val regex = Regex(
        (if (how.regex) wanted else Regex.escape(if (loose) fold(wanted) else wanted)).let { if (how.wholeWord) "(?<![\\p{L}\\p{N}_])(?:$it)(?![\\p{L}\\p{N}_])" else it },
        if (how.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet(),
    )

    val isEmpty get() = wanted.isEmpty()

    fun matchesName(name: String) = if (loose && !how.wholeWord) names.matches(name) else regex.containsMatchIn(if (loose) fold(name) else name)

    /** Where it is in [line]; empty if it isn't. */
    fun find(line: String): List<IntRange> {
        if (!loose) return regex.findAll(line).map { it.range }.filter { !it.isEmpty() }.toList()
        val plain = fold(line)
        val hits = regex.findAll(plain).map { it.range }.filter { !it.isEmpty() }.toList()
        if (hits.isEmpty() || plain.length == line.length) return hits
        // some letters fold into more or fewer than one: count them one at a time
        val at = IntArray(plain.length + 1) { line.length }
        var i = 0
        line.forEachIndexed { j, c -> repeat(fold(c.toString()).length) { if (i < at.size) at[i++] = j } }
        return hits.map { at[it.first]..maxOf(at[it.first], at[it.last]) }
    }
}

object ContentSearch {
    private const val MAX = 32L * 1024 * 1024

    /** Lines longer than this are cut around what was found. */
    private const val LINE = 240

    /** Text-like files worth reading: no photos, videos or zips, nothing huge. */
    fun worth(e: FileEntry) = !e.isDir && e.size in 1..MAX &&
        e.kind !in setOf(Kind.IMAGE, Kind.VIDEO, Kind.AUDIO, Kind.ARCHIVE, Kind.APK, Kind.FONT, Kind.PDF, Kind.DOCUMENT, Kind.SHEET, Kind.SLIDES, Kind.EBOOK)

    /** The lines of [f] with [pattern] in them, [max] at most; binary files have none. */
    fun lines(f: File, pattern: TextPattern, max: Int = 100): List<LineHit> = runCatching {
        f.inputStream().buffered().use { input ->
            val head = ByteArray(1024)
            input.mark(head.size)
            val n = input.read(head)
            if (n > 0 && head.take(n).any { it == 0.toByte() }) return emptyList()
            input.reset()
            val out = ArrayList<LineHit>()
            input.reader(Charsets.UTF_8).buffered().useLines { all ->
                for ((i, line) in all.withIndex()) {
                    val hits = pattern.find(line)
                    if (hits.isNotEmpty()) out += clip(i + 1, line, hits)
                    if (out.size >= max) break
                }
            }
            out
        }
    }.getOrDefault(emptyList())

    fun contains(f: File, pattern: TextPattern): Boolean = lines(f, pattern, 1).isNotEmpty()

    /** Without the indentation, and starting a little before the first thing found if it's far along. */
    private fun clip(n: Int, line: String, hits: List<IntRange>): LineHit {
        val lead = line.length - line.trimStart().length
        val from = if (hits[0].last - lead < LINE) minOf(lead, hits[0].first) else hits[0].first - 40
        val to = minOf(line.length, from + LINE)
        val cut = if (from > lead) "…" else ""
        return LineHit(n, cut + line.substring(from, to), hits.filter { it.last < to }.map { (it.first - from + cut.length)..(it.last - from + cut.length) })
    }
}
