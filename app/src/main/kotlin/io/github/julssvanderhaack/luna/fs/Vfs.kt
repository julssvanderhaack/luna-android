package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * What the browser and the copy engine need from a file system. Every call
 * blocks: callers run them on Dispatchers.IO.
 */
interface Vfs {
    /** "local", or "sftp:<server id>": clipboard entries remember where they came from. */
    val id: String
    fun list(dir: String): List<FileEntry>
    fun stat(path: String): FileEntry?
    fun exists(path: String) = stat(path) != null
    fun mkdir(path: String)
    fun createFile(path: String)
    /** Rename or move within this file system. Returns false if it has to be copied instead. */
    fun move(from: String, to: String): Boolean
    fun deleteOne(path: String, isDir: Boolean)
    fun openRead(path: String): InputStream
    fun openWrite(path: String): OutputStream
    fun setModified(path: String, millis: Long) {}

    /** False once a server has hung up. */
    val isOpen: Boolean get() = true

    /** "Foto.jpg" and "foto.jpg" are the same file here (the phone's shared storage, pendrives, Windows). */
    val ignoresCase: Boolean get() = false

    /** [path] with its links followed. */
    fun realPath(path: String): String = path

    /** Puts the file [from] in the place of the file [to] in one step, if this file system can: either the old one is there or the new one. */
    fun replace(from: String, to: String): Boolean = false

    /** Bytes free where [dir] is, or null if there's no telling. */
    fun free(dir: String): Long? = null

    /** The biggest file that fits where [dir] is, whatever the free space (FAT32: 4 GB). */
    fun maxFile(dir: String): Long = Long.MAX_VALUE

    /** Makes sure what was written to [path] has reached the drive, for when the original is about to go. */
    fun sync(path: String) {}

    /**
     * True when both paths are one and the same thing: written the same, through a link, or
     * with other capitals where that makes no difference.
     */
    fun same(a: String, b: String): Boolean {
        if (a == b) return true
        val ra = realPath(a).trimEnd('/')
        val rb = realPath(b).trimEnd('/')
        if (ra == rb) return true
        if (!ignoresCase || !ra.equals(rb, ignoreCase = true)) return false
        if (Paths.name(ra) == Paths.name(rb)) return same(Paths.parent(ra), Paths.parent(rb))
        // a pendrive in some Linux format does tell them apart: then the folder has both
        val names = runCatching { list(Paths.parent(rb)).map { it.name }.toSet() }.getOrDefault(emptySet())
        return !(Paths.name(ra) in names && Paths.name(rb) in names)
    }

    /** Owner, group and rwx bits, when the file system has them. */
    fun permissions(path: String): Perms? = null
    fun chmod(path: String, mode: Int): Unit = throw IOException(tr("Aquí no se pueden cambiar los permisos"))

    /** Removes a file, or a folder and everything inside it. */
    fun delete(entry: FileEntry) {
        if (entry.isDir && !entry.isLink) list(entry.path).forEach { delete(it) }
        deleteOne(entry.path, entry.isDir && !entry.isLink)
    }
}

/** POSIX permissions: [mode] holds the 12 low bits (setuid, setgid, sticky, rwxrwxrwx). */
data class Perms(val mode: Int, val owner: String, val group: String, val canChange: Boolean) {
    val octal get() = "%04o".format(mode and 0xFFF)
    val text get() = buildString {
        val chars = "rwxrwxrwx"
        for (i in 0 until 9) append(if (mode and (1 shl (8 - i)) != 0) chars[i] else '-')
    }
}

object LocalVfs : Vfs {
    override val id = "local"
    override val ignoresCase get() = true

    /** One lstat per file (plus a stat for links) instead of the five calls java.io.File makes. */
    fun entry(f: File): FileEntry {
        val p = f.toPath()
        val own = try {
            Files.readAttributes(p, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        } catch (_: Exception) {
            return FileEntry(f.name, f.path, false, 0, 0)
        }
        // a link shows what it points to; a broken one stays a plain entry
        val a = if (own.isSymbolicLink) runCatching { Files.readAttributes(p, BasicFileAttributes::class.java) }.getOrNull() ?: own else own
        return FileEntry(
            name = f.name,
            path = f.path,
            isDir = a.isDirectory,
            size = if (a.isRegularFile) a.size() else 0,
            modified = a.lastModifiedTime().toMillis(),
            isLink = own.isSymbolicLink,
        )
    }

    override fun list(dir: String): List<FileEntry> {
        val f = File(dir)
        val names = f.list() ?: throw IOException(
            when {
                !f.exists() -> tr("La carpeta ya no existe")
                dir.startsWith("/storage/") || dir.startsWith("/sdcard") -> tr("Sin permiso para leer esta carpeta")
                else -> tr("Sin permiso para leer esta carpeta.\nEs del sistema: Android solo deja entrar con root.")
            },
        )
        return names.map { entry(File(f, it)) }
    }

    override fun stat(path: String) = File(path).takeIf { it.exists() }?.let { entry(it) }

    override fun mkdir(path: String) {
        if (!File(path).mkdir()) throw IOException(tr("No se ha podido crear la carpeta"))
    }

    override fun createFile(path: String) {
        if (!File(path).createNewFile()) throw IOException(tr("No se ha podido crear el archivo"))
    }

    override fun move(from: String, to: String) = File(from).renameTo(File(to))

    override fun realPath(path: String): String = runCatching { File(path).canonicalPath }.getOrDefault(path)

    // rename(2) puts one file over another in one go
    override fun replace(from: String, to: String) = File(from).renameTo(File(to))

    override fun free(dir: String): Long? = File(dir).usableSpace.takeIf { it > 0 }

    /** A pendrive or a card: /storage/1234-ABCD. */
    private fun removable(path: String): String? =
        path.takeIf { it.startsWith("/storage/") }?.removePrefix("/storage/")?.substringBefore('/')?.takeIf { it.isNotEmpty() && it != "emulated" && it != "self" }

    override fun maxFile(dir: String): Long {
        val id = removable(dir) ?: return Long.MAX_VALUE
        // "/dev/block/vold/public:8,1 /mnt/media_rw/1234-ABCD vfat rw,…"
        val fat = runCatching {
            File("/proc/mounts").useLines { lines -> lines.map { it.split(' ') }.any { it.size > 2 && it[1].endsWith("/$id") && it[2] == "vfat" } }
        }.getOrDefault(false)
        return if (fat) 0xFFFFFFFFL else Long.MAX_VALUE
    }

    override fun sync(path: String) {
        // only what can be pulled out: the phone's own storage looks after itself
        if (removable(path) != null) java.io.RandomAccessFile(path, "rw").use { it.fd.sync() }
    }

    override fun deleteOne(path: String, isDir: Boolean) {
        val f = File(path)
        if (!f.delete() && f.exists()) throw IOException(tr("No se ha podido borrar %1", f.name))
    }

    override fun openRead(path: String): InputStream = FileInputStream(path)
    override fun openWrite(path: String): OutputStream = FileOutputStream(path)
    override fun setModified(path: String, millis: Long) {
        File(path).setLastModified(millis)
    }

    override fun permissions(path: String): Perms? = runCatching {
        val p = File(path).toPath()
        val mode = (Files.getAttribute(p, "unix:mode", LinkOption.NOFOLLOW_LINKS) as Int) and 0xFFF
        val owner = Files.getOwner(p, LinkOption.NOFOLLOW_LINKS).name
        val group = runCatching { (Files.getAttribute(p, "unix:group", LinkOption.NOFOLLOW_LINKS) as java.security.Principal).name }.getOrDefault("")
        // shared storage is FUSE with fixed permissions; only Luna's own files (and root) can change
        Perms(mode, owner, group, canChange = !path.startsWith("/storage/") && !path.startsWith("/sdcard") && File(path).canWrite())
    }.getOrNull()

    override fun chmod(path: String, mode: Int) {
        val set = java.nio.file.attribute.PosixFilePermissions.fromString(Perms(mode, "", "", true).text)
        Files.setPosixFilePermissions(File(path).toPath(), set)
    }
}
