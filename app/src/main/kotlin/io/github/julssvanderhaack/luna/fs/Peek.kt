package io.github.julssvanderhaack.luna.fs

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** The first lines of the texts, once they've been read, to show them in their cards. */
object Peek {
    private val cache = LruCache<String, String>(1000)

    private fun key(e: FileEntry) = "${e.path}|${e.modified}|${e.size}"

    /** Null if they haven't been read yet; empty if it isn't a text. */
    fun cached(e: FileEntry): String? = cache.get(key(e))

    suspend fun load(e: FileEntry): String = cached(e) ?: withContext(Dispatchers.IO) { firstLines(File(e.path)) }.also { cache.put(key(e), it) }
}

private const val BYTES = 2048

/** Up to 16 lines of up to 64 letters, as in desktop Luna (its text.rs); nothing if it isn't a text. Blocking. */
fun firstLines(f: File): String {
    val b = ByteArray(BYTES + 1)
    var n = 0
    try {
        f.inputStream().use { input ->
            while (n < b.size) n += input.read(b, n, b.size - n).takeIf { it > 0 } ?: break
        }
    } catch (_: IOException) {
        return ""
    }
    fun clean(line: String) = line.replace("\t", "    ").filterNot { it.isISOControl() }.take(64).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trimEnd()
    val text = decodeText(b.copyOf(minOf(n, BYTES)), cut = n > BYTES) ?: return ""
    return text.lineSequence().map(::clean).dropWhile { it.isEmpty() }.take(16).toList().dropLastWhile { it.isEmpty() }.joinToString("\n")
}

/** UTF-8, UTF-16 if it says so at the start, or the old letters of Windows; null if it isn't a text. [cut]: there's more after it. */
internal fun decodeText(b: ByteArray, cut: Boolean): String? {
    fun starts(vararg with: Int) = b.size >= with.size && with.indices.all { b[it] == with[it].toByte() }
    if (starts(0xff, 0xfe)) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
    if (starts(0xfe, 0xff)) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
    if (b.any { it == 0.toByte() }) return null
    val from = if (starts(0xef, 0xbb, 0xbf)) 3 else 0
    val out = CharBuffer.allocate(b.size)
    // where it's cut, the last letter may be missing a piece, and that isn't an error
    val r = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b, from, b.size - from), out, !cut)
    if (!r.isError) return String(out.array(), 0, out.position())
    // what has control codes in it isn't an old text: it's something else
    if (b.any { it in 0..0x1f && it.toInt().toChar() !in "\t\n\r\u000c\u001b" }) return null
    return String(b, from, b.size - from, Charset.forName("windows-1252"))
}
