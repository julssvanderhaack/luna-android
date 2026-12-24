package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.FileClass
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.fs.Peek
import io.github.julssvanderhaack.luna.fs.extLabel
import io.github.julssvanderhaack.luna.theme.ResolvedPalette
import io.github.julssvanderhaack.luna.theme.Rgb
import io.github.julssvanderhaack.luna.theme.compose
import io.github.julssvanderhaack.luna.theme.contrast
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.formatShort
import io.github.julssvanderhaack.luna.ui.formatSize
import io.github.julssvanderhaack.luna.ui.plural
import io.github.julssvanderhaack.luna.ui.rememberThumb
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * «Tarjetas», desktop Luna's other icon view (its tiles.rs): a folder that's just that, pictures
 * whole, the first lines of the texts and, for the rest, the drawing of its kind with its
 * extension. Under the name, what it takes up and when it's from.
 */

/** What a card measures, in dp. */
class CardSize(
    /** Its cell. */
    val w: Float,
    val h: Float,
    /** The box of the drawing. */
    val artW: Float,
    val artH: Float,
    /** Under the name goes only the size: with small icons, the date would keep them apart. */
    val short: Boolean,
    /** What the line under the name usually takes up. */
    val detail: Float,
) {
    companion object {
        /** With icons of [px]. [letter] is the names' and [line] how tall a line of them is; [small] and [digit], a line and a number of what goes under them. */
        fun of(px: Float, letter: Float, line: Float, small: Float, digit: Float): CardSize {
            val art = (px * 4 / 3).roundToInt().toFloat()
            // the smaller the icons, the closer they are; with a big letter, the small ones grow too
            val short = px < 64
            val detail = digit * if (short) 12 else 19
            val w = if (short) ((art * 1.15f + 30) * maxOf(1f, letter / Look.LETTER)).roundToInt().toFloat() else maxOf((art * 1.4f).roundToInt() + 8f, ceil(detail + 20))
            val below = (12 + px / 7).roundToInt().coerceAtMost(26)
            return CardSize(w, TOP + px + GAP + 2 * line + 2 + small + below, art, px, short, detail)
        }

        /** Over the drawing, and between it and the name. */
        const val TOP = 10f
        const val GAP = 9f
    }
}

/** How round the corners are of something whose shorter side is [side] pixels. */
private fun Density.round(l: Look, side: Float) = minOf((l.radius + 2.dp).toPx(), side * 0.12f)

/**
 * A picture of [w] by [h] in a box of [boxW] by [boxH]: whole or, with [crop], filling it; but
 * never more than twice its size, which would be a blur. How big what's seen of it is.
 */
internal fun fit(boxW: Float, boxH: Float, w: Float, h: Float, crop: Boolean): Size {
    val kx = boxW / maxOf(w, 1f)
    val ky = boxH / maxOf(h, 1f)
    val k = minOf(if (crop) maxOf(kx, ky) else minOf(kx, ky), 2f)
    return Size(minOf(w * k, boxW), minOf(h * k, boxH))
}

/** A folder that stands out from the background without shouting: the colour of buttons or, if that's hard to see, just enough lighter (darker, on light themes). */
internal fun folderFill(p: ResolvedPalette): Rgb {
    val bg = p.background
    val base = if (abs(p.backgroundLight.luminance() - bg.luminance()) > 0.004) p.backgroundLight else bg.mix(p.foreground, 0.08)
    val far = if (bg.luminance() > 0.179) Rgb.BLACK else Rgb.WHITE
    return (0..255).asSequence().map { base.mix(far, it / 255.0) }.firstOrNull { contrast(it, bg) >= 1.4 } ?: far
}

/** The colour of each class. */
private fun ResolvedPalette.of(c: FileClass): Rgb = when (c) {
    FileClass.PACKAGE, FileClass.DISK -> yellow
    FileClass.ARCHIVE, FileClass.PRESENTATION, FileClass.DATABASE -> orange
    FileClass.SPREADSHEET -> green
    FileClass.DOCUMENT -> blue
    FileClass.CODE -> cyan
    FileClass.IMAGE, FileClass.MUSIC -> magenta
    FileClass.VIDEO, FileClass.PROGRAM -> red
    FileClass.FOLDER, FileClass.FONT, FileClass.OTHER -> foregroundDim
}

/** The first lines of [e], if it's a text of the phone's: nothing until they've been read. */
@Composable
private fun rememberPeek(e: FileEntry, local: Boolean): String {
    val text by produceState(Peek.cached(e).orEmpty(), e.path, e.modified, e.size, local) { value = if (local && FileClass.mayBeText(e)) Peek.load(e) else "" }
    return text
}

/** How many things a folder of the phone or a pendrive has. */
@Composable
fun rememberCount(e: FileEntry, local: Boolean, hidden: Boolean): Int? {
    val n by produceState<Int?>(null, e.path, e.modified, local, hidden) {
        value = if (!local || !e.isDir) null else withContext(Dispatchers.IO) { File(e.path).list()?.let { all -> if (hidden) all.size else all.count { !it.startsWith('.') } } }
    }
    return n
}

/** What goes under the name: how many things a folder has ([count]), or how big a file is and when it's from ([short]: only how big). */
fun cardDetail(e: FileEntry, count: Int?, short: Boolean): String = when {
    e.isDir -> count?.let { if (it == 0) tr("Vacía") else plural(it, "elemento", "elementos") }.orEmpty()
    short || e.modified <= 0 -> formatSize(e.size)
    else -> "${formatSize(e.size)} · ${formatShort(e.modified)}"
}

/** How a card is: [picked], under the pointer, or greyed out. */
class CardState(val picked: Boolean, val hot: Boolean, val dim: Boolean)

/**
 * The drawing of [e], which fills its box. [drive]: it's one, and its icon; [place]: it's a folder
 * with a name of its own, and what goes on it; [tag]: the colour of its label.
 */
@Composable
fun CardArt(e: FileEntry, z: CardSize, st: CardState, local: Boolean, drive: Line? = null, place: Line? = null, tag: Color? = null) {
    val l = look
    val p = l.p
    val density = LocalDensity.current
    // mixed with the background, and not see-through
    fun ink(c: Rgb, a: Float) = p.background.mix(c, (if (st.dim) a * 0.55f else a).toDouble()).compose()
    if (e.isDir && drive == null) {
        val plain = remember(p) { folderFill(p) }
        val fill = if (st.picked) plain.mix(p.accent, 0.3) else if (st.hot) plain.mix(p.foreground, 0.06) else plain
        return Canvas(Modifier.fillMaxSize()) {
            val w = minOf(size.width, size.height / 0.74f)
            val r = Rect(size.center - Offset(w / 2, w * 0.37f), Size(w, w * 0.74f)).deflate(1.dp.toPx())
            val shape = folder(r, round(l, w * 0.5f))
            drawPath(shape, ink(fill, 1f))
            if (st.picked) drawPath(shape, ink(p.accent, 1f), style = Stroke(1.5.dp.toPx()))
            // in the middle of the body, which starts under the tab
            if (place != null) line(place, r.center + Offset(0f, r.height * 0.0375f), w * 0.34f, ink(fill.mix(p.foreground, 0.6), 1f))
            dot(r, tag, l.surface)
        }
    }
    val video = e.kind == Kind.VIDEO
    // enough of it to fill the box: films are wide
    val thumb = if (e.isDir) null else rememberThumb(e, with(density) { (z.artH * if (video) 16 / 9f else 1f).dp.roundToPx() }, local)
    if (thumb != null) return Picture(thumb, z, st, video, tag)
    // everything else, in a square
    val lines = if (drive == null) rememberPeek(e, local) else ""
    val kind = remember(e) { FileClass.of(e) }
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val page = remember(lines, z.artH, density, p) { if (lines.isEmpty()) null else page(lines, z, density, measurer, ink(p.foreground, 0.82f)) }
    Canvas(Modifier.fillMaxSize()) {
        val side = minOf(size.height * SHEET, size.width)
        val r = Rect(size.center - Offset(side / 2, side / 2), Size(side, side))
        val round = CornerRadius(round(l, side))
        val (fill, edge, width) = when {
            st.picked -> Triple(ink(p.accent, 0.3f), ink(p.accent, 1f), 2.dp.toPx())
            st.hot -> Triple(ink(p.foreground, 0.11f), ink(p.foreground, 0.25f), 1.dp.toPx())
            else -> Triple(ink(p.foreground, 0.06f), ink(p.foreground, 0.145f), 1.dp.toPx())
        }
        drawRoundRect(fill, r.topLeft, r.size, round)
        drawRoundRect(edge, r.topLeft + Offset(width / 2, width / 2), Size(side - width, side - width), round, style = Stroke(width))
        if (page != null) {
            val pad = side * PAD
            clipRect(r.left + pad, r.top + pad, r.right - pad * 0.6f, r.bottom - pad) { drawText(page, topLeft = r.topLeft + Offset(pad, pad)) }
            return@Canvas dot(r, tag, l.surface)
        }
        val big = side >= 44.dp.toPx()
        val color = ink(if (drive != null) p.accent else p.of(kind), 1f)
        line(drive ?: Line.of(kind), r.center - Offset(0f, if (big) side * 0.03f else 0f), maxOf(side * 0.4f, 10.dp.toPx()), color)
        val ext = if (big && drive == null) extLabel(e.name) else null
        if (ext != null) {
            val t = measurer.measure(ext, TextStyle(l.surface, maxOf(side * 0.105f, 7.dp.toPx()).toSp(), FontWeight.Bold, fontFamily = Ubuntu), maxLines = 1, softWrap = false)
            val box = Size(t.size.width + (t.size.height + 2.dp.toPx()) * 0.7f, t.size.height + 2.dp.toPx())
            val at = Offset(r.left + 1.dp.toPx(), r.bottom - box.height - side * 0.09f)
            drawRoundRect(color, at, box, CornerRadius(2.dp.toPx()))
            drawText(t, topLeft = at + Offset((box.width - t.size.width) / 2, (box.height - t.size.height) / 2))
        }
        dot(r, tag, l.surface)
    }
}

/** How much of its box a sheet or a film takes, and the margin of what's written in a sheet. */
private const val SHEET = 0.94f
private const val PAD = 0.08f

/** The first lines, the ones that fit whole. */
private fun page(lines: String, z: CardSize, density: Density, measurer: TextMeasurer, color: Color): TextLayoutResult = with(density) {
    val side = minOf(z.artH * SHEET, z.artW)
    val font = maxOf(side / 13.5f, 4f)
    val style = TextStyle(color, font.dp.toSp(), fontFamily = JetBrainsMono, fontFeatureSettings = PLAIN_LETTERS, lineHeight = (font * 1.32f).dp.toSp())
    val n = ((side * (1 - 2 * PAD) + 1) / (font * 1.32f)).toInt().coerceAtLeast(1)
    measurer.measure(lines.lineSequence().take(n).joinToString("\n"), style, softWrap = false, maxLines = n)
}

/** A thumbnail: whole or, if it's of a film, filling the box and with a badge on it. */
@Composable
private fun Picture(image: ImageBitmap, z: CardSize, st: CardState, video: Boolean, tag: Color?) {
    val l = look
    val density = LocalDensity.current
    val seen = with(density) { fit(z.artW.dp.toPx(), (z.artH * if (video) SHEET else 1f).dp.toPx(), image.width.toFloat(), image.height.toFloat(), video) }
    val (w, h) = with(density) { seen.width.toDp() to seen.height.toDp() }
    val shape = RoundedCornerShape(with(density) { round(l, minOf(seen.width, seen.height)) })
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(
            image, null,
            Modifier.size(w, h).drawWithContent {
                drawContent()
                if (video) {
                    val s = maxOf(size.height * 0.33f, 14.dp.toPx())
                    drawRoundRect(l.surface.copy(alpha = 0.72f), size.center - Offset(s / 2, s / 2), Size(s, s), CornerRadius(round(l, s)))
                    line(Line.PLAY, size.center, maxOf(s * 0.56f, 8.dp.toPx()), if (st.dim) l.mix(l.p.background, l.p.foreground, 0.55) else l.fg)
                }
                dot(Rect(Offset.Zero, size), tag, l.surface)
            }.clip(shape).then(
                if (st.picked) Modifier.border(2.5.dp, l.accent, shape) else if (st.hot) Modifier.border(1.dp, l.fg.copy(alpha = 0.35f), shape) else Modifier,
            ),
            contentScale = ContentScale.Crop, alpha = if (st.dim) 0.55f else 1f,
        )
    }
}

/** A folder: a tab that comes down slantwise to the body. */
private fun folder(r: Rect, round: Float): Path {
    val tab = Size(r.width * 0.34f, r.height * 0.075f)
    val k = minOf(round, tab.height, r.width / 6)
    val body = r.top + tab.height
    return Path().apply {
        // a quarter of a turn around that point
        fun turn(x: Float, y: Float, from: Float) = arcTo(Rect(x - k, y - k, x + k, y + k), from, 90f, false)
        turn(r.left + k, r.bottom - k, 90f)
        turn(r.left + k, r.top + k, 180f)
        lineTo(r.left + tab.width, r.top)
        lineTo(r.left + tab.width + r.height * 0.0825f, body)
        turn(r.right - k, body + k, 270f)
        turn(r.right - k, r.bottom - k, 0f)
        close()
    }
}

/** The dot of a label, in the top right corner of [r], which it takes a [share] of. */
fun DrawScope.dot(r: Rect, color: Color?, around: Color, share: Float = 0.16f) {
    if (color == null) return
    val d = (r.height * share).coerceIn(8.dp.toPx(), 16.dp.toPx())
    val c = r.topRight + Offset(-d * 0.35f, d * 0.35f)
    drawCircle(color, d / 2, c)
    drawCircle(around, d / 2, c, style = Stroke(maxOf(d * 0.16f, 1.5.dp.toPx())))
}
