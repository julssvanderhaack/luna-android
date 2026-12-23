package io.github.julssvanderhaack.luna.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import java.io.File

/**
 * Files going to other apps, and coming from them, with copy and paste. What's copied in Luna to
 * be pasted in Luna goes in [Clip] instead, which knows about folders, servers and cutting.
 */
object Clipboard {
    private const val OWN = "Luna"
    /** With more than these, other apps choke. */
    private const val MOST = 100

    private fun manager(context: Context) = context.getSystemService(ClipboardManager::class.java)

    /** [files], so they can be pasted in an email or a document. */
    fun put(context: Context, files: List<File>) {
        if (files.isEmpty() || files.size > MOST) return
        runCatching {
            val resolver = context.contentResolver
            val clip = ClipData.newUri(resolver, OWN, Opener.uri(context, files[0]))
            files.drop(1).forEach { clip.addItem(resolver, ClipData.Item(Opener.uri(context, it))) }
            manager(context).setPrimaryClip(clip)
        }
    }

    /** Another app has copied files or a picture after [since]. Only asks what kind of thing there is: reading it makes Android say so. */
    fun hasFiles(context: Context, since: Long): Boolean = runCatching {
        val d = manager(context).primaryClipDescription ?: return false
        d.timestamp > since && d.label != OWN && (0 until d.mimeTypeCount).any { isFile(d.getMimeType(it)) }
    }.getOrDefault(false)

    private fun isFile(mime: String) = mime == ClipDescription.MIMETYPE_TEXT_URILIST || !mime.startsWith("text/")

    /** What another app has copied, to be kept; null if there are no files in it after all. */
    fun files(context: Context): Shared? = runCatching {
        val clip = manager(context).primaryClip ?: return null
        Outside.shared(context, (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri })
    }.getOrNull()
}
