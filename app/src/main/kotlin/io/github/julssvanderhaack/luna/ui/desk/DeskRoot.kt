package io.github.julssvanderhaack.luna.ui.desk

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.TrashItem
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.theme.LocalPalette
import io.github.julssvanderhaack.luna.theme.ResolvedPalette
import io.github.julssvanderhaack.luna.theme.Rgb
import io.github.julssvanderhaack.luna.ui.FileActionsHost
import io.github.julssvanderhaack.luna.ui.Interruptions
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.MainViewModel
import io.github.julssvanderhaack.luna.ui.PurgeDialog
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.RouteScreen
import kotlinx.coroutines.launch

/** Desktop Luna's window, for when the phone is on a big screen. */
@Composable
fun DeskRoot(vm: MainViewModel, settings: AppSettings, snack: SnackbarHostState) {
    val context = LocalContext.current
    val desk = remember(vm) { Desk(vm, context) }
    val theme = LocalPalette.current
    val scheme = MaterialTheme.colorScheme
    val palette = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) remember(scheme, theme) { scheme.asPalette(theme) } else theme
    val scale = LocalDensity.current.fontScale
    val look = remember(palette, settings.desk.font, scale) { Look(palette, settings.desk.font.toFloat(), scale) }
    CompositionLocalProvider(
        LocalLook provides look, LocalDesk provides desk, LocalMenus provides desk.menus, LocalMinimumInteractiveComponentSize provides 0.dp,
        LocalWriting provides { on -> desk.typing = maxOf(0, desk.typing + if (on) 1 else -1) },
    ) {
        val small = RoundedCornerShape(look.radius)
        MaterialTheme(remember(scheme, look) { scheme.forDesk(look) }, Shapes(small, small, small, small, small), remember(look) { look.typography() }) { Window(desk, settings, snack) }
    }
}

/** Material's letters, for the pieces that are the same on the phone: Ubuntu in desktop Luna's sizes. */
private fun Look.typography(): Typography {
    val body = text(1f, Color.Unspecified)
    val small = text(0.92f, Color.Unspecified)
    val bold = text(1f, Color.Unspecified, bold = true)
    return Typography(
        displayLarge = text(2f, Color.Unspecified, true), displayMedium = text(1.8f, Color.Unspecified, true), displaySmall = text(1.6f, Color.Unspecified, true),
        headlineLarge = text(1.6f, Color.Unspecified, true), headlineMedium = text(1.5f, Color.Unspecified, true), headlineSmall = text(1.5f, Color.Unspecified, true),
        titleLarge = text(1.3f, Color.Unspecified, true), titleMedium = text(1.08f, Color.Unspecified, true), titleSmall = bold,
        bodyLarge = body, bodyMedium = body, bodySmall = small, labelLarge = bold, labelMedium = small, labelSmall = text(0.8f, Color.Unspecified),
    )
}

/** The same colours in Material's names, so what's shared with the phone looks like the rest of the window. */
private fun ColorScheme.forDesk(l: Look) = copy(
    primary = l.accent, onPrimary = l.onAccent, background = l.surface, surface = l.surface, onBackground = l.fg, onSurface = l.fg, onSurfaceVariant = l.muted, surfaceVariant = l.raised,
    outline = l.border, outlineVariant = l.border, surfaceContainerLowest = l.window, surfaceContainerLow = l.surface, surfaceContainer = l.surface, surfaceContainerHigh = l.raised, surfaceContainerHighest = l.raised,
    secondaryContainer = l.raised, onSecondaryContainer = l.fg, primaryContainer = l.raised, onPrimaryContainer = l.fg,
)

/** The colours of the wallpaper as a theme of Luna's; those Material doesn't have come from [base]. */
private fun ColorScheme.asPalette(base: ResolvedPalette): ResolvedPalette {
    fun Color.rgb() = Rgb(toArgb() and 0xffffff)
    return base.copy(
        background = surface.rgb(), backgroundDark = surfaceContainerLowest.rgb(), backgroundDarker = surfaceContainerLowest.rgb(), backgroundLight = surfaceContainerHigh.rgb(), foreground = onSurface.rgb(),
        foregroundDim = onSurfaceVariant.rgb(), accent = primary.rgb(), onAccent = onPrimary.rgb(), muted = outlineVariant.rgb(), selection = secondaryContainer.rgb(), onSelection = onSecondaryContainer.rgb(), red = error.rgb(),
    )
}

@Composable
private fun Window(desk: Desk, s: AppSettings, snack: SnackbarHostState) {
    val l = look
    val vm = desk.vm
    val home = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    DisposableEffect(vm, desk) {
        desk.keyboardHome = { runCatching { home.requestFocus() } }
        vm.deskKeys = desk::onKey
        onDispose { vm.deskKeys = null }
    }
    LaunchedEffect(Unit) { desk.keyboardHome() }
    DropsFromOutside(desk)
    BackHandler(desk.pathList != null || desk.transfers || desk.ask != null || vm.stack.size > 1 || desk.pane.back.isNotEmpty()) {
        when {
            desk.pathList != null -> desk.pathList = null
            desk.transfers -> desk.closeTransfers()
            desk.ask != null -> desk.ask = null
            vm.stack.size > 1 -> vm.back()
            else -> desk.back()
        }
    }
    Box(
        Modifier.fillMaxSize().background(l.window).windowInsetsPadding(WindowInsets.safeDrawing).onGloballyPositioned { desk.window = it.boundsInWindow() }
            .focusRequester(home).onFocusChanged { desk.elsewhere = it.hasFocus && !it.isFocused }.focusable()
            .pointerInput(desk) {
                // a button that's clicked doesn't keep the keyboard: it's for the files, unless something is being typed
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Final).type == PointerEventType.Release) scope.launch {
                            repeat(3) { withFrameNanos { } }
                            if (desk.typing == 0 && desk.elsewhere) desk.keyboardHome()
                        }
                    }
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar(desk)
            Rule()
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val rail = l.em(3.3f)
                Row(Modifier.fillMaxSize()) {
                    Rail(desk, s)
                    UpRule()
                    if (s.desk.sidebar) {
                        // while its edge is dragged it isn't kept yet
                        var width by remember(s.desk.sidebarWidth) { mutableStateOf(s.desk.sidebarWidth.toFloat()) }
                        val w = (width.dp * l.k).coerceAtMost(this@BoxWithConstraints.maxWidth - rail - 200.dp).coerceAtLeast(120.dp)
                        SidePanel(desk, s, Modifier.width(w))
                        Edge({ d -> width = (width + d / l.k).coerceIn(160f, 700f) }) { vm.setDesk { it.copy(sidebarWidth = width.toInt()) } }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (vm.tabs.size > 1 || vm.tabs[0].pinned) {
                            TabsRow(desk)
                            Rule()
                        }
                        key(desk.tab.id) { Panes(desk, s, Modifier.weight(1f)) }
                    }
                }
            }
            Rule()
            StatusBar(desk, s, snack)
        }
        if (desk.transfers) TransfersPanel(desk)
        Over(desk, s)
        when (desk.ask) {
            Ask.Jump -> JumpDialog(desk)
            Ask.Palette -> PaletteDialog(desk)
            Ask.Workspace -> WorkspaceDialog(desk)
            Ask.EmptyTrash -> EmptyTrash(desk)
            Ask.About -> AboutDialog(desk)
            null -> {}
        }
        if (vm.stack.size > 1) Toast(snack)
        FileActionsHost(vm, desk.about, desk.actions)
        Interruptions(vm)
        DragGhost(desk)
        MenuHost(desk.menus)
    }
}

/** The line between two pieces, which can be dragged to share the room out in another way. */
@Composable
private fun Edge(by: (Float) -> Unit, onDone: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Box(Modifier.width(1.dp).fillMaxHeight()) {
        UpRule(color = if (hot) l.accent else l.border)
        // easier to catch than it looks
        Box(Modifier.width(7.dp).fillMaxHeight().offset(x = (-3).dp).hoverOn(taps).grip(Orientation.Horizontal, onDone, by))
    }
}

/** One folder, or two side by side. */
@Composable
private fun Panes(desk: Desk, s: AppSettings, modifier: Modifier) {
    val tab = desk.tab
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val whole = maxWidth
        if (tab.panes.size == 1) return@BoxWithConstraints key(tab.panes[0].id) { PaneView(desk, 0, tab.panes[0], s, Modifier.fillMaxSize()) }
        val least = minOf(220.dp, whole / 3)
        val first = (whole * tab.split).coerceIn(least, whole - least)
        Row(Modifier.fillMaxSize()) {
            key(tab.panes[0].id) { PaneView(desk, 0, tab.panes[0], s, Modifier.width(first).fillMaxHeight()) }
            Box(Modifier.pointerInput(tab) { detectTapGestures(onDoubleTap = { tab.split = 0.5f }) }) {
                Edge({ d -> tab.split = ((whole * tab.split).coerceIn(least, whole - least).value + d).div(whole.value).coerceIn(0.05f, 0.95f) }) { desk.vm.remember() }
            }
            key(tab.panes[1].id) { PaneView(desk, 1, tab.panes[1], s, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** What the phone opens on a screen of its own goes here in a panel, over the window. */
@Composable
private fun Over(desk: Desk, s: AppSettings) {
    val vm = desk.vm
    val stack = vm.stack
    if (stack.size < 2) return
    val saved = rememberSaveableStateHolder()
    val route = stack.last()
    if (route == Route.Trash) {
        // here it's a place like any other
        LaunchedEffect(Unit) {
            vm.back()
            desk.go(Loc.Bin)
        }
        return
    }
    saved.SaveableStateProvider("${desk.tab.id}:${stack.lastIndex}:$route") {
        when (route) {
            Route.Settings -> SettingsWindow(desk, s)
            is Route.Preview -> DeskPreview(desk, route.loc, route.files, route.start)
            is Route.Viewer -> DeskPreview(desk, route.loc, route.images, route.start)
            else -> {
                val (w, h) = route.room()
                // half-typed things aren't lost with a click outside
                Modal(if (route is Route.EditServer || route is Route.ThemeEditor || route == Route.PhoneServer) null else vm::back) {
                    BoxWithConstraints { Box(Modifier.size(minOf(w * look.k, maxWidth - 24.dp), minOf(h * look.k, maxHeight - 24.dp))) { RouteScreen(vm, route) } }
                }
            }
        }
    }
}

/** How big the panel of each screen is, for the letter it comes with. */
private fun Route.room(): Pair<Dp, Dp> = when (this) {
    is Route.EditServer, Route.PhoneServer -> 620.dp to 640.dp
    Route.Themes -> 900.dp to 640.dp
    is Route.ThemeEditor -> 760.dp to 660.dp
    is Route.Duplicates, is Route.Compare -> 940.dp to 640.dp
    is Route.Usage -> 760.dp to 620.dp
    Route.Keys -> 660.dp to 560.dp
    else -> 640.dp to 620.dp
}

@Composable
private fun EmptyTrash(desk: Desk) {
    val vm = desk.vm
    var items by remember { mutableStateOf<List<TrashItem>?>(null) }
    LaunchedEffect(Unit) { items = vm.trashItems() }
    val list = items ?: return
    if (list.isEmpty()) return SideEffect { desk.ask = null }
    PurgeDialog(list, all = true, onDismiss = { desk.ask = null }) {
        desk.ask = null
        vm.purge(list)
    }
}

/** With something over the window, the status bar can't be read: what it'd say goes here. */
@Composable
private fun BoxScope.Toast(snack: SnackbarHostState) {
    val l = look
    val d = snack.currentSnackbarData ?: return
    Row(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp).shadow(8.dp, l.shape).clip(l.shape).background(l.raised).border(1.dp, l.border, l.shape).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Say(d.visuals.message, l.text(), Modifier.widthIn(max = 560.dp), lines = 2)
        d.visuals.actionLabel?.let { DeskLink(it, d::performAction, Modifier.padding(start = 14.dp)) }
    }
}
