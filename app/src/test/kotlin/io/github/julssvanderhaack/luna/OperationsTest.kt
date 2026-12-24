package io.github.julssvanderhaack.luna

import io.github.julssvanderhaack.luna.fs.Answer
import io.github.julssvanderhaack.luna.fs.Choice
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.FileOps
import io.github.julssvanderhaack.luna.fs.LocalVfs
import io.github.julssvanderhaack.luna.fs.Progress
import io.github.julssvanderhaack.luna.fs.Rates
import io.github.julssvanderhaack.luna.fs.Trash
import io.github.julssvanderhaack.luna.fs.Undo
import io.github.julssvanderhaack.luna.fs.Undoer
import io.github.julssvanderhaack.luna.fs.Vfs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** What a copy, a move, a rename and a delete must never do: lose something. */
class OperationsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(path: String, text: String) = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeText(text)
    }

    private fun entry(path: String): FileEntry = LocalVfs.stat(File(tmp.root, path).path)!!
    private fun text(path: String) = File(tmp.root, path).readText()
    private fun there(path: String) = File(tmp.root, path).exists()
    private fun names(dir: String) = File(tmp.root, dir).list()!!.sorted()
    private fun at(path: String) = File(tmp.root, path).path

    /** The phone's storage, but as another drive (so nothing can be renamed across) and with files that fail. */
    private open class Drive(
        override val id: String = "usb",
        val broken: Set<String> = emptySet(),
        /** Reading one of these ends too soon, as when a server hangs up. */
        val cut: Set<String> = emptySet(),
        val full: Boolean = false,
    ) : Vfs by LocalVfs {
        override fun openRead(path: String): InputStream {
            if (File(path).name in broken) throw IOException("open failed: EACCES (Permission denied)")
            val s = LocalVfs.openRead(path)
            if (File(path).name !in cut) return s
            return object : FilterInputStream(s) {
                var left = 2
                override fun read(b: ByteArray, off: Int, len: Int): Int = if (left == 0) -1 else super.read(b, off, minOf(len, left)).also { left -= it }
            }
        }

        override fun openWrite(path: String): OutputStream = if (full) throw IOException("write failed: ENOSPC (No space left on device)") else LocalVfs.openWrite(path)
        override fun exists(path: String) = LocalVfs.exists(path)
    }

    @Test
    fun oneThatFailsDoesntStopTheRest() = runBlocking {
        for (n in listOf("a", "b", "c")) file("de/$n.txt", n)
        File(tmp.root, "a").mkdirs()
        val ops = FileOps()
        val src = Drive(broken = setOf("b.txt"))
        val t = ops.transfer(src, src.list(at("de")).sortedBy { it.name }, LocalVfs, at("a"), move = true)
        assertEquals(listOf("a.txt", "c.txt"), names("a"))
        // the one that couldn't be read is still where it was, and nobody else is
        assertEquals(listOf("b.txt"), names("de"))
        assertEquals(2, t.pairs.size)
        assertEquals("No se ha podido mover «b.txt»: no hay permiso", ops.errors.single())
    }

    @Test
    fun aCopyCutShortIsNotACopy() = runBlocking {
        file("de/largo.txt", "0123456789")
        File(tmp.root, "a").mkdirs()
        val ops = FileOps()
        val src = Drive(cut = setOf("largo.txt"))
        val t = ops.transfer(src, src.list(at("de")), LocalVfs, at("a"), move = true)
        assertTrue(t.pairs.isEmpty() && names("a").isEmpty())
        assertEquals("0123456789", text("de/largo.txt"))
        assertTrue(ops.errors.single().contains("a medias"))
    }

    @Test
    fun replacingKeepsTheOldOneUntilTheNewOneIsWhole() = runBlocking {
        file("de/nota.txt", "nueva")
        file("a/nota.txt", "vieja")
        val replace: suspend (io.github.julssvanderhaack.luna.fs.Conflict) -> Answer = { Answer(Choice.REPLACE, true) }
        val broken = Drive(cut = setOf("nota.txt"))
        FileOps(ask = replace).let { ops ->
            ops.transfer(broken, broken.list(at("de")), LocalVfs, at("a"), move = false)
            assertEquals(1, ops.errors.size)
        }
        assertEquals("vieja", text("a/nota.txt"))
        assertEquals(listOf("nota.txt"), names("a"))
        val t = FileOps(ask = replace).transfer(LocalVfs, listOf(entry("de/nota.txt")), LocalVfs, at("a"), move = false)
        assertEquals("nueva", text("a/nota.txt"))
        assertEquals(setOf(at("a/nota.txt")), t.replaced)
        assertEquals(listOf("nota.txt"), names("a"))
    }

    @Test
    fun aFullDriveStopsEverythingAndSaysSo() = runBlocking {
        file("de/1.txt", "1")
        file("de/2.txt", "2")
        File(tmp.root, "a").mkdirs()
        val ops = FileOps()
        val t = ops.transfer(LocalVfs, LocalVfs.list(at("de")), Drive(full = true), at("a"), move = true)
        assertTrue(t.pairs.isEmpty())
        assertEquals(listOf("No queda sitio en el destino: no se ha copiado todo"), ops.errors)
        assertEquals(2, names("de").size)
    }

    @Test
    fun mergingAMoveLeavesWhatWasSkipped() = runBlocking {
        file("de/Fotos/1.jpg", "uno")
        file("de/Fotos/2.jpg", "dos")
        file("a/Fotos/1.jpg", "otra")
        val t = FileOps(ask = { c -> Answer(if (c.incoming.isDir) Choice.REPLACE else Choice.SKIP) })
            .transfer(LocalVfs, listOf(entry("de/Fotos")), LocalVfs, at("a"), move = true)
        assertEquals("otra", text("a/Fotos/1.jpg"))
        assertEquals("dos", text("a/Fotos/2.jpg"))
        // the skipped one, and so its folder, stay
        assertEquals(listOf("1.jpg"), names("de/Fotos"))
        assertEquals(listOf(at("de/Fotos/2.jpg") to at("a/Fotos/2.jpg")), t.pairs)
    }

    @Test
    fun aFileIsNeverSwappedForAFolderByARuleForFiles() = runBlocking {
        file("de/a.txt", "1")
        file("de/cosa", "archivo")
        file("a/a.txt", "0")
        file("a/cosa/dentro.txt", "carpeta")
        val asked = ArrayList<String>()
        FileOps(ask = { c ->
            asked += c.incoming.name
            Answer(if (c.existing.isDir) Choice.SKIP else Choice.REPLACE, forAll = true)
        }).transfer(LocalVfs, LocalVfs.list(at("de")).sortedBy { it.name }, LocalVfs, at("a"), move = false)
        assertEquals(listOf("a.txt", "cosa"), asked)
        assertEquals("carpeta", text("a/cosa/dentro.txt"))
    }

    @Test
    fun aLinkToAFolderThatHoldsItDoesntGoOnForever() = runBlocking {
        file("de/x.txt", "x")
        java.nio.file.Files.createSymbolicLink(File(tmp.root, "de/arriba").toPath(), File(tmp.root, "de").toPath())
        File(tmp.root, "a").mkdirs()
        val ops = FileOps()
        ops.transfer(LocalVfs, listOf(entry("de")), LocalVfs, at("a"), move = false)
        assertEquals("x", text("a/de/x.txt"))
        assertEquals(listOf("x.txt"), names("a/de"))
        assertEquals(1, ops.errors.size)
    }

    @Test
    fun cancellingSaysWhatWasDone() = runBlocking {
        for (n in 1..5) file("de/$n.txt", "$n")
        File(tmp.root, "a").mkdirs()
        val done = async(Dispatchers.IO) {
            val job = coroutineContext[kotlinx.coroutines.Job]!!
            val ops = FileOps({ p -> if (p.current == "3.txt") job.cancel() })
            val t = ops.transfer(LocalVfs, LocalVfs.list(at("de")).sortedBy { it.name }, LocalVfs, at("a"), move = false)
            Triple(t.pairs.size, ops.cancelled, names("a"))
        }
        val result = kotlinx.coroutines.CompletableDeferred<Triple<Int, Boolean, List<String>>>()
        done.invokeOnCompletion { }
        runCatching { done.await() }.onSuccess { result.complete(it) }.onFailure { result.complete(Triple(-1, true, names("a"))) }
        val (_, cancelled, there) = result.await()
        assertTrue(cancelled)
        // whole ones or nothing
        assertTrue(there.toString(), there.size in 2..3 && there.all { text("a/$it") == it.removeSuffix(".txt") })
    }

    @Test
    fun swappingNamesAndChangingCapitals() = runBlocking {
        file("d/a", "A")
        file("d/b", "B")
        file("d/c", "C")
        val ops = FileOps()
        ops.begin("")
        val done = ops.rename(LocalVfs, listOf(at("d/a") to at("d/b"), at("d/b") to at("d/a"), at("d/c") to at("d/c2")))
        assertEquals(3, done.size)
        assertEquals("BAC", text("d/a") + text("d/b") + text("d/c2"))
        assertEquals(listOf("a", "b", "c2"), names("d"))
    }

    @Test
    fun renamingNeverGoesOverSomething() = runBlocking {
        file("d/a", "A")
        file("d/z", "Z")
        val ops = FileOps()
        ops.begin("")
        assertTrue(ops.rename(LocalVfs, listOf(at("d/a") to at("d/z"))).isEmpty())
        assertEquals("AZ", text("d/a") + text("d/z"))
        assertEquals("No se ha podido renombrar «a»: ya existe «z»", ops.errors.single())
    }

    // ---- undo ----

    private fun undoer(trash: Boolean = true) = Undoer({ LocalVfs }, { tmp.root.path }, { trash })

    @Test
    fun undoingACopyGoesToTheTrashAndComesBack() = runBlocking {
        file("de/nota.txt", "hola")
        File(tmp.root, "a").mkdirs()
        val t = FileOps().transfer(LocalVfs, listOf(entry("de/nota.txt")), LocalVfs, at("a"), move = false)
        val u = Undo.Made("copiar", LocalVfs.id, t.created, Undo.Again.Copy(LocalVfs.id, listOf(entry("de/nota.txt")), at("a")))
        val back = undoer().reverse(FileOps(), u, undo = true)
        assertFalse(there("a/nota.txt"))
        assertEquals(1, Trash.list(tmp.root.path).size)
        assertNotNull(undoer().reverse(FileOps(), back!!, undo = false))
        assertEquals("hola", text("a/nota.txt"))
        assertTrue(Trash.list(tmp.root.path).isEmpty())
        assertEquals("hola", text("de/nota.txt"))
    }

    @Test
    fun undoingAMoveNeverGoesOverWhatIsThereNow() = runBlocking {
        file("de/nota.txt", "hola")
        File(tmp.root, "a").mkdirs()
        val t = FileOps().transfer(LocalVfs, listOf(entry("de/nota.txt")), LocalVfs, at("a"), move = true)
        file("de/nota.txt", "otra")
        val ops = FileOps()
        assertNull(undoer().reverse(ops, Undo.Moved("mover", LocalVfs.id, LocalVfs.id, t.pairs), undo = true))
        assertEquals("otra", text("de/nota.txt"))
        assertEquals("hola", text("a/nota.txt"))
        assertEquals(1, ops.errors.size)
        File(tmp.root, "de/nota.txt").delete()
        assertNotNull(undoer().reverse(FileOps(), Undo.Moved("mover", LocalVfs.id, LocalVfs.id, t.pairs), undo = true))
        assertEquals("hola", text("de/nota.txt"))
        assertFalse(there("a/nota.txt"))
    }

    @Test
    fun undoingARenameOfManyAtOnce() = runBlocking {
        file("d/1", "uno")
        file("d/2", "dos")
        val pairs = listOf(at("d/1") to at("d/2"), at("d/2") to at("d/3"))
        val ops = FileOps().apply { begin("") }
        val done = ops.rename(LocalVfs, pairs)
        assertEquals("uno" + "dos", text("d/2") + text("d/3"))
        val u = undoer()
        val redo = u.reverse(FileOps(), Undo.Moved("renombrar", LocalVfs.id, LocalVfs.id, done, renamed = true), undo = true)
        assertEquals("uno" + "dos", text("d/1") + text("d/2"))
        // the labels and the favourites are told where everything went
        assertEquals(2, u.moved.size)
        undoer().reverse(FileOps(), redo!!, undo = false)
        assertEquals("uno" + "dos", text("d/2") + text("d/3"))
    }

    @Test
    fun aNewFolderWithSomethingInItIsNotUndoneForGood() = runBlocking {
        file("nueva/dentro.txt", "x")
        val u = Undo.Made("crear", LocalVfs.id, listOf(at("nueva")), Undo.Again.Empty(true))
        try {
            undoer(trash = false).reverse(FileOps(), u, undo = true)
            error("la ha borrado")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("ya tiene algo dentro"))
        }
        assertEquals("x", text("nueva/dentro.txt"))
    }

    @Test
    fun oldTrashGoesAndNewTrashStays() = runBlocking {
        val now = System.currentTimeMillis()
        for (n in listOf("vieja", "nueva")) Trash.put(file(n, n), tmp.root.path)
        val old = Trash.list(tmp.root.path).first { it.originalPath.endsWith("vieja") }
        old.info.writeText(old.info.readText().replace(Regex("DeletionDate=.*"), "DeletionDate=2020-01-01T10:00:00"))
        assertEquals(1, Trash.purgeOlder(tmp.root.path, 30, now))
        assertEquals(listOf(at("nueva")), Trash.list(tmp.root.path).map { it.originalPath })
    }

    @Test
    fun ratesAndTimeLeft() {
        val r = Rates()
        assertNull(r.left(Progress("", total = 100, bytes = true)))
        // 1000 bytes every quarter of a second
        for (i in 0..20) r.sample(i * 250L, i * 1000L)
        assertEquals(4000.0, r.speed, 0.01)
        assertEquals(10.0, r.left(Progress("", done = 20_000, total = 60_000, bytes = true))!!, 0.01)
        assertEquals(0.0, r.left(Progress("", done = 60_000, total = 60_000, bytes = true))!!, 0.0)
        // two seconds without a byte: nobody knows
        for (i in 21..30) r.sample(i * 250L, 20_000L)
        assertNull(r.left(Progress("", done = 20_000, total = 60_000, bytes = true)))
        // only the last half minute is kept
        for (i in 31..400) r.sample(i * 250L, i * 1000L)
        assertTrue(r.points.last().at - r.points.first().at <= Rates.WINDOW)
    }

    @Test
    fun severalAtOnceAddUp() {
        fun going(done: Long, total: Long, speed: Long) = Progress("", done = done, total = total, bytes = true) to Rates().apply { for (i in 0..8) sample(i * 250L, done - (8 - i) * speed / 4) }
        val all = Operations.overall(listOf(going(10_000, 20_000, 1_000), going(30_000, 60_000, 2_000)))
        assertEquals(0.5f, all.fraction!!, 0.001f)
        assertEquals(3_000.0, all.speed, 1.0)
        // the last one to finish: 30 000 at 2 000 a second
        assertEquals(15.0, all.left!!, 0.1)
    }
}
