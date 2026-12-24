package io.github.julssvanderhaack.luna.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.settings.IconStyle
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.DeskRoot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Luna on the phone or, on a big screen ([MainViewModel.desk]), with the look of desktop Luna. */
@Composable
fun AppRoot(vm: MainViewModel) {
    var granted by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    // the permission is granted in system Settings, so check again on return
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = Environment.isExternalStorageManager()
        vm.reloadVolumes()
    }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            // one at a time, but a new message shouldn't wait behind an old one's "Deshacer"
            snack.currentSnackbarData?.dismiss()
            launch {
                val r = snack.showSnackbar(m.text, m.action, duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) m.onAction?.invoke()
            }
        }
    }
    AskToNotify(vm)
    val settings by vm.settings.collectAsStateWithLifecycle()
    // desktop Luna only has two
    CompositionLocalProvider(LocalIcons provides if (vm.desk && !settings.desk.cards) IconStyle.CID else settings.icons) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            when {
                !granted -> PermissionScreen()
                vm.desk -> DeskRoot(vm, settings, snack)
                else -> PhoneRoot(vm, snack)
            }
        }
    }
}

/** The first time something takes a while, Android is asked for the notification that says how it's going. Only once: without it, it's all in «Operaciones». */
@Composable
private fun AskToNotify(vm: MainViewModel) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val kept = context.getSharedPreferences("avisos", Context.MODE_PRIVATE)
        if (kept.getBoolean("pedido", false) || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        vm.operations.running.map { it.isNotEmpty() }.distinctUntilChanged().filter { it }.first { delay(4_000); vm.operations.running.value.any { op -> op.age > 3_000 } }
        kept.edit().putBoolean("pedido", true).apply()
        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun PhoneRoot(vm: MainViewModel, snack: SnackbarHostState) {
    val route = vm.stack.last()
    // each screen in the back stack keeps its saveable state (scroll position…) while it's covered
    val saved = rememberSaveableStateHolder()
    val tabId = vm.tab.id
    val keys = vm.stack.mapIndexed { i, r -> "$tabId:$i:$r" }
    val live = remember { mutableSetOf<String>() }
    val allKeys = vm.tabs.flatMap { t -> t.stack.mapIndexed { i, r -> "${t.id}:$i:$r" } }
    LaunchedEffect(allKeys) {
        // screens in other tabs keep their state too; only closed ones are forgotten
        (live - allKeys.toSet()).forEach { saved.removeState(it) }
        live.clear()
        live += allKeys
    }
    BackHandler(enabled = vm.stack.size > 1) { vm.back() }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    // only swipe to close: a swipe to open would fight the system back gesture and horizontal lists
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = { LunaDrawer(vm) { scope.launch { drawer.close() } } },
    ) {
        CompositionLocalProvider(LocalOpenDrawer provides { scope.launch { drawer.open() } }) {
            Box(Modifier.fillMaxSize()) {
                saved.SaveableStateProvider(keys.last()) { if (route is Route.Browse) BrowserScreen(vm, route.loc) else if (route == Route.Home) HomeScreen(vm) else RouteScreen(vm, route) }
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp)) {
                    if (route != Route.Operations) OperationsStrip(vm) { vm.open(Route.Operations) }
                    SnackbarHost(snack)
                }
                Interruptions(vm)
            }
        }
    }
}

/** The screens that are the same on the phone and in desktop mode, where they go in a panel over the window. */
@Composable
fun RouteScreen(vm: MainViewModel, route: Route) {
    when (route) {
        Route.Home, is Route.Browse -> {}
        Route.PhoneServer -> PhoneServerScreen(vm)
        is Route.EditServer -> EditServerScreen(vm, route.id, route.found)
        Route.Settings -> SettingsScreen(vm)
        Route.Themes -> ThemesScreen(vm)
        is Route.ThemeEditor -> ThemeEditorScreen(vm, route.base, route.editing)
        is Route.Viewer -> ViewerScreen(vm, route)
        is Route.Preview -> PreviewScreen(vm, route)
        Route.Trash -> TrashScreen(vm)
        Route.Keys -> KeysScreen(vm)
        is Route.Usage -> UsageScreen(vm, route.loc)
        is Route.Duplicates -> DuplicatesScreen(vm, route.roots)
        is Route.Compare -> CompareScreen(vm, route)
        Route.Operations -> OperationsScreen(vm)
        Route.Shortcuts -> ShortcutsScreen(vm)
    }
}

/** What has to be answered or read wherever you are: names that are taken, what went wrong, and where to put what another app shares. */
@Composable
fun Interruptions(vm: MainViewModel) {
    val questions by vm.operations.questions.collectAsStateWithLifecycle()
    // in the window that's doing it, or in any if that one has been closed
    val question = questions.firstOrNull { it.operation.window.let { w -> w == null || w === vm } }
    val problems = vm.problems
    val shared = vm.shared
    when {
        question != null -> ConflictDialog(question)
        problems != null -> ProblemsDialog(problems) { vm.problems = null }
        shared != null -> FolderPickerDialog(
            vm, if (shared.names.size == 1) tr("Guardar «%1» en…", shared.names[0]) else tr("Guardar %1 archivos en…", shared.names.size), tr("Guardar aquí"),
            start = Loc.Local(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path), onDismiss = { vm.shared = null },
        ) { dest -> vm.saveShared(shared, dest) }
    }
}

@Composable
private fun PermissionScreen() {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
        Text(
            tr("Luna necesita ver tus archivos"), style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            tr("Para explorar el almacenamiento, los pendrives y los discos USB, Android pide activar ") +
                tr("«Permitir acceso para gestionar todos los archivos». Luna no envía nada a ningún sitio ") +
                tr("salvo a los servidores que tú añadas."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        LunaButton(tr("Abrir ajustes")) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${context.packageName}".toUri())
            runCatching { context.startActivity(intent) }
                .onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        }
    }
}
