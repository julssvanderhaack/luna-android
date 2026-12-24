package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.theme.LocalPalette
import io.github.julssvanderhaack.luna.theme.ResolvedPalette
import io.github.julssvanderhaack.luna.theme.Rgb
import io.github.julssvanderhaack.luna.theme.compose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Desktop Luna's icons for files (its fileicons.rs): a two-tone folder, or a sheet, a picture,
 * a box… or a badge with the letters of the language, in its usual colour.
 */
sealed interface Glyph {
    data class Badge(val text: String) : Glyph
    data object Page : Glyph
    data object Image : Glyph
    data object Archive : Glyph
    data object Git : Glyph
    data object Gear : Glyph
    data object Lock : Glyph
    data object Media : Glyph
    data object Shell : Glyph
}

private val GREY = Rgb(0x8a8f98)

private val BY_NAME: Map<String, Pair<Glyph, Rgb>> = buildMap {
    fun put(g: Glyph, c: Int, vararg names: String) = names.forEach { put(it, g to Rgb(c)) }
    put(Glyph.Gear, 0x6d8086, "makefile", "gnumakefile", "cmakelists.txt", "justfile", "meson.build")
    put(Glyph.Badge("D"), 0x2496ed, "dockerfile", "containerfile", "compose.yaml", "docker-compose.yml", "docker-compose.yaml")
    put(Glyph.Git, 0xf05032, ".gitignore", ".gitattributes", ".gitmodules", ".gitkeep")
    put(Glyph.Page, 0xd4a72c, "license", "licence", "copying", "license.md", "license.txt")
    put(Glyph.Lock, 0x8a8f98, "cargo.lock", "package-lock.json", "yarn.lock", "pnpm-lock.yaml", "poetry.lock", "uv.lock", "flake.lock")
    put(Glyph.Badge("rs"), 0xdea584, "cargo.toml")
    put(Glyph.Badge("{}"), 0x8bc34a, "package.json")
    put(Glyph.Badge("A"), 0x1793d1, "pkgbuild")
}

private val BY_EXT: Map<String, Pair<Glyph, Rgb>> = buildMap {
    fun put(g: Glyph, c: Int, vararg exts: String) = exts.forEach { put(it, g to Rgb(c)) }
    fun badge(text: String, c: Int, vararg exts: String) = put(Glyph.Badge(text), c, *exts)
    badge("C", 0x5c8dd6, "c")
    badge("h", 0xa074c4, "h", "hh", "hpp", "hxx", "inl")
    badge("C+", 0xf34b7d, "cpp", "cc", "cxx", "c++")
    badge("rs", 0xdea584, "rs")
    badge("py", 0x3776ab, "py", "pyi", "pyw")
    badge("nb", 0xf37626, "ipynb")
    badge("JS", 0xd8b80f, "js", "mjs", "cjs")
    badge("JX", 0x61dafb, "jsx")
    // .ts is video first on a phone, but a video that small doesn't exist: the kind says which
    badge("TS", 0x3178c6, "mts", "cts")
    badge("TX", 0x3178c6, "tsx")
    badge("go", 0x00add8, "go")
    badge("J", 0xb07219, "java")
    badge("K", 0xa97bff, "kt", "kts")
    badge("C#", 0x178600, "cs")
    badge("A", 0x02a8ef, "adb", "ads", "ada", "gpr")
    badge("F", 0x734f96, "f", "f90", "f95", "f03", "f08", "for")
    badge("Z", 0xf7a41d, "zig")
    badge("S", 0xf05138, "swift")
    badge("rb", 0xcc342d, "rb")
    badge("php", 0x777bb4, "php")
    badge("lua", 0x000080, "lua")
    badge("pl", 0x39457e, "pl", "pm")
    badge("R", 0x198ce7, "r")
    badge("jl", 0x9558b2, "jl")
    badge("hs", 0x5e5086, "hs")
    badge("ex", 0x6e4a7e, "ex", "exs")
    badge("er", 0xb83998, "erl")
    badge("sc", 0xc22d40, "scala")
    badge("D", 0x00b4ab, "dart")
    badge("V", 0x41b883, "vue")
    badge("S", 0xff3e00, "svelte")
    badge("nix", 0x7e7eff, "nix")
    badge("sql", 0xe38c00, "sql")
    badge("hdl", 0x8e8e3a, "vhd", "vhdl", "v", "sv")
    badge("asm", 0x6e4c13, "asm", "s")
    put(Glyph.Shell, 0x89e051, "sh", "bash", "zsh", "fish", "ps1", "bat", "cmd")
    badge("<>", 0xe34c26, "html", "htm", "xhtml")
    badge("#", 0x563d7c, "css")
    badge("#", 0xc6538c, "scss", "sass", "less")
    badge("{}", 0xcbcb41, "json", "jsonc", "json5")
    badge("<>", 0xe37933, "xml", "svg", "xsl", "plist")
    put(Glyph.Gear, 0x8a8f98, "toml", "yaml", "yml", "ini", "cfg", "conf", "properties", "desktop", "editorconfig", "reg", "inf")
    badge("M", 0x42a5f5, "md", "markdown", "mdown", "mkd", "rst", "adoc")
    badge("TeX", 0x3d6117, "tex", "bib", "sty", "cls")
    put(Glyph.Page, 0xe5252a, "pdf")
    badge("W", 0x2b579a, "doc", "dot", "docx", "docm", "dotx", "dotm", "odt", "ott", "fodt", "rtf")
    badge("X", 0x21a366, "xls", "xlsx", "xlsm", "xlsb", "ods")
    put(Glyph.Page, 0x21a366, "csv", "tsv")
    put(Glyph.Page, 0xd24726, "ppt", "pptx", "odp")
    put(Glyph.Page, 0x8a8f98, "txt", "log", "out")
    badge("Aa", 0xe53935, "ttf", "otf", "woff", "woff2")
    put(Glyph.Lock, 0x8a8f98, "lock")
    put(
        Glyph.Archive, 0xaf8b5a, "zip", "tar", "gz", "tgz", "xz", "bz2", "zst", "7z", "rar", "deb", "rpm", "jar", "whl", "cab", "msi", "msix", "iso", "img", "vhdx",
    )
    put(Glyph.Gear, 0x6d6d6d, "o", "a", "so", "dll", "exe", "bin", "elf", "wasm", "class", "pyc", "sys", "dat")
}

/** Which drawing a file has and in what colour: by its whole name, its extension or its kind. */
fun glyphOf(name: String, kind: Kind = Kind.of(name)): Pair<Glyph, Rgb> {
    val lower = name.lowercase()
    BY_NAME[lower]?.let { return it }
    if (lower.startsWith("readme")) return Glyph.Page to Rgb(0x42a5f5)
    if (lower.startsWith(".env")) return Glyph.Gear to Rgb(0xd4a72c)
    BY_EXT[lower.substringAfterLast('.', "")]?.let { return it }
    return when (kind) {
        Kind.IMAGE -> Glyph.Image to Rgb(0x26a69a)
        Kind.VIDEO, Kind.AUDIO -> Glyph.Media to Rgb(0xab47bc)
        Kind.ARCHIVE -> Glyph.Archive to Rgb(0xaf8b5a)
        // Android's own, which desktop Luna has no need for
        Kind.APK -> Glyph.Archive to Rgb(0x8bc34a)
        Kind.EBOOK -> Glyph.Page to Rgb(0xb07219)
        else -> Glyph.Page to GREY
    }
}

/** The colour of a folder: the accent with some yellow; hidden ones, dimmer. */
fun folderColor(name: String, p: ResolvedPalette): Rgb = if (name.startsWith('.')) p.accent.mix(p.foregroundDim, 0.6) else p.accent.mix(p.yellow, 0.35)

/** The drawing of [e] in a square of [side]; [dim] for what's been cut. */
@Composable
fun GlyphIcon(e: FileEntry, side: Dp, modifier: Modifier = Modifier, dim: Boolean = false, place: Line? = null) {
    val p = LocalPalette.current
    val measurer = rememberTextMeasurer(cacheSize = 4)
    val (glyph, base) = remember(e.name, e.isDir) { glyphOf(e.name, e.kind) }
    Canvas(modifier.size(side)) { fileIcon(e.name, e.isDir, glyph, base, p, measurer, dim, place) }
}

/** The same, in whatever room there is. */
fun DrawScope.fileIcon(name: String, isDir: Boolean, glyph: Glyph, base: Rgb, p: ResolvedPalette, text: TextMeasurer, dim: Boolean = false, place: Line? = null) {
    fun fade(c: Rgb) = if (dim) c.mix(p.background, 0.5) else c
    if (isDir) {
        val col = fade(folderColor(name, p))
        folder(col.compose(), col.mix(p.backgroundDark, 0.25).compose())
        val side = size.minDimension
        if (place != null && side >= 28.dp.toPx()) line(place, Offset(size.width / 2, size.height / 2 + side * 0.05f), side * 0.4f, col.mix(Rgb.BLACK, 0.55).compose())
        return
    }
    // a little darker on light themes, to read well
    val col = fade(if (p.dark) base else base.mix(Rgb.BLACK, 0.12))
    glyph(glyph, col, text)
}

/** A tab at the top left and the body. */
private fun DrawScope.folder(body: Color, tab: Color) {
    val r = size.minDimension / 2
    val u = size.minDimension / 15
    fun box(x0: Float, y0: Float, x1: Float, y1: Float, c: Color) =
        drawRoundRect(c, Offset(size.width / 2 + x0 * r, size.height / 2 + y0 * r), Size((x1 - x0) * r, (y1 - y0) * r), CornerRadius(1.5f * u))
    box(-0.95f, -0.78f, -0.1f, -0.4f, tab)
    box(-0.95f, -0.55f, 0.95f, 0.75f, body)
}

private fun DrawScope.glyph(g: Glyph, rgb: Rgb, text: TextMeasurer) {
    val color = rgb.compose()
    val side = size.minDimension
    val cx = size.width / 2
    val cy = size.height / 2
    val r = side / 2
    val u = side / 15
    fun at(x: Float, y: Float) = Offset(cx + x * r, cy + y * r)

    // strokes grow less than the drawing: big ones don't look coarse
    val grow = maxOf((side / 15.dp.toPx()).pow(0.65f), 1f)
    fun thick(w: Float) = Stroke((w * grow).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val s = thick(1.3f)
    fun poly(xy: FloatArray, close: Boolean) = Path().apply {
        for (i in xy.indices step 2) at(xy[i], xy[i + 1]).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        if (close) close()
    }
    fun line(st: Stroke, vararg xy: Float) = drawPath(poly(xy, false), color, style = st)
    fun fill(vararg xy: Float) = drawPath(poly(xy, true), color)
    fun box(x0: Float, y0: Float, x1: Float, y1: Float, rad: Float) = drawRoundRect(color, at(x0, y0), Size((x1 - x0) * r, (y1 - y0) * r), CornerRadius(rad * u))
    fun frame(x0: Float, y0: Float, x1: Float, y1: Float, rad: Float) {
        val a = at(x0, y0)
        drawRoundRect(color, Offset(a.x + s.width / 2, a.y + s.width / 2), Size((x1 - x0) * r - s.width, (y1 - y0) * r - s.width), CornerRadius(rad * u), style = s)
    }
    when (g) {
        is Glyph.Badge -> {
            val n = g.text.length
            val w = if (n >= 3) 1f else 0.85f
            box(-w, -0.8f, w, 0.8f, 2.5f)
            val px = r * if (n >= 3) 0.95f else if (n == 2) 1.15f else 1.4f
            val luma = 0.299 * rgb.r + 0.587 * rgb.g + 0.114 * rgb.b
            val ink = if (luma > 150) Color(0xff1b1b1b) else Color.White
            val t = text.measure(g.text, TextStyle(color = ink, fontSize = px.toSp(), fontFamily = Ubuntu, fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false)
            drawText(t, topLeft = Offset(cx - t.size.width / 2f, cy - t.size.height / 2f))
        }
        Glyph.Page -> {
            drawPath(poly(floatArrayOf(-0.65f, -0.9f, 0.25f, -0.9f, 0.7f, -0.45f, 0.7f, 0.9f, -0.65f, 0.9f), true), color, style = s)
            line(s, 0.25f, -0.9f, 0.25f, -0.45f, 0.7f, -0.45f)
            for (y in floatArrayOf(-0.1f, 0.25f, 0.6f)) line(thick(1f), -0.35f, y, 0.4f, y)
        }
        Glyph.Image -> {
            frame(-0.9f, -0.75f, 0.9f, 0.75f, 2f)
            fill(-0.75f, 0.6f, -0.2f, -0.05f, 0.25f, 0.6f)
            fill(0.05f, 0.6f, 0.4f, 0.15f, 0.75f, 0.6f)
            drawCircle(color, r * 0.17f, at(0.4f, -0.35f))
        }
        Glyph.Archive -> {
            frame(-0.8f, -0.45f, 0.8f, 0.85f, 1.5f)
            box(-0.9f, -0.85f, 0.9f, -0.45f, 1.5f)
            line(s, 0f, -0.45f, 0f, 0.4f)
        }
        Glyph.Git -> {
            line(s, -0.35f, -0.75f, -0.35f, 0.75f)
            line(s, 0.4f, -0.35f, 0.4f, 0f, -0.35f, 0.45f)
            for ((x, y) in listOf(-0.35f to -0.75f, -0.35f to 0.75f, 0.4f to -0.45f)) drawCircle(color, r * 0.22f, at(x, y))
        }
        Glyph.Gear -> {
            for (k in 0 until 6) {
                val a = k * PI.toFloat() / 3
                line(thick(2.2f), 0.5f * cos(a), 0.5f * sin(a), 0.9f * cos(a), 0.9f * sin(a))
            }
            drawCircle(color, r * 0.55f, Offset(cx, cy), style = thick(1.6f))
        }
        Glyph.Lock -> {
            box(-0.7f, -0.1f, 0.7f, 0.85f, 2f)
            line(s, *FloatArray(22) { i ->
                val a = PI.toFloat() * (1 + (i / 2) / 10f)
                if (i % 2 == 0) 0.42f * cos(a) else -0.1f + 0.6f * sin(a)
            })
        }
        Glyph.Media -> fill(-0.5f, -0.75f, 0.8f, 0f, -0.5f, 0.75f)
        Glyph.Shell -> {
            frame(-0.95f, -0.8f, 0.95f, 0.8f, 2f)
            line(s, -0.6f, -0.35f, -0.2f, 0f, -0.6f, 0.35f)
            line(s, 0f, 0.4f, 0.55f, 0.4f)
        }
    }
}
