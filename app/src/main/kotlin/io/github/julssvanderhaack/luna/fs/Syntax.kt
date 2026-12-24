package io.github.julssvanderhaack.luna.fs

/**
 * Colours for code: the words of the language, calls, strings, numbers and comments. It doesn't
 * understand the code, it only knows what each thing looks like, which is enough for a preview.
 */
object Syntax {
    enum class Paint { WORD, CALL, STRING, NUMBER, COMMENT }

    class Span(val from: Int, val to: Int, val paint: Paint)

    class Language internal constructor(
        words: String,
        internal val line: List<String> = listOf("//"),
        internal val block: Pair<String, String>? = "/*" to "*/",
        /** What opens and closes a string; the long ones may go over several lines. */
        internal val quotes: List<String> = listOf("\"", "'"),
        internal val capitals: Boolean = true,
        /** Besides letters, digits and _, what names are made of. */
        internal val inNames: String = "",
        internal val calls: Boolean = true,
    ) {
        internal val words = words.split(' ').toHashSet()
        internal val long = quotes.filter { it.length > 1 || it == "`" }
    }

    private const val C = "break case char const continue default do double else enum extern float for goto if inline int long register return short signed sizeof static struct switch typedef union unsigned void volatile while bool true false NULL"
    private val c = Language("$C auto class catch constexpr delete explicit export final friend mutable namespace new noexcept nullptr operator override private protected public template this throw try typename using virtual #include #define #if #ifdef #ifndef #else #elif #endif #pragma", inNames = "#")
    private val java = Language("abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for if implements import instanceof int interface long native new null package private protected public record return short static super switch synchronized this throw throws transient true false try var void volatile while yield")
    private val kotlin = Language(
        "abstract actual annotation as break by catch class companion const constructor continue crossinline data do else enum expect external false final finally for fun get if import in infix init inline inner interface internal is lateinit noinline null object open operator out override package private protected public reified return sealed set super suspend tailrec this throw true try typealias val var vararg when where while",
        quotes = listOf("\"\"\"", "\"", "'"),
    )
    private val rust = Language("as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while", quotes = listOf("\""))
    private val js = Language("abstract any as async await boolean break case catch class const continue debugger declare default delete do else enum export extends false finally for from function get if implements import in instanceof interface keyof let namespace never new null number of private protected public readonly return set static string super switch this throw true try type typeof undefined unknown var void while with yield", quotes = listOf("`", "\"", "'"), inNames = "$")
    private val go = Language("break case chan const continue default defer else fallthrough false for func go goto if import interface iota map nil package range return select struct switch true type var string int int64 error bool byte", quotes = listOf("`", "\"", "'"))
    private val cs = Language("abstract as async await base bool break byte case catch char class const continue decimal default delegate do double else enum event explicit extern false finally fixed float for foreach get if implicit in int interface internal is lock long namespace new null object operator out override params private protected public readonly record ref return sbyte sealed set short sizeof static string struct switch this throw true try typeof uint ulong unchecked unsafe using var virtual void volatile while yield")
    private val swift = Language("as associatedtype async await break case catch class continue default defer deinit do else enum extension fallthrough false fileprivate final for func get guard if import in init inout internal is lazy let mutating nil open operator override private protocol public repeat required return self Self set some static struct subscript super switch throw throws true try typealias unowned var weak where while", quotes = listOf("\"\"\"", "\""))
    private val python = Language("and as assert async await break case class continue def del elif else except False finally for from global if import in is lambda match None nonlocal not or pass raise return self True try while with yield", listOf("#"), null, listOf("\"\"\"", "'''", "\"", "'"))
    private val ruby = Language("alias and begin break case class def defined? do else elsif end ensure false for if in module next nil not or redo rescue retry return self super then true undef unless until when while yield require attr_accessor attr_reader", listOf("#"), "=begin" to "=end", inNames = "?!")
    private val shell = Language("alias break case cd continue declare do done echo elif else esac eval exec exit export fi for function if in local printf read readonly return set shift source then trap unset until while", listOf("#"), null, inNames = "-", calls = false)
    private val power = Language("begin break catch class continue data do dynamicparam else elseif end enum exit filter finally for foreach from function if in param process return switch throw trap try until using while", listOf("#"), "<#" to "#>", inNames = "-$", capitals = false)
    private val batch = Language("call cd copy del dir do echo else endlocal exist exit for goto if in move not off on pause rem ren set setlocal shift start", listOf("::"), null, listOf("\""), capitals = false, calls = false)
    private val php = Language("abstract and array as break case catch class clone const continue declare default do echo else elseif empty enddo endfor endforeach endif endwhile extends false final finally fn for foreach function global if implements include include_once instanceof interface isset list match namespace new null or print private protected public readonly require require_once return static switch this throw trait true try unset use var while xor yield", listOf("//", "#"), inNames = "$")
    private val lua = Language("and break do else elseif end false for function goto if in local nil not or repeat return then true until while", listOf("--"), "--[[" to "]]")
    private val sql = Language("add all alter and any as asc begin between by case cast check column commit constraint create cross default delete desc distinct drop else end exists foreign from full group having if in index inner insert into is join key left like limit not null on or order outer primary references right rollback select set table then transaction union unique update values view when where with", listOf("--"), capitals = false)
    private val css = Language("important auto none inherit initial unset flex grid block inline absolute relative fixed sticky solid", emptyList(), inNames = "-@", calls = true)
    private val json = Language("true false null", listOf("//"), quotes = listOf("\""), calls = false)
    private val toml = Language("true false", listOf("#"), null, listOf("\"\"\"", "'''", "\"", "'"), inNames = "-", calls = false)
    private val yaml = Language("true false null yes no on off", listOf("#"), null, inNames = "-", calls = false)
    private val ini = Language("true false yes no on off", listOf("#", ";"), null, listOf("\""), inNames = "-", calls = false)
    private val xml = Language("", emptyList(), "<!--" to "-->", listOf("\""), calls = false)

    private val byExt = HashMap<String, Language>().apply {
        fun put(l: Language, exts: String) = exts.split(' ').forEach { put(it, l) }
        put(c, "c h cpp cc cxx hpp hh ino glsl vert frag")
        put(java, "java groovy gradle")
        put(kotlin, "kt kts")
        put(rust, "rs")
        put(js, "js mjs cjs jsx ts tsx vue svelte dart")
        put(go, "go")
        put(cs, "cs")
        put(swift, "swift")
        put(python, "py pyw")
        put(ruby, "rb")
        put(shell, "sh bash zsh fish")
        put(power, "ps1 psm1")
        put(batch, "bat cmd")
        put(php, "php")
        put(lua, "lua")
        put(sql, "sql")
        put(css, "css scss less")
        put(json, "json jsonc json5")
        put(toml, "toml")
        put(yaml, "yml yaml")
        put(ini, "ini conf cfg properties desktop service env")
        put(xml, "xml html htm xhtml svg xsl plist")
    }

    /** The one files called [name] are written in, if it's one of these. */
    fun of(name: String): Language? = byExt[name.substringAfterLast('.', "").lowercase()] ?: when (name.lowercase()) {
        "makefile", "dockerfile", ".bashrc", ".zshrc", ".profile" -> shell
        ".gitignore", ".gitconfig", ".editorconfig" -> ini
        else -> null
    }

    /** What to colour in each of [lines]; what isn't there is plain. */
    fun paint(lines: List<String>, l: Language): List<List<Span>> {
        val out = ArrayList<List<Span>>(lines.size)
        // what a comment or a long string that's still open ends with
        var open: String? = null
        var paint = Paint.COMMENT
        for (s in lines) {
            val spans = ArrayList<Span>()
            var i = 0
            while (i < s.length) {
                val end = open
                if (end != null) {
                    val at = s.indexOf(end, i)
                    val to = if (at < 0) s.length else at + end.length
                    spans += Span(i, to, paint)
                    if (at >= 0) open = null
                    i = to
                    continue
                }
                val ch = s[i]
                if (l.block != null && s.startsWith(l.block.first, i)) {
                    open = l.block.second
                    paint = Paint.COMMENT
                    // «/*/» doesn't close itself
                    val from = i + l.block.first.length
                    val at = s.indexOf(l.block.second, from)
                    val to = if (at < 0) s.length else at + l.block.second.length
                    spans += Span(i, to, Paint.COMMENT)
                    if (at >= 0) open = null
                    i = to
                    continue
                }
                // «http://» isn't a comment
                if (l.line.any { s.startsWith(it, i) } && (i == 0 || s[i - 1] != ':')) {
                    spans += Span(i, s.length, Paint.COMMENT)
                    break
                }
                val q = l.quotes.firstOrNull { s.startsWith(it, i) }
                if (q != null) {
                    var j = i + q.length
                    while (j < s.length && !s.startsWith(q, j)) j += if (s[j] == '\\') 2 else 1
                    val closed = j < s.length
                    if (!closed && q in l.long) {
                        open = q
                        paint = Paint.STRING
                    }
                    val to = if (closed) j + q.length else s.length
                    spans += Span(i, to, Paint.STRING)
                    i = to
                    continue
                }
                if (ch.isDigit()) {
                    var j = i + 1
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_' || s[j] == '.' && j + 1 < s.length && s[j + 1].isDigit())) j++
                    spans += Span(i, j, Paint.NUMBER)
                    i = j
                    continue
                }
                fun named(c: Char) = c.isLetterOrDigit() || c == '_' || c in l.inNames
                if (named(ch)) {
                    var j = i + 1
                    while (j < s.length && named(s[j])) j++
                    val word = s.substring(i, j)
                    if ((if (l.capitals) word else word.lowercase()) in l.words) spans += Span(i, j, Paint.WORD)
                    else if (l.calls && j < s.length && s[j] == '(') spans += Span(i, j, Paint.CALL)
                    i = j
                    continue
                }
                // the name of a tag
                if (l === xml && ch == '<') {
                    var j = i + 1
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] in "/!?:-_.")) j++
                    if (j > i + 1) spans += Span(i + 1, j, Paint.WORD)
                    i = j
                    continue
                }
                i++
            }
            out += spans
        }
        return out
    }
}
