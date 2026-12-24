package io.github.julssvanderhaack.luna.ui.desk

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.view.DragEvent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import io.github.julssvanderhaack.luna.R
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Mime
import io.github.julssvanderhaack.luna.fs.what
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.Opener
import io.github.julssvanderhaack.luna.ui.Outside
import io.github.julssvanderhaack.luna.ui.isFolder
import io.github.julssvanderhaack.luna.ui.path
import java.io.File
import kotlin.math.ceil

/** What Luna carries when it's dragged out of its window, to know it if it comes back or goes into another one of Luna's. [view]: where it came out of. */
private class Carried(val files: List<FileEntry>, val from: Loc, val shadow: View.DragShadowBuilder, val view: View)

/** What's going round between the windows now. Android only tells it to the one it came out of. */
private var carried: Carried? = null

/** What only Luna's windows take: folders, and what's in servers. */
private const val OURS = "application/x-luna"

/** What goes by the pointer over the other windows: the same note as [DragGhost], without saying what would happen. */
private class Shadow(view: View, private val says: String, private val look: Look) : View.DragShadowBuilder(view) {
    private val d = view.resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.fg.toArgb()
        textSize = look.text().fontSize.value * view.resources.displayMetrics.density * view.resources.configuration.fontScale
        typeface = runCatching { view.resources.getFont(R.font.ubuntu) }.getOrNull()
    }
    // beside the pointer, not under it
    private val box = RectF(14 * d, 10 * d, 34 * d + ink.measureText(says), 22 * d + ink.fontSpacing)

    override fun onProvideShadowMetrics(size: Point, touch: Point) {
        size.set(ceil(box.right + d).toInt(), ceil(box.bottom + d).toInt())
        touch.set(0, 0)
    }

    override fun onDrawShadow(canvas: Canvas) {
        val round = look.radius.value * d
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.surface.toArgb() }
        canvas.drawRoundRect(box, round, round, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d
        paint.color = look.accent.toArgb()
        canvas.drawRoundRect(box, round, round, paint)
        canvas.drawText(says, box.left + 10 * d, box.top + 6 * d - ink.ascent(), ink)
    }
}

/** Nothing: in its own window Luna draws [DragGhost]. It can't be empty, though: Android wants at least a pixel. */
private object NoShadow : View.DragShadowBuilder() {
    override fun onProvideShadowMetrics(size: Point, touch: Point) {
        size.set(1, 1)
        touch.set(0, 0)
    }

    override fun onDrawShadow(canvas: Canvas) {}
}

/**
 * Dragging files between Luna and the other windows of the desktop: what leaves this one goes on
 * as Android's own, for any app to take, and what the others bring can be left in any folder.
 */
@Composable
fun DropsFromOutside(desk: Desk) {
    val view = LocalView.current
    val l by rememberUpdatedState(look)
    DisposableEffect(view, desk) {
        desk.drag.leave = { files, from -> carryOut(view, files, from, l, others = desk.vm.luna.windows > 1) }
        val root = view.rootView
        root.setOnDragListener { _, e -> desk.onDrag(e, view) }
        onDispose {
            desk.drag.leave = null
            root.setOnDragListener(null)
        }
    }
}

/** [others]: there are more windows of Luna's, which take anything. */
private fun carryOut(view: View, files: List<FileEntry>, from: Loc, look: Look, others: Boolean): Boolean {
    // only what's on the phone and its drives can be given to other apps
    val list = if (from is Loc.Remote) emptyList() else files.filter { !it.isDir }
    if (from == Loc.Bin || from == Loc.Computer || list.isEmpty() && !others) return false
    return try {
        val uris = list.map { Opener.uri(view.context, File(it.path)) }
        val says = what((if (others) files else list).map { it.name })
        val clip = if (uris.isEmpty()) ClipData(ClipDescription(says, arrayOf(OURS)), ClipData.Item(says))
        else ClipData(ClipDescription(says, list.map { Mime.of(it.name) }.distinct().toTypedArray()), ClipData.Item(uris[0]))
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        val mine = Carried(files, from, Shadow(view, says, look), view)
        view.startDragAndDrop(clip, mine.shadow, mine, View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ or View.DRAG_FLAG_OPAQUE).also { if (it) carried = mine }
    } catch (_: RuntimeException) {
        // a file that isn't there any more, or one FileProvider can't give
        false
    }
}

private fun Desk.onDrag(e: DragEvent, view: View): Boolean {
    val mine = e.localState as? Carried ?: carried
    val at = Offset(e.x, e.y)
    when (e.action) {
        DragEvent.ACTION_DRAG_STARTED -> return mine != null || e.clipDescription?.let { d -> (0 until d.mimeTypeCount).any { !d.getMimeType(it).startsWith("text/") } || d.hasMimeType("text/uri-list") } == true
        DragEvent.ACTION_DRAG_LOCATION -> if (mine != null) {
            if (!drag.active) {
                drag.start(mine.files, mine.from, at)
                mine.view.updateDragShadow(NoShadow)
            }
            drag.move(at, copy = false, move = false)
        } else drag.guest(at)
        DragEvent.ACTION_DROP -> {
            if (mine != null) return true.also { drag.drop() }
            val to = drag.guestOver()
            drag.cancel()
            val clip = e.clipData ?: return false
            if (to == null) return false
            // what the other app gives is only readable while this window holds on to it
            (view.context.activity())?.requestDragAndDropPermissions(e)
            val s = Outside.shared(view.context, (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }) ?: return false
            vm.saveShared(s, to)
        }
        DragEvent.ACTION_DRAG_EXITED -> {
            drag.cancel()
            mine?.run { this.view.updateDragShadow(shadow) }
        }
        DragEvent.ACTION_DRAG_ENDED -> {
            drag.cancel()
            carried = null
        }
    }
    return true
}

private fun android.content.Context.activity(): Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Whether something that comes from outside can be left there. */
val Loc.takesGuests get() = isFolder && path.isNotEmpty()

/** What the ghost says while something of another app is over the window. */
fun Desk.guestSays(to: Loc?) = if (to == null) "" else tr("Copiar a «%1»", title(to))
