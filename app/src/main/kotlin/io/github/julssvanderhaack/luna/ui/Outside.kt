package io.github.julssvanderhaack.luna.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import io.github.julssvanderhaack.luna.tr
import java.io.File
import java.io.IOException

/** What other apps send to Luna: files and folders to open, and things to keep. */
object Outside {
    /** The real path behind [uri], when there is one: file://, and the storage documents file managers hand out. */
    fun path(context: Context, uri: Uri): String? = when {
        uri.scheme == "file" -> uri.path
        uri.authority == "com.android.externalstorage.documents" -> runCatching {
            val id = if (DocumentsContract.isTreeUri(uri) && uri.pathSegments.size < 4) DocumentsContract.getTreeDocumentId(uri) else DocumentsContract.getDocumentId(uri)
            storagePath(id, Environment.getExternalStorageDirectory().path)
        }.getOrNull()
        uri.scheme == "content" -> runCatching {
            context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        else -> null
    }?.takeIf { File(it).exists() }

    /** "primary:Download/x" → /storage/emulated/0/Download/x; "1A2B-3C4D:x" → /storage/1A2B-3C4D/x. */
    fun storagePath(id: String, primary: String): String? {
        val volume = id.substringBefore(':', "").ifEmpty { return null }
        val rest = id.substringAfter(':').trim('/')
        // out of its volume isn't somewhere a document can be
        if (rest.split('/').any { it == ".." } || '/' in volume) return null
        val root = if (volume == "primary") primary else "/storage/$volume"
        return if (rest.isEmpty()) root else "$root/$rest"
    }

    private fun nameOf(context: Context, uri: Uri): Pair<String?, Long> = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) to (if (c.isNull(1)) 0 else c.getLong(1)) else null
        }
    }.getOrNull() ?: (uri.lastPathSegment to 0L)

    /** A name that's safe to give a file, whatever the other app says. */
    fun safeName(name: String?, mime: String?): String {
        val clean = name.orEmpty().substringAfterLast('/').replace(Regex("[\\u0000-\\u001f]"), "").trim().take(200)
        val base = if (clean.isEmpty() || clean == "." || clean == "..") tr("Compartido") else clean
        if ('.' in base || mime == null) return base
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: return base
        return "$base.$ext"
    }

    /** A copy in the cache of what [uri] holds, to look at; null if it can't be read. */
    fun copy(context: Context, uri: Uri, mime: String?): File? = try {
        val dir = File(context.cacheDir, "archivos/fuera").apply { mkdirs() }
        val f = File(dir, safeName(nameOf(context, uri).first, mime))
        context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }?.let { f }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    /** The files behind [uris], to be kept; null if there are none. */
    fun shared(context: Context, uris: List<Uri>): Shared? {
        // another app could hand over one of Luna's own private files
        val files = uris.filter { it.scheme == "content" && it.authority != "${context.packageName}.files" }.ifEmpty { return null }
        val info = files.map { u -> nameOf(context, u).let { (n, size) -> safeName(n, context.contentResolver.getType(u)) to size } }
        return Shared(info.map { it.first }, info.map { it.second }, files)
    }

    /** What «Compartir» brings, or null if there's nothing in it. */
    fun shared(context: Context, i: Intent): Shared? {
        val uris = IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java) ?: listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
        shared(context, uris)?.let { return it }
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val title = i.getStringExtra(Intent.EXTRA_SUBJECT) ?: text.lineSequence().first { it.isNotBlank() }
        return Shared(listOf(safeName(title.trim().take(60).replace(Regex("[/\\\\:*?\"<>|]"), " ").trim(), null).trimEnd('.') + ".txt"), listOf(text.toByteArray().size.toLong()), emptyList(), text)
    }
}
