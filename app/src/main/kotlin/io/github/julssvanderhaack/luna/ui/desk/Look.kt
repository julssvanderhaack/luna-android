package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.julssvanderhaack.luna.R
import io.github.julssvanderhaack.luna.fs.Tag
import io.github.julssvanderhaack.luna.theme.ResolvedPalette
import io.github.julssvanderhaack.luna.theme.Rgb
import io.github.julssvanderhaack.luna.theme.compose
import kotlin.math.roundToInt

/** Desktop Luna's own letters: Ubuntu for the interface and JetBrains Mono for text files and paths. */
val Ubuntu = FontFamily(Font(R.font.ubuntu), Font(R.font.ubuntu_bold, FontWeight.Bold))
val JetBrainsMono = FontFamily(Font(R.font.jetbrains_mono))

/** JetBrains Mono draws «->» or «!=» as one; in a password, a hash or a shortcut every letter has to be seen. */
const val PLAIN_LETTERS = "\"calt\" 0, \"liga\" 0"

/** The same, in JetBrains Mono. */
fun TextStyle.mono() = copy(fontFamily = JetBrainsMono, fontFeatureSettings = PLAIN_LETTERS)

/**
 * The measures and colours of desktop Luna (its theme.rs and widgets.rs). Everything grows
 * with the letter, [s], which is 14 as it comes; a dp here is a point there, and on a DeX
 * screen, a pixel.
 */
@Immutable
class Look(val p: ResolvedPalette, val s: Float, private val fontScale: Float = 1f) {
    /** The bars, the rail and the side panel. */
    val window = p.backgroundDark.compose()

    /** The lists, the menus and the dialogs. */
    val surface = p.background.compose()

    /** What stands out of them: the row under the pointer, buttons. */
    val raised = p.backgroundLight.compose()
    val border = p.muted.compose()
    val fg = p.foreground.compose()
    val muted = p.foregroundDim.compose()
    val accent = p.accent.compose()
    val onAccent = p.onAccent.compose()
    val red = p.red.compose()
    val green = p.green.compose()
    val yellow = p.yellow.compose()
    val orange = p.orange.compose()
    val cyan = p.cyan.compose()
    val magenta = p.magenta.compose()
    val blue = p.blue.compose()

    fun mix(a: Rgb, b: Rgb, t: Double): Color = a.mix(b, t).compose()

    /** The row under the pointer in a list, and in the side panel. */
    val hoverRow = mix(p.background, p.backgroundLight, 0.5)
    val hoverPanel = mix(p.backgroundDark, p.backgroundLight, 0.6)
    val hoverButton = mix(p.backgroundLight, p.muted, 0.6)

    /** [k] letters. */
    fun em(k: Float): Dp = (s * k).roundToInt().dp

    /** Buttons and fields. */
    val bh = em(2.5f)
    val radius = 6.dp
    val shape = RoundedCornerShape(radius)

    /** The one of small things: ticks, thumbnails. */
    val small = RoundedCornerShape(3.6.dp)

    private fun size(k: Float) = ((s * k * 2).roundToInt() / 2f / fontScale).sp
    private val centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

    fun text(k: Float = 1f, color: Color = fg, bold: Boolean = false) = TextStyle(
        color = color, fontSize = size(k), fontFamily = Ubuntu, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = size(k * 1.18f), lineHeightStyle = centred,
    )

    fun mono(k: Float = 0.93f, color: Color = fg) = TextStyle(color = color, fontSize = size(k), fontFamily = JetBrainsMono, fontFeatureSettings = PLAIN_LETTERS, lineHeight = size(k * 1.4f), lineHeightStyle = centred)

    fun tag(t: Tag): Color = p.tag(t)

    companion object {
        const val LETTER = 14
    }
}

/** The colour of a label, from the theme. */
fun ResolvedPalette.tag(t: Tag): Color = when (t) {
    Tag.RED -> red
    Tag.ORANGE -> orange
    Tag.YELLOW -> yellow
    Tag.GREEN -> green
    Tag.BLUE -> blue
    Tag.PURPLE -> magenta
    Tag.GRAY -> foregroundDim
}.compose()

/** Set while Luna wears its desktop interface; null on the phone. */
val LocalLook = staticCompositionLocalOf<Look?> { null }

/** The look of the desktop interface, for what's only drawn in it. */
val look: Look
    @Composable get() = LocalLook.current ?: error("Fuera del modo escritorio")

fun Modifier.fill(c: Color, l: Look) = background(c, l.shape)
