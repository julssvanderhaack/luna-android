package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/** [s] with «…» in the middle, as much of it as [fits]: the end of a file's name says a lot. */
fun elideMiddle(s: String, fits: (String) -> Boolean): String {
    if (fits(s)) return s
    fun cut(n: Int): String {
        val a = n / 2
        return s.take(a) + "…" + s.takeLast(n - a)
    }
    var lo = 0
    var hi = s.length - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (fits(cut(mid))) lo = mid else hi = mid - 1
    }
    return cut(lo)
}

private fun TextMeasurer.width(s: String, style: TextStyle) = measure(s, style, maxLines = 1, softWrap = false).size.width

/** A name in one line, cut in the middle if it's too long. */
@Composable
fun NameLine(name: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    // the colour changes with the pointer; measuring doesn't have to
    val plain = style.copy(color = Color.Unspecified)
    val whole = remember(name, plain) { measurer.measure(name, plain, maxLines = 1, softWrap = false) }
    val shown = remember(name, plain) { arrayOf<TextLayoutResult?>(null) }
    val at = remember(name, plain) { intArrayOf(-1) }
    Layout(
        modifier.semantics { text = AnnotatedString(name) }.drawBehind { shown[0]?.let { drawText(it, style.color) } },
        measurePolicy = { _, c ->
            if (at[0] != c.maxWidth) {
                at[0] = c.maxWidth
                shown[0] = if (whole.size.width <= c.maxWidth) whole
                else measurer.measure(elideMiddle(name) { measurer.width(it, plain) <= c.maxWidth }, plain, maxLines = 1, softWrap = false)
            }
            val t = shown[0]!!
            layout(t.size.width.coerceIn(c.minWidth, maxOf(c.minWidth, c.maxWidth)), t.size.height.coerceIn(c.minHeight, maxOf(c.minHeight, c.maxHeight))) {}
        },
    )
}

/** The name with places to go on to another line in the words that don't [fits] in one: better between «canción.» and «mp3» than in the middle of a syllable. */
internal fun breakable(name: String, fits: (String) -> Boolean) = WORD.replace(name) { m -> if (fits(m.value)) m.value else m.value.replace(AFTER_SIGN, "$0\u200B") }

// a space and a hyphen are already places to do it
private val WORD = Regex("""[^\s-]+-?""")
private val AFTER_SIGN = Regex("""(?<=.)[._,;)\]\}+=@](?=[\p{L}\p{N}])""")

/** A name under its icon: centred, in up to three lines, with the last one cut in the middle; [end]: in its end, as in the cards. */
@Composable
fun NameBelow(name: String, style: TextStyle, width: Dp, lines: Int = 3, end: Boolean = false) {
    val measurer = rememberTextMeasurer(cacheSize = 8)
    val density = LocalDensity.current
    val plain = style.copy(color = Color.Unspecified, textAlign = TextAlign.Center)
    val shown = remember(name, plain, width, lines, end) {
        val px = with(density) { width.roundToPx() }
        fun lay(s: String) = measurer.measure(s, plain, if (end) TextOverflow.Ellipsis else TextOverflow.Clip, maxLines = lines, constraints = Constraints(maxWidth = px))
        val plainly = lay(name)
        val whole = if (plainly.lineCount == 1 && !plainly.hasVisualOverflow) name else breakable(name) { measurer.width(it, plain) <= px }
        val first = if (whole == name) plainly else lay(whole)
        if (end || !first.hasVisualOverflow) first else {
            val from = first.getLineStart(lines - 1)
            val head = (0 until lines - 1).joinToString("") { whole.substring(first.getLineStart(it), first.getLineEnd(it)).trimEnd() + "\n" }
            lay(head + elideMiddle(whole.substring(from).trimStart()) { measurer.width(it, plain) <= px })
        }
    }
    // only as wide as the longest line, so the background hugs it
    val left = (0 until shown.lineCount).minOf { shown.getLineLeft(it) }
    val right = (0 until shown.lineCount).maxOf { shown.getLineRight(it) }
    Canvas(Modifier.semantics { text = AnnotatedString(name) }.size(with(density) { (right - left).toDp() }, with(density) { shown.size.height.toDp() })) {
        drawText(shown, style.color, Offset(-left, 0f))
    }
}
