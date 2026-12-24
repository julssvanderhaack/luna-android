package io.github.julssvanderhaack.luna

import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.SearchHow
import io.github.julssvanderhaack.luna.fs.Syntax
import io.github.julssvanderhaack.luna.fs.TextPattern
import io.github.julssvanderhaack.luna.theme.Palette
import io.github.julssvanderhaack.luna.theme.Rgb
import io.github.julssvanderhaack.luna.theme.contrast
import io.github.julssvanderhaack.luna.theme.legibleOn
import io.github.julssvanderhaack.luna.ui.desk.Col
import io.github.julssvanderhaack.luna.ui.desk.Desk
import io.github.julssvanderhaack.luna.ui.desk.PathFit
import io.github.julssvanderhaack.luna.ui.desk.Step
import io.github.julssvanderhaack.luna.ui.desk.columnsFor
import io.github.julssvanderhaack.luna.ui.desk.elideMiddle
import io.github.julssvanderhaack.luna.ui.desk.fitPath
import io.github.julssvanderhaack.luna.ui.desk.groupStarts
import io.github.julssvanderhaack.luna.ui.desk.slotFor
import io.github.julssvanderhaack.luna.ui.desk.step
import io.github.julssvanderhaack.luna.ui.pieces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.PatternSyntaxException

/** What desktop mode works out by itself: what fits, where the keys lead and what gets coloured. */
class DeskTest {
    /** The same cases as desktop Luna's own tests (pathbar.rs). */
    @Test
    fun thePathPutsItsFirstFoldersAway() {
        val names = listOf(75f, 105f, 36f, 32f)
        assertEquals(PathFit(icon = true, dots = false, first = 0, last = 32f), fitPath(names, tail = true, room = 525f))
        assertEquals(PathFit(icon = true, dots = true, first = 1, last = 32f), fitPath(names, tail = true, room = 524f))
        assertEquals(PathFit(icon = true, dots = false, first = 0, last = 32f), fitPath(names, tail = false, room = 499f))
        // the last one is never put away: first the icon goes, then the «…», and then it's cut
        val long = listOf(75f, 105f, 300f)
        assertEquals(PathFit(icon = true, dots = true, first = 2, last = 300f), fitPath(long, tail = true, room = 481f))
        assertEquals(PathFit(icon = false, dots = true, first = 2, last = 300f), fitPath(long, tail = true, room = 480f))
        assertEquals(PathFit(icon = false, dots = false, first = 2, last = 300f), fitPath(long, tail = true, room = 419f))
        assertEquals(PathFit(icon = false, dots = false, first = 2, last = 210f), fitPath(long, tail = true, room = 300f))
        assertEquals(40f, fitPath(long, tail = true, room = 50f).last)
        assertEquals(20f, fitPath(listOf(20f), tail = false, room = 50f).last)
    }

    @Test
    fun aDraggedTabGoesToTheNearestGap() {
        val widths = listOf(100f, 100f, 100f, 100f)
        assertEquals(0, slotFor(widths, from = 2, x = 10f))
        assertEquals(1, slotFor(widths, from = 0, x = 90f))
        assertEquals(3, slotFor(widths, from = 0, x = 5_000f))
        // where it is now doesn't count, so it doesn't come and go
        assertEquals(slotFor(widths, 1, 210f), slotFor(widths, 3, 210f))
    }

    private fun sight(n: Int, across: Int, page: Int = 2, sideways: Boolean = false, breaks: List<Int>? = null) =
        Desk.Sight(List(n) { FileEntry("$it", "/$it", false, 0, 0) }, across, page, sideways, breaks)

    @Test
    fun theArrowsInARowOfIcons() {
        // 0 1 2 / 3 4 5 / 6 7
        val s = sight(8, 3)
        assertEquals(listOf(4, 7, 3, 0), listOf(s.step(1, Step.DOWN), s.step(5, Step.DOWN), s.step(6, Step.UP), s.step(0, Step.UP)))
        assertEquals(listOf(0, 2, 7), listOf(s.step(1, Step.LEFT), s.step(1, Step.RIGHT), s.step(7, Step.RIGHT)))
        assertEquals(listOf(0, 7, 7, 1), listOf(s.step(5, Step.HOME), s.step(0, Step.END), s.step(4, Step.PAGE_DOWN), s.step(7, Step.PAGE_UP)))
        // a list has a single column, and the sides do nothing
        val list = sight(5, 1)
        assertEquals(listOf(1, 1, 2, 4), listOf(list.step(1, Step.LEFT), list.step(1, Step.RIGHT), list.step(1, Step.DOWN), list.step(4, Step.DOWN)))
        assertEquals(3, sight(0, 1).step(3, Step.END))
    }

    @Test
    fun theArrowsInTheCompactView() {
        // 0 3 6
        // 1 4
        // 2 5
        val s = sight(7, 3, sideways = true)
        assertEquals(listOf(1, 4, 6, 6, 0), listOf(s.step(0, Step.DOWN), s.step(1, Step.RIGHT), s.step(3, Step.RIGHT), s.step(5, Step.RIGHT), s.step(3, Step.LEFT)))
    }

    @Test
    fun theArrowsGoFromGroupToGroup() {
        assertEquals(listOf(0, 5), groupStarts(listOf(true, false, false, false, false, false, true, false, false)))
        // 0 1 2 / 3 4  ·  5 6
        val s = sight(7, 3, breaks = listOf(0, 5))
        assertEquals(listOf(3, 4, 5, 6, 6), listOf(s.step(0, Step.DOWN), s.step(2, Step.DOWN), s.step(3, Step.DOWN), s.step(4, Step.DOWN), s.step(6, Step.DOWN)))
        assertEquals(listOf(3, 4, 0, 1), listOf(s.step(5, Step.UP), s.step(6, Step.UP), s.step(3, Step.UP), s.step(1, Step.UP)))
    }

    @Test
    fun longNamesAreCutInTheMiddle() {
        fun cut(s: String, n: Int) = elideMiddle(s) { it.length <= n }
        assertEquals("corto.txt", cut("corto.txt", 9))
        assertEquals("fact…e.pdf", cut("factura de noviembre.pdf", 10))
        assertEquals("…", cut("factura.pdf", 1))
    }

    @Test
    fun theLeastUsefulColumnsGoFirst() {
        assertEquals(listOf(Col.SIZE, Col.TYPE, Col.DATE), columnsFor(604f, 1f, place = false, type = true))
        assertEquals(listOf(Col.SIZE, Col.DATE), columnsFor(603f, 1f, place = false, type = true))
        assertEquals(listOf(Col.SIZE), columnsFor(453f, 1f, place = false, type = true))
        assertEquals(emptyList<Col>(), columnsFor(303f, 1f, place = false, type = true))
        assertEquals(listOf(Col.PLACE, Col.SIZE, Col.DATE), columnsFor(700f, 1f, place = true, type = true))
        // twice the letter, twice the column
        assertEquals(listOf(Col.SIZE, Col.DATE), columnsFor(900f, 2f, place = false, type = true))
    }

    @Test
    fun lookingInsideTheLines() {
        fun find(q: String, line: String, how: SearchHow = SearchHow()) = TextPattern(q, how).find(line).map { line.substring(it) }
        assertEquals(listOf("Canción", "cancion"), find("canción", "Canción y cancion"))
        assertEquals(emptyList<String>(), find("canción", "Canción", SearchHow(ignoreCase = false)))
        assertEquals(listOf("luz"), find("luz", "la luz y las luces y trasluz", SearchHow(wholeWord = true)))
        assertEquals(listOf("2026-10", "2026-11"), find("""\d{4}-\d\d""", "de 2026-10 a 2026-11", SearchHow(regex = true)))
        // «ß» becomes two letters without capitals or accents, and what's found is still in its place
        assertEquals(listOf("calle"), find("calle", "Straße, calle"))
        assertTrue(TextPattern("de la LUZ").matchesName("Factura de la luz.pdf"))
        assertTrue(runCatching { TextPattern("(", SearchHow(regex = true)) }.exceptionOrNull() is PatternSyntaxException)
    }

    @Test
    fun codeGetsItsColours() {
        fun paint(name: String, vararg lines: String) = Syntax.paint(lines.toList(), Syntax.of(name)!!).mapIndexed { i, spans -> spans.map { lines[i].substring(it.from, it.to) to it.paint } }
        assertEquals(
            listOf("fn" to Syntax.Paint.WORD, "main" to Syntax.Paint.CALL, "\"hola\"" to Syntax.Paint.STRING, "42" to Syntax.Paint.NUMBER, "// fin" to Syntax.Paint.COMMENT),
            paint("main.rs", "fn main() { x(\"hola\", 42) } // fin")[0].filter { it.first != "x" },
        )
        // a comment that goes on in the next line
        assertEquals(listOf(listOf("/* uno" to Syntax.Paint.COMMENT), listOf("dos */" to Syntax.Paint.COMMENT)), paint("a.c", "/* uno", "dos */"))
        assertNull(Syntax.of("notas.txt"))
    }

    /** A file that's a single line, like a minified JSON, doesn't go to the screen in one piece. */
    @Test
    fun endlessLinesAreCut() {
        assertEquals(listOf("uno", "", "dos"), pieces("uno\n\ndos"))
        val json = (1..5_000).joinToString(",", "{", "}") { "\"clave$it\":\"valor $it 🐈\"" }
        val cut = pieces(json)
        assertEquals(json, cut.joinToString(""))
        assertTrue(cut.all { it.length <= 2_000 && !it.last().isHighSurrogate() })
        assertTrue(cut.dropLast(1).all { it.last() in " ,;}>" })
        // nowhere to cut: every so many
        assertEquals(listOf(10, 10, 5), pieces("a".repeat(25), 10).map { it.length })
        assertEquals("🐈".repeat(9), pieces("🐈".repeat(9), 5).joinToString(""))
    }

    @Test
    fun theThemesFromTheDesktopSayWhatGoesOnTheirAccent() {
        val files = File("src/main/assets/themes").listFiles()!!.filter { "on_accent" in it.readText() }
        assertTrue("${files.size}", files.size >= 30)
        for (f in files) {
            val p = Palette.parseToml(f.nameWithoutExtension, f.readText())
            assertEquals(f.name, p.color("on_accent"), p.resolve().onAccent)
        }
    }

    @Test
    fun legibleColours() {
        val yellow = Rgb(0xffc600)
        val c = legibleOn(Rgb.WHITE, yellow, Rgb.BLACK)
        assertTrue(contrast(c, Rgb.WHITE) >= 4.5)
        // what can be read already is left alone
        assertEquals(yellow, legibleOn(Rgb.BLACK, yellow, Rgb.WHITE))
    }

    @Test
    fun keysInTheirLanguage() = assertEquals("Ctrl+Mayús+N", keys("Ctrl+Mayús+N"))
}
