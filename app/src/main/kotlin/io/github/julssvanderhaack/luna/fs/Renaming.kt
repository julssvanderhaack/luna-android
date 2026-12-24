package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import java.time.Instant
import java.time.ZoneId
import java.util.regex.PatternSyntaxException

/** Desktop Luna's «Renombrar en lote»: one rule for all the names, and what's wrong with each result. */
data class RenameRule(
    val mode: Mode = Mode.REPLACE,
    val find: String = "",
    val replace: String = "",
    val regex: Boolean = false,
    val caseSensitive: Boolean = false,
    /** {nombre}, {n} and {fecha}. */
    val pattern: String = tr("Foto {n}"),
    val start: Int = 1,
    /** 0 = as many as the last number has. */
    val digits: Int = 0,
    val byDate: Boolean = false,
    val prefix: String = "",
    val suffix: String = "",
    val case: Case = Case.LOWER,
    val keepExt: Boolean = true,
) {
    enum class Mode(val label: String) {
        REPLACE(tr("Buscar y reemplazar")), TEMPLATE(tr("Plantilla")), ADD(tr("Añadir texto")), CASE(tr("Mayúsculas"))
    }

    enum class Case(val label: String) {
        LOWER(tr("minúsculas")), UPPER(tr("MAYÚSCULAS")), TITLE(tr("Cada Palabra")), SENTENCE(tr("Solo la primera"))
    }
}

object Renaming {
    private val DOUBLE = listOf(".tar.gz", ".tar.xz", ".tar.zst", ".tar.bz2", ".tar.lz4")

    /** "foto.tar.gz" → "foto" and ".tar.gz"; ".bashrc" has no extension. */
    fun splitExt(name: String): Pair<String, String> {
        val lower = name.lowercase()
        DOUBLE.firstOrNull { lower.endsWith(it) && lower.length > it.length }?.let { return name.dropLast(it.length) to name.takeLast(it.length) }
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
    }

    fun changeCase(s: String, case: RenameRule.Case): String = when (case) {
        RenameRule.Case.LOWER -> s.lowercase()
        RenameRule.Case.UPPER -> s.uppercase()
        RenameRule.Case.TITLE -> buildString {
            var start = true
            for (c in s) {
                append(if (start && c.isLetter()) c.uppercase() else c.lowercase())
                start = !c.isLetterOrDigit() && c != '\''
            }
        }
        RenameRule.Case.SENTENCE -> {
            val i = s.indexOfFirst { it.isLetter() }
            if (i < 0) s else s.substring(0, i) + s[i].uppercase() + s.substring(i + 1).lowercase()
        }
    }

    /** \1 is what the first pair of brackets caught; anything else, $ included, is what it looks like. */
    private fun fill(m: MatchResult, replacement: String) = buildString {
        var i = 0
        while (i < replacement.length) {
            val c = replacement[i]
            val next = replacement.getOrNull(i + 1)
            if (c == '\\' && next != null && next.isDigit()) {
                append(m.groupValues.getOrElse(next - '0') { "" })
                i += 2
            } else if (c == '\\' && next == '\\') {
                append('\\')
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }

    private val TOKEN = Regex("\\{nombre\\}|\\{n\\}|\\{fecha\\}")

    private fun day(millis: Long) = if (millis <= 0) "" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    /** The new names for [entries], already in the order they're numbered in; and what's wrong with the expression, if it doesn't work. */
    fun apply(rule: RenameRule, entries: List<FileEntry>): Pair<List<String>, String?> {
        val re = if (rule.mode != RenameRule.Mode.REPLACE || rule.find.isEmpty()) null else try {
            val options = if (rule.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            Regex(if (rule.regex) rule.find else Regex.escape(rule.find), options)
        } catch (e: PatternSyntaxException) {
            return entries.map { it.name } to (e.description ?: e.message.orEmpty())
        }
        val digits = if (rule.digits > 0) rule.digits else (rule.start.toLong() + (entries.size - 1).coerceAtLeast(0)).toString().length
        return entries.mapIndexed { i, e ->
            val (base, ext) = if (rule.keepExt && !e.isDir) splitExt(e.name) else e.name to ""
            when (rule.mode) {
                RenameRule.Mode.REPLACE -> if (re == null) base else re.replace(base) { m -> if (rule.regex) fill(m, rule.replace) else rule.replace }
                RenameRule.Mode.TEMPLATE -> TOKEN.replace(rule.pattern) { m ->
                    when (m.value) {
                        "{nombre}" -> base
                        "{n}" -> (rule.start.toLong() + i).toString().padStart(digits, '0')
                        else -> day(e.modified)
                    }
                }
                RenameRule.Mode.ADD -> rule.prefix + base + rule.suffix
                RenameRule.Mode.CASE -> changeCase(base, rule.case)
            } + ext
        } to null
    }

    /** The order they're shown and numbered in: by name, or the oldest first. */
    fun order(rule: RenameRule, entries: List<FileEntry>): List<FileEntry> {
        val byName = Comparator<FileEntry> { a, b -> naturalCompare(a.name, b.name) }
        return entries.sortedWith(if (rule.byDate) compareBy<FileEntry> { it.modified }.then(byName) else byName)
    }

    /** Why a name won't do, or null. */
    fun invalid(name: String): String? = when {
        name.isBlank() -> tr("El nombre queda vacío")
        '/' in name -> tr("El nombre no puede contener «/»")
        name == "." || name == ".." -> tr("Ese nombre no se puede usar")
        name.toByteArray().size > 255 -> tr("El nombre es demasiado largo")
        else -> null
    }

    /**
     * What's wrong with each new name, or null. [taken] holds what each folder has now;
     * names that this same batch is leaving free don't count.
     */
    fun problems(entries: List<FileEntry>, new: List<String>, taken: Map<String, Set<String>>): List<String?> {
        // phones, pendrives and Windows don't tell capitals apart
        fun key(dir: String, name: String) = dir to name.lowercase()
        val leaving = entries.map { key(it.parent, it.name) }.toSet()
        val count = entries.indices.groupingBy { key(entries[it].parent, new[it]) }.eachCount()
        val there = taken.flatMap { (dir, names) -> names.map { key(dir, it) } }.toSet()
        return entries.mapIndexed { i, e ->
            val n = new[i]
            val k = key(e.parent, n)
            when {
                n == e.name -> null
                invalid(n) != null -> invalid(n)
                count.getValue(k) > 1 -> tr("Dos acabarían con el mismo nombre")
                k !in leaving && k in there -> tr("Ya existe «%1»", n)
                else -> null
            }
        }
    }
}
