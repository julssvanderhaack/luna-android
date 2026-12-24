package io.github.julssvanderhaack.luna

import androidx.compose.ui.geometry.Size
import io.github.julssvanderhaack.luna.fs.FileClass
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.decodeText
import io.github.julssvanderhaack.luna.fs.extLabel
import io.github.julssvanderhaack.luna.fs.firstLines
import io.github.julssvanderhaack.luna.theme.Palette
import io.github.julssvanderhaack.luna.theme.contrast
import io.github.julssvanderhaack.luna.ui.desk.CardSize
import io.github.julssvanderhaack.luna.ui.desk.breakable
import io.github.julssvanderhaack.luna.ui.desk.fit
import io.github.julssvanderhaack.luna.ui.desk.folderFill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The cards of desktop mode, with the same cases as desktop Luna's own tests (tiles.rs, text.rs, names.rs). */
class CardsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun size(px: Float, letter: Float = 14f) = CardSize.of(px, letter, line = letter * 1.18f, small = letter * 1.04f, digit = letter * 0.5f)
    private fun file(name: String, size: Long = 10) = FileEntry(name, "/$name", false, size, 0)

    @Test
    fun theSmallerTheIconsTheCloserTheyAre() {
        for ((px, art, w) in listOf(Triple(32f, 43f, 79f), Triple(48f, 64f, 104f), Triple(96f, 128f, 187f), Triple(192f, 256f, 366f))) {
            val z = size(px)
            assertEquals(px, z.artH)
            assertEquals(art, z.artW)
            assertEquals(w, z.w)
        }
        // with a small letter: otherwise, at 100 % it's the date that says how wide they are
        val all = listOf(32f, 48f, 64f, 96f, 128f, 192f).map { size(it, 12f) }
        all.zipWithNext { a, b ->
            assertTrue("a lo ancho", a.w - a.artW < b.w - b.artW)
            assertTrue("a lo alto", a.h - a.artH < b.h - b.artH + 0.01f)
        }
        // under 100 %, there's no room for the date
        assertEquals(listOf(true, true, false, false, false, false), all.map { it.short })
        // a big letter needs more of it
        assertTrue(size(32f, 20f).w > size(32f).w && size(64f, 20f).w > size(64f).w)
    }

    @Test
    fun picturesAreWholeAndFilmsFillTheirBox() {
        assertEquals(Size(128f, 48f), fit(128f, 96f, 256f, 96f, crop = false))
        assertEquals(Size(36f, 96f), fit(128f, 96f, 96f, 256f, crop = false))
        assertEquals(Size(128f, 96f), fit(128f, 96f, 256f, 96f, crop = true))
        // a small one isn't blown up to more than twice its size
        assertEquals(Size(32f, 24f), fit(128f, 96f, 16f, 12f, crop = false))
        assertEquals(Size(32f, 24f), fit(128f, 96f, 16f, 12f, crop = true))
    }

    @Test
    fun foldersStandOutOnEveryTheme() {
        val themes = File("src/main/assets/themes").listFiles { f -> f.extension == "toml" }!!
        assertTrue(themes.size > 50)
        for (f in themes) {
            val p = Palette.parseToml(f.nameWithoutExtension, f.readText()).resolve()
            assertTrue(f.name, contrast(folderFill(p), p.background) >= 1.4)
        }
    }

    @Test
    fun everyFileIsOfItsClass() {
        val all = mapOf(
            "foto.JPG" to FileClass.IMAGE, "retoque.psd" to FileClass.IMAGE, "corto.mkv" to FileClass.VIDEO, "canción.mp3" to FileClass.MUSIC, "informe.pdf" to FileClass.DOCUMENT, "notas.md" to FileClass.DOCUMENT,
            "LICENSE" to FileClass.DOCUMENT, "novela.epub" to FileClass.DOCUMENT, "hoja.ods" to FileClass.SPREADSHEET, "datos.csv" to FileClass.SPREADSHEET, "charla.pptx" to FileClass.PRESENTATION, "main.rs" to FileClass.CODE,
            "Makefile" to FileClass.CODE, "ajustes.toml" to FileClass.CODE, "copia.tar.gz" to FileClass.ARCHIVE, "cómic.cbz" to FileClass.ARCHIVE, "debian.iso" to FileClass.DISK, "luna.apk" to FileClass.PACKAGE,
            "instalar.sh" to FileClass.PROGRAM, "Ubuntu.ttf" to FileClass.FONT, "contactos.sqlite" to FileClass.DATABASE, "cosa.xyz" to FileClass.OTHER, ".bashrc" to FileClass.OTHER,
        )
        assertEquals(all, all.mapValues { FileClass.of(file(it.key)) })
        assertEquals(FileClass.FOLDER, FileClass.of(FileEntry("cosas.zip", "/cosas.zip", true, 0, 0)))
        // of a .ts, how big it is says if it's a film
        assertEquals(FileClass.CODE, FileClass.of(file("app.ts", 5_000)))
        assertEquals(FileClass.VIDEO, FileClass.of(file("app.ts", 188L * 60_000)))

        for (name in listOf("notas.md", "main.rs", "instalar.sh", "datos.csv", "README", ".bashrc", "cosa.xyz")) assertTrue(name, FileClass.mayBeText(file(name)))
        for (name in listOf("informe.pdf", "carta.docx", "foto.jpg", "copia.zip", "programa.exe", "hoja.xlsx")) assertFalse(name, FileClass.mayBeText(file(name)))
        assertFalse("vacío", FileClass.mayBeText(file("notas.md", 0)))
    }

    @Test
    fun theLabelIsTheExtension() {
        assertEquals("ZIP", extLabel("copia.zip"))
        assertEquals("GZ", extLabel("copia.tar.gz"))
        assertEquals("JSON", extLabel("a.jsonc"))
        for (name in listOf("Makefile", ".bashrc", "raro.", "v1.2 final", "a.demasiado_larga")) assertNull(name, extLabel(name))
    }

    @Test
    fun aWordThatDoesntFitIsCutAfterASign() {
        fun parts(name: String) = breakable(name) { it.length <= 8 }.split('\u200B')
        assertEquals(listOf("canción.", "mp3"), parts("canción.mp3"))
        assertEquals(listOf("nota.txt"), parts("nota.txt"))
        // the rest of the name can go on after its spaces and hyphens
        assertEquals(listOf("Manual de la lavadora.", "pdf"), parts("Manual de la lavadora.pdf"))
        assertEquals(listOf("debian-13.2.0-amd64-netinst.", "iso"), parts("debian-13.2.0-amd64-netinst.iso"))
        // not after the one it starts with
        assertEquals(listOf(".bash_", "history"), parts(".bash_history"))
        assertEquals(listOf(".configuración"), parts(".configuración"))
    }

    @Test
    fun textsShowTheirFirstLines() {
        fun lines(b: ByteArray) = firstLines(tmp.newFile().apply { writeBytes(b) })
        fun lines(s: String) = lines(s.toByteArray())
        assertEquals("primera\n    segunda", lines("\n\nprimera\r\n\tsegunda  \n\n\n"))
        assertEquals((1..16).joinToString("\n"), lines((1..40).joinToString("\n")))
        assertEquals("a".repeat(64), lines("a".repeat(500)))
        // an emoji isn't cut in half
        assertEquals("a".repeat(63), lines("a".repeat(63) + "😀"))
        assertEquals("", lines(""))
        assertEquals("", firstLines(File(tmp.root, "no está")))
        // however it's written
        assertEquals("año", lines(byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte()) + "año".toByteArray()))
        assertEquals("año", lines(byteArrayOf(0xff.toByte(), 0xfe.toByte()) + "año".toByteArray(Charsets.UTF_16LE)))
        assertEquals("año", lines("año".toByteArray(Charsets.ISO_8859_1)))
        // what isn't a text
        assertEquals("", lines(byteArrayOf(0x7f, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 0, 1)))
        assertEquals("", lines(byteArrayOf(0x85.toByte(), 3, 4, 'x'.code.toByte())))
        // the last letter, cut in two, is left out; in the middle, it's that it isn't UTF-8
        val n = "ñ".toByteArray()
        assertEquals("ab", decodeText("ab".toByteArray() + n[0], cut = true))
        assertEquals("abÃ", decodeText("ab".toByteArray() + n[0], cut = false))
    }
}
