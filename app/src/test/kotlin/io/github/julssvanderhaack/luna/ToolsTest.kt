package io.github.julssvanderhaack.luna

import io.github.julssvanderhaack.luna.fs.Compare
import io.github.julssvanderhaack.luna.fs.DateBounds
import io.github.julssvanderhaack.luna.fs.Duplicates
import io.github.julssvanderhaack.luna.fs.Family
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.FileOps
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.LabelStore
import io.github.julssvanderhaack.luna.fs.Labels
import io.github.julssvanderhaack.luna.fs.LocalVfs
import io.github.julssvanderhaack.luna.fs.NamePattern
import io.github.julssvanderhaack.luna.fs.RenameRule
import io.github.julssvanderhaack.luna.fs.Renaming
import io.github.julssvanderhaack.luna.fs.SearchFilter
import io.github.julssvanderhaack.luna.fs.Tag
import io.github.julssvanderhaack.luna.fs.followed
import io.github.julssvanderhaack.luna.fs.grouped
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.ui.Layout
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.Outside
import io.github.julssvanderhaack.luna.ui.PaneState
import io.github.julssvanderhaack.luna.ui.SessionStore
import io.github.julssvanderhaack.luna.ui.TabState
import io.github.julssvanderhaack.luna.ui.Workspace
import io.github.julssvanderhaack.luna.ui.desk.Glyph
import io.github.julssvanderhaack.luna.ui.desk.glyphOf
import io.github.julssvanderhaack.luna.ui.formatLeft
import io.github.julssvanderhaack.luna.ui.key
import io.github.julssvanderhaack.luna.ui.locFromKey
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ToolsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun e(name: String, modified: Long = 0, size: Long = 0, dir: Boolean = false, parent: String = "/d") = FileEntry(name, "$parent/$name", dir, size, modified)

    private fun file(path: String, text: String, age: Long = 0) = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeText(text)
        if (age > 0) setLastModified(System.currentTimeMillis() - age * 1000)
    }

    @Test
    fun namePatterns() {
        fun ok(p: String, vararg names: String) = names.forEach { assertTrue("$p ~ $it", NamePattern(p).matches(it)) }
        fun no(p: String, vararg names: String) = names.forEach { assertFalse("$p ~ $it", NamePattern(p).matches(it)) }
        ok("cancion", "Mi Canción.mp3")
        ok("*.jp?g", "FOTO.JPEG", "a.jpeg")
        no("*.jp?g", "a.jpg", "a.jpeg.txt")
        ok("IMG_202[3-5]*", "img_2024_01.png")
        no("IMG_202[!3-5]*", "IMG_2024.png")
        ok("[abc]", "x [ABC].mp3")
        no("[abc]", "a")
        ok("*", "lo que sea")
        no("a?c", "ac")
    }

    @Test
    fun searchByFamily() {
        val docs = SearchFilter(family = Family.DOCUMENTS)
        assertTrue(docs.keeps(e("informe.pdf")) && docs.keeps(e("nota.txt")))
        assertFalse(docs.keeps(e("foto.jpg")) || docs.keeps(e("Documentos", dir = true)))
        assertTrue(SearchFilter(family = Family.FOLDERS).keeps(e("x", dir = true)))
    }

    @Test
    fun groupsByTheCalendar() {
        val zone = ZoneId.of("Europe/Madrid")
        fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
        // the day after the clocks change: yesterday had 25 hours
        val bounds = DateBounds(at(2026, 10, 26, 1), zone)
        val list = listOf(at(2026, 10, 26, 0) + 1, at(2026, 10, 25, 0), at(2026, 10, 24), at(2026, 10, 2), at(2026, 3, 1), at(2019, 5, 5), 0L).map { e("$it", it) }
        assertEquals(listOf("Hoy", "Ayer", "Esta semana", "Este mes", "Este año", "2019", "Sin fecha"), grouped(list, GroupBy.DATE, bounds).map { it.first.label })
        val months = grouped(list, GroupBy.MONTH, bounds).map { it.first.label to it.second.size }
        assertEquals(listOf("Octubre" to 4, "Marzo" to 1, "Mayo de 2019" to 1, "Sin fecha" to 1), months)
        // sorted the other way round, the groups stay where they are
        assertEquals(grouped(list, GroupBy.DATE, bounds).map { it.first }, grouped(list.reversed(), GroupBy.DATE, bounds).map { it.first })
        assertEquals(listOf("Carpetas", "Imágenes", "Otros"), grouped(listOf(e("x.raro"), e("a.jpg"), e("d", dir = true)), GroupBy.TYPE).map { it.first.label })
        assertEquals(LocalDate.of(2026, 10, 26).atStartOfDay(zone).toInstant().toEpochMilli(), bounds.today)
    }

    @Test
    fun labelsFollowWhatMoves() {
        var l = Labels().star(listOf("/a/x", "/b")).tag(listOf("/a/x", "/a/y"), Tag.RED).tag(listOf("/a/y"), Tag.BLUE)
        assertEquals(Tag.BLUE, l.tagOf("/a/y"))
        assertEquals(listOf(Tag.RED, Tag.BLUE), l.used)
        l = l.follow(listOf("/a" to "/c/a"))
        assertTrue(l.isStarred("/c/a/x") && l.isStarred("/b") && !l.isStarred("/a/x"))
        assertEquals(Tag.RED, l.tagOf("/c/a/x"))
        // two that swap names swap labels too
        l = Labels().tag(listOf("/1"), Tag.RED).tag(listOf("/2"), Tag.GREEN).follow(listOf("/1" to "/2", "/2" to "/1"))
        assertEquals(Tag.RED, l.tagOf("/2"))
        assertEquals(Tag.GREEN, l.tagOf("/1"))
        assertEquals("/abc", followed("/abc", listOf("/ab" to "/x")))
        assertEquals("sftp:1:/n/d", followed("sftp:1:/v/d", listOf("sftp:1:/v" to "sftp:1:/n")))
        // and they're still there the next time
        LabelStore(tmp.root).change { it.star(listOf("/a")).tag(listOf("/b"), Tag.GRAY) }
        LabelStore(tmp.root).labels.value.let { assertTrue(it.isStarred("/a") && it.tagOf("/b") == Tag.GRAY) }
    }

    @Test
    fun batchRename() {
        val files = listOf(e("IMG 10.jpg", 3), e("IMG 2.jpg", 9), e("copia.tar.gz", 5), e("Carpeta.v2", dir = true))
        val sorted = Renaming.order(RenameRule(), files)
        assertEquals(listOf("Carpeta.v2", "copia.tar.gz", "IMG 2.jpg", "IMG 10.jpg"), sorted.map { it.name })
        fun go(r: RenameRule) = Renaming.apply(r, sorted).first
        assertEquals(listOf("Carpeta.v2", "copia.tar.gz", "Playa 2.jpg", "Playa 10.jpg"), go(RenameRule(find = "img", replace = "Playa")))
        assertEquals(listOf("Foto 08", "Foto 09.tar.gz", "Foto 10.jpg", "Foto 11.jpg"), go(RenameRule(RenameRule.Mode.TEMPLATE, start = 8)))
        assertEquals("2-IMG.jpg", go(RenameRule(find = "(\\w+) (\\d+)", replace = "\\2-\\1", regex = true))[2])
        // what looks like a pattern isn't one unless you say so
        assertEquals(sorted.map { it.name }, go(RenameRule(find = ".*", replace = "x")))
        assertEquals(listOf("CARPETA.V2", "COPIA.tar.gz", "IMG 2.jpg", "IMG 10.jpg"), go(RenameRule(RenameRule.Mode.CASE, case = RenameRule.Case.UPPER)))
        assertTrue(Renaming.apply(RenameRule(find = "(", regex = true), sorted).second != null)
        // names that are taken, by the others or by something else there
        val two = listOf(e("a.txt"), e("b.txt"))
        val there = mapOf("/d" to setOf("a.txt", "b.txt", "C.txt"))
        assertEquals(listOf(null, null), Renaming.problems(two, listOf("b.txt", "a.txt"), there))
        assertEquals(listOf("Dos acabarían con el mismo nombre"), Renaming.problems(two, listOf("x", "X"), there).distinct())
        assertEquals("Ya existe «c.txt»", Renaming.problems(two, listOf("c.txt", "b.txt"), there)[0])
        assertEquals("El nombre no puede contener «/»", Renaming.problems(two, listOf("a/b", "b.txt"), there)[0])
    }

    @Test
    fun duplicatesByContents() = runBlocking {
        val same = "x".repeat(100_000)
        file("viejo.bin", same, age = 300)
        file("sub/copia.bin", same, age = 100)
        // same size, and even the same beginning, but not the same
        file("parecido.bin", same.dropLast(1) + "y")
        file(".oculto.bin", same)
        file("otro.txt", "nada")
        val found = Duplicates.find(listOf(tmp.root.path, File(tmp.root, "sub").path))
        assertEquals(listOf(listOf("viejo.bin", "copia.bin")), found.map { g -> g.files.map { it.name } })
        assertEquals(100_000L, found[0].waste)
        assertEquals(3, Duplicates.find(listOf(tmp.root.path), Duplicates.Options(hidden = true)).single().files.size)
    }

    @Test
    fun compareAndSync() = runBlocking {
        file("a/solo.txt", "a", age = 50)
        file("a/igual.txt", "=", age = 50).let { File(tmp.root, "b/igual.txt").apply { parentFile!!.mkdirs(); writeText("="); setLastModified(it.lastModified() + 1500) } }
        file("a/nuevo.txt", "nuevo", age = 10)
        file("b/nuevo.txt", "viejo", age = 500)
        file("b/carpeta/dentro.txt", "b", age = 50)
        val a = File(tmp.root, "a").path
        val b = File(tmp.root, "b").path
        suspend fun look(contents: Boolean = false) = Compare.compare(LocalVfs, a, LocalVfs, b, hidden = false, contents = contents)
        val items = look()
        assertEquals(
            mapOf("carpeta" to Compare.State.ONLY_B, "igual.txt" to Compare.State.SAME, "nuevo.txt" to Compare.State.NEWER_A, "solo.txt" to Compare.State.ONLY_A),
            items.associate { it.rel to it.state },
        )
        val forth = FileOps().copyOver(LocalVfs, Compare.copies(items, a, b, toB = true), LocalVfs, "")
        assertEquals(setOf("$b/nuevo.txt"), forth.replaced)
        assertEquals(setOf("$b/nuevo.txt", "$b/solo.txt"), forth.created.toSet())
        FileOps().copyOver(LocalVfs, Compare.copies(items, a, b, toB = false), LocalVfs, "")
        assertEquals("b", File(a, "carpeta/dentro.txt").readText())
        assertTrue(look().all { it.state == Compare.State.SAME })
        // same size and date, other contents: only reading them tells
        File(b, "igual.txt").apply { val t = lastModified(); writeText("!"); setLastModified(t) }
        assertTrue(look().all { it.state == Compare.State.SAME })
        assertEquals(Compare.State.DIFFERS, look(contents = true).first { it.rel == "igual.txt" }.state)
    }

    @Test
    fun tabsAndWorkspacesComeBack() {
        val layout = Layout(
            listOf(
                TabState(1, listOf(Loc.Local("/a"), Loc.Remote("s1", "/b:c")), pinned = true),
                TabState(2, listOf(Loc.Labelled(Tag.BLUE)), panes = listOf(PaneState(Loc.Computer, DeskView.DETAILS), PaneState(Loc.Bin, DeskView.ICONS)), active = 1, split = 0.3f),
            ),
            current = 1,
        )
        val store = SessionStore(tmp.root)
        assertNull(store.last())
        store.save(layout, again = true)
        val (back, again) = SessionStore(tmp.root).last()!!
        assertTrue(again)
        assertEquals(layout.current, back.current)
        assertEquals(layout.tabs[0], back.tabs[0])
        assertEquals(layout.tabs[1].panes, back.tabs[1].panes)
        store.saveWorkspace(Workspace("Viaje", layout))
        store.saveWorkspace(Workspace("viaje", layout.copy(current = 0)))
        store.saveWorkspace(Workspace("Casa", layout))
        assertEquals(listOf("Casa" to 1, "viaje" to 0), store.workspaces().map { it.name to it.layout.current })
        store.deleteWorkspace("Casa")
        assertEquals(1, store.workspaces().size)
        // a file nobody understands isn't written over
        File(tmp.root, "workspaces.json").writeText("{roto")
        assertTrue(runCatching { store.saveWorkspace(Workspace("x", layout)) }.isFailure)
        assertEquals("{roto", File(tmp.root, "workspaces.json").readText())
        assertFalse(Layout(listOf(TabState(1, listOf(Loc.Local("/a"))))).worthKeeping)
    }

    @Test
    fun placesAsText() {
        for (l in listOf(Loc.Local("/a b"), Loc.Remote("x", "/y:z"), Loc.Labelled(null), Loc.Labelled(Tag.RED), Loc.Computer, Loc.Bin)) assertEquals(l, locFromKey(l.key))
        assertNull(locFromKey("cualquier cosa"))
    }

    @Test
    fun pathsFromOtherApps() {
        val phone = "/storage/emulated/0"
        assertEquals("$phone/Download/x y", Outside.storagePath("primary:Download/x y", phone))
        assertEquals(phone, Outside.storagePath("primary:", phone))
        assertEquals("/storage/1A2B-3C4D/dcim", Outside.storagePath("1A2B-3C4D:dcim", phone))
        assertNull(Outside.storagePath("primary:../../data", phone))
        assertNull(Outside.storagePath("../x:y", phone))
        assertNull(Outside.storagePath("nada", phone))
    }

    @Test
    fun timeLeftInWords() {
        assertEquals("1 s", formatLeft(0.2))
        assertEquals("5 min 40 s", formatLeft(339.1))
        assertEquals("2 h 5 min", formatLeft(7_500.0))
        assertEquals("1 min", formatLeft(60.0))
    }

    @Test
    fun everyFileHasItsIcon() {
        assertEquals(Glyph.Badge("rs"), glyphOf("main.rs").first)
        assertEquals(Glyph.Gear, glyphOf("Makefile").first)
        assertEquals(Glyph.Image, glyphOf("foto.JPG").first)
        assertEquals(Glyph.Git, glyphOf(".gitignore").first)
        assertEquals(Glyph.Page, glyphOf("sin extensión").first)
        assertEquals(Glyph.Media, glyphOf("película.mkv").first)
    }
}
