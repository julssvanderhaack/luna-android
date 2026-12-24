package io.github.julssvanderhaack.luna.ui.desk

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import io.github.julssvanderhaack.luna.tr
import kotlinx.coroutines.delay

/** One line of text, cut with «…» at the end. */
@Composable
fun Say(text: String, style: TextStyle, modifier: Modifier = Modifier, lines: Int = 1) =
    BasicText(text, modifier, style, overflow = TextOverflow.Ellipsis, maxLines = lines, softWrap = lines > 1)

/** Desktop Luna's panel for dialogs: the colour of the lists with a border of the accent. */
fun Modifier.panel(l: Look) = clip(RoundedCornerShape(8.dp)).background(l.surface).border(2.dp, l.accent, RoundedCornerShape(8.dp))

/** A dialog over the window: title, what's inside (which scrolls if it doesn't fit) and the buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeskDialog(
    onDismiss: () -> Unit,
    title: @Composable (() -> Unit)?,
    buttons: @Composable () -> Unit,
    width: Dp = 480.dp,
    dismissable: Boolean = true,
    content: @Composable () -> Unit,
) {
    val l = look
    Dialog(onDismiss, DialogProperties(dismissOnBackPress = dismissable, dismissOnClickOutside = dismissable, usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(if (l.p.dark) 0.5f else 0.25f) }
        // the keyboard starts in here, unless one of its fields asks for it: Esc and Tab need no click
        val home = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { home.requestFocus() } }
        val keys = Modifier.onKeyEvent { (dismissable && it.key == Key.Escape && it.type == KeyEventType.KeyDown).also { esc -> if (esc) onDismiss() } }.focusRequester(home).focusable()
        Column(keys.padding(15.dp).widthIn(max = width * (l.s / Look.LETTER).coerceIn(0.8f, 2f)).panel(l).padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 22.dp)) {
            if (title != null) CompositionLocalProvider(LocalTextStyle provides l.text(1.15f, bold = true), LocalContentColor provides l.fg) {
                Box(Modifier.padding(bottom = 14.dp)) { title() }
            }
            CompositionLocalProvider(LocalTextStyle provides l.text(), LocalContentColor provides l.fg) {
                Box(Modifier.weight(1f, fill = false).fillMaxWidth()) { content() }
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { buttons() }
        }
    }
}

/** A button with a border: the accent's is the main one. */
@Composable
fun OutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, danger: Boolean = false, enabled: Boolean = true) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    val main = if (danger) l.p.red else if (primary) l.p.accent else l.p.muted
    val ink = if (danger) l.p.red else if (primary) l.p.accent else l.p.foreground
    fun faint(c: io.github.julssvanderhaack.luna.theme.Rgb) = if (enabled) l.mix(c, c, 0.0) else l.mix(l.p.background, c, 0.55)
    Box(
        modifier.defaultMinSize(minWidth = 110.dp).height(l.bh).clip(l.shape)
            .background(if (enabled && hot) l.mix(l.p.background, main, 0.25) else Color.Transparent)
            .border(BorderStroke(1.5.dp, faint(main)), l.shape)
            .clickable(taps, null, enabled, role = Role.Button, onClick = onClick)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier).padding(horizontal = 17.dp),
        contentAlignment = Alignment.Center,
    ) { Say(text, l.text(color = faint(if (enabled) ink else l.p.foregroundDim), bold = true)) }
}

/** A filled button; [on], in the accent; [tight], its width comes from outside and the text can take all of it. */
@Composable
fun FillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, tight: Boolean = false) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    val down by taps.collectIsPressedAsState()
    Box(
        modifier.height(l.bh).clip(l.shape).background(if (on) l.accent else if (down) l.border else if (hot && enabled) l.hoverButton else l.raised)
            .clickable(taps, null, enabled, role = Role.Button, onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = if (tight) 4.dp else 15.dp),
        contentAlignment = Alignment.Center,
    ) { Say(text, l.text(color = if (on) l.onAccent else if (enabled) l.fg else l.muted, bold = on)) }
}

/** An icon with nothing around it until the pointer is over it; [on], in the accent. */
@Composable
fun FlatButton(icon: Line, says: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 28.dp, on: Boolean = false, side: Dp = minOf(size * 0.62f, look.em(1.4f)), color: Color? = null) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Hint(says) {
        Box(
            modifier.size(size).clip(l.shape).background(if (on || hot) l.raised else Color.Transparent).clickable(taps, null, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) { LineIcon(icon, side, if (on) l.accent else if (hot) l.fg else color ?: l.muted) }
    }
}

/** Told when a field gets the keyboard and when it loses it: meanwhile, letters are for it. */
val LocalWriting = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** A text box: the border takes the accent's colour while it has the keyboard. */
@Composable
fun DeskField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    error: Boolean = false,
    secret: Boolean = false,
    lines: Int = 1,
    mono: Boolean = false,
    enabled: Boolean = true,
    tall: Dp = look.bh,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    trailing: @Composable (BoxScope.() -> Unit)? = null,
) {
    val l = look
    // told straight away, not when it's drawn again: whoever gives the keyboard back to the files has to know
    var focused by remember { mutableStateOf(false) }
    val writing = LocalWriting.current
    fun focus(on: Boolean) {
        if (on == focused) return
        focused = on
        writing(on)
    }
    DisposableEffect(Unit) { onDispose { focus(false) } }
    val style = if (mono) l.mono(1f, if (enabled) l.fg else l.muted) else l.text(color = if (enabled) l.fg else l.muted)
    BasicTextField(
        value, onValueChange, modifier.onFocusChanged { focus(it.isFocused) }.defaultMinSize(minWidth = 80.dp), enabled = enabled, textStyle = style, singleLine = lines == 1, minLines = lines, maxLines = lines,
        keyboardOptions = keyboard, keyboardActions = actions, cursorBrush = SolidColor(l.accent),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { inner ->
            Row(
                Modifier.then(if (lines == 1) Modifier.height(tall) else Modifier).clip(l.shape).background(l.surface)
                    .border(if (focused) 1.5.dp else 1.dp, if (error) l.red else if (focused) l.accent else l.border, l.shape)
                    .padding(horizontal = 10.dp, vertical = if (lines == 1) 0.dp else 8.dp),
                verticalAlignment = if (lines == 1) Alignment.CenterVertically else Alignment.Top,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.text.isEmpty() && hint != null) Say(hint, style.copy(color = l.muted), lines = lines)
                    inner()
                }
                if (trailing != null) Box(content = trailing)
            }
        },
    )
}

/** Keeps the cursor for whoever only cares about the text. */
@Composable
fun DeskField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    error: Boolean = false,
    secret: Boolean = false,
    lines: Int = 1,
    mono: Boolean = false,
    enabled: Boolean = true,
    tall: Dp = look.bh,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    trailing: @Composable (BoxScope.() -> Unit)? = null,
) {
    var state by remember { mutableStateOf(TextFieldValue(value)) }
    val shown = if (state.text == value) state else state.copy(text = value)
    DeskField(shown, { state = it; if (it.text != value) onValueChange(it.text) }, modifier, hint, error, secret, lines, mono, enabled, tall, keyboard, actions, trailing)
}

/** The box of a tick, filled with the accent when it's on. */
@Composable
fun Tick(on: Boolean, modifier: Modifier = Modifier, hot: Boolean = false, half: Boolean = false) {
    val l = look
    Canvas(modifier.size(l.em(1.15f)).clip(l.small).background(if (on) l.accent else l.surface).then(if (on) Modifier else Modifier.border(1.dp, if (hot) l.muted else l.border, l.small))) {
        val w = size.width
        val h = size.height
        if (half) drawRect(l.accent, Offset(w * 0.25f, h * 0.25f), size * 0.5f)
        else if (on) drawPath(
            Path().apply {
                moveTo(w * 0.22f, h * 0.5f)
                lineTo(w * 0.42f, h * 0.74f)
                lineTo(w * 0.8f, h * 0.26f)
            },
            l.onAccent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** A tick with its text, which goes on in another line if it has to; and what it's for, underneath. */
@Composable
fun DeskCheck(text: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, more: String? = null, enabled: Boolean = true) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Row(
        modifier.clickable(taps, null, enabled, role = Role.Checkbox) { onChange(!on) }.pointerHoverIcon(PointerIcon.Hand).heightIn(min = l.bh).padding(vertical = 5.dp),
        verticalAlignment = if (more == null) Alignment.CenterVertically else Alignment.Top,
    ) {
        Tick(on, Modifier.padding(top = if (more == null) 0.dp else 2.dp), hot && enabled)
        Column(Modifier.padding(start = 8.dp)) {
            Say(text, l.text(color = if (enabled) l.fg else l.muted), lines = 4)
            if (more != null) Say(more, l.text(0.92f, l.muted), Modifier.padding(top = 2.dp), lines = 4)
        }
    }
}

/** One of a few: a round one, for long lists; short ones use [Choice]. */
@Composable
fun DeskRadio(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Row(modifier.clickable(taps, null, role = Role.RadioButton, onClick = onClick).pointerHoverIcon(PointerIcon.Hand).height(l.em(2.2f)), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(l.em(1.15f))) {
            val r = size.minDimension / 2
            drawCircle(if (on) l.accent else if (hot) l.muted else l.border, r - 1.dp.toPx(), style = Stroke((if (on) 1.6f else 1f).dp.toPx()))
            if (on) drawCircle(l.accent, r * 0.5f)
        }
        Say(text, l.text(), Modifier.padding(start = 8.dp))
    }
}

/** A few options side by side, the chosen one in the accent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(options: List<Pair<T, String>>, value: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, text) -> FillButton(text, { if (v != value) onPick(v) }, on = v == value) }
    }
}

/** Less, the value and more; and back to how it comes. */
@Composable
fun Stepper(value: String, onStep: (Int) -> Unit, modifier: Modifier = Modifier, isDefault: Boolean = true, onReset: (() -> Unit)? = null) {
    val l = look
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        for (d in listOf(-1, 1)) {
            if (d == 1) Box(Modifier.width(110.dp), contentAlignment = Alignment.Center) { Say(value, l.text(bold = true)) }
            val taps = remember { MutableInteractionSource() }
            val hot by taps.collectIsHoveredAsState()
            Box(
                Modifier.size(l.bh).clip(l.shape).background(if (hot) l.raised else Color.Transparent).border(1.3.dp, l.accent, l.shape)
                    .clickable(taps, null, role = Role.Button) { onStep(d) }.pointerHoverIcon(PointerIcon.Hand),
                contentAlignment = Alignment.Center,
            ) { LineIcon(if (d < 0) Line.MINUS else Line.PLUS, l.em(0.8f), l.fg) }
        }
        if (onReset != null) {
            Spacer(Modifier.width(18.dp))
            Say(
                tr("Por defecto"), l.text(color = if (isDefault) l.muted else l.fg),
                Modifier.then(if (isDefault) Modifier else Modifier.clickable(onClick = onReset).pointerHoverIcon(PointerIcon.Hand)).padding(4.dp),
            )
        }
    }
}

/** Text in the accent that takes you somewhere. */
@Composable
fun DeskLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Say(
        text, l.text(color = if (hot) l.fg else l.accent).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
        modifier.clickable(taps, null, onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
    )
}

/** A thin line across. */
@Composable
fun Rule(modifier: Modifier = Modifier, color: Color = look.border) = Box(modifier.fillMaxWidth().height(1.dp).background(color))

@Composable
fun UpRule(modifier: Modifier = Modifier, color: Color = look.border) = Box(modifier.fillMaxHeight().width(1.dp).background(color))

/**
 * The screens the phone opens one over another (Ajustes, Temas, a server…), as the desktop
 * shows them: a panel over the darkened window, with its title and a × in the corner.
 */
@Composable
fun DeskPanel(title: String, onClose: () -> Unit, subtitle: String? = null, actions: @Composable () -> Unit = {}, content: @Composable BoxScope.() -> Unit) {
    val l = look
    Column(Modifier.panel(l).padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 22.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Say(title, l.text(1.15f, bold = true))
                if (subtitle != null) Say(subtitle, l.text(0.92f, l.muted), Modifier.padding(top = 2.dp))
            }
            CompositionLocalProvider(LocalContentColor provides l.muted) { actions() }
            FlatButton(Line.CLOSE, tr("Cerrar"), onClose, Modifier.padding(start = 8.dp), size = (l.bh * 0.8f))
        }
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
    }
}

/** How far something has got; without [fraction], a piece that goes across again and again. */
@Composable
fun DeskProgress(fraction: Float?, modifier: Modifier = Modifier) {
    val l = look
    val round = CornerRadius(3f * LocalDensity.current.density)
    val t = if (fraction == null) rememberInfiniteTransition(label = "sin fin").animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "sin fin") else null
    Canvas(modifier.fillMaxWidth().height(6.dp * l.k)) {
        drawRoundRect(l.raised, cornerRadius = round)
        val (from, wide) = if (t == null) 0f to fraction!!.coerceIn(0f, 1f) else (1.3f * t.value - 0.3f).let { maxOf(it, 0f) to minOf(it + 0.3f, 1f) - maxOf(it, 0f) }
        if (wide > 0f) drawRoundRect(l.accent, Offset(size.width * from, 0f), Size(size.width * wide, size.height), round)
    }
}

/** Something long inside a dialog. */
@Composable
fun ScrollBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = rememberScrollState()
    Box(modifier) {
        Box(Modifier.verticalScroll(state).padding(end = 10.dp)) { content() }
        // as tall as what's inside, without making it any taller
        Box(Modifier.matchParentSize()) { ScrollBar(state, Modifier.align(Alignment.CenterEnd)) }
    }
}

/** Text that turns up a moment after the pointer stops over something. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (LocalLook.current == null) return Box(modifier) { content() }
    val taps = remember { MutableInteractionSource() }
    var show by remember { mutableStateOf(false) }
    val hot by taps.collectIsHoveredAsState()
    LaunchedEffect(hot, text) {
        show = false
        if (hot && text.isNotEmpty()) {
            delay(600)
            show = true
        }
    }
    Box(modifier.hoverOn(taps)) {
        content()
        if (show) HintBubble(text)
    }
}
