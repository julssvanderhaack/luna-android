package io.github.julssvanderhaack.luna

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.settings.DeskMode
import io.github.julssvanderhaack.luna.theme.LunaTheme
import io.github.julssvanderhaack.luna.ui.AppRoot
import io.github.julssvanderhaack.luna.ui.MainViewModel
import io.github.julssvanderhaack.luna.ui.Outside
import io.github.julssvanderhaack.luna.ui.Route

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // the tabs of the last time go on screen from the first frame
        vm.restore(same = savedInstanceState != null)
        // and with the look they'll have, so the phone's isn't seen for an instant in DeX
        vm.useDesk(wantsDesk(vm.settings.value.desk.mode, resources.configuration))
        // turning the phone, or coming back from the list of recent apps, isn't being asked again
        if (savedInstanceState == null && (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        setContent {
            val palette by vm.palette.collectAsStateWithLifecycle()
            val settings by vm.settings.collectAsStateWithLifecycle()
            // plugging the phone into a screen (DeX) changes the configuration
            val desk = wantsDesk(settings.desk.mode, LocalConfiguration.current)
            SideEffect { vm.useDesk(desk) }
            // status/navigation bar icons follow the theme, not the system's dark mode
            LaunchedEffect(palette.dark) {
                val style = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            LunaTheme(palette, settings.dynamicColor) {
                AppRoot(vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.luna.visible = true
    }

    override fun onStop() {
        vm.luna.visible = false
        vm.rememberNow()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** What Luna is being opened for: one of its notifications, a file or a folder of another app, or something to keep. */
    private fun handle(i: Intent?) {
        when {
            i == null -> {}
            i.getBooleanExtra(EXTRA_SERVER, false) -> if (vm.stack.lastOrNull() != Route.PhoneServer) vm.open(Route.PhoneServer)
            i.getBooleanExtra(EXTRA_OPERATIONS, false) -> if (vm.stack.lastOrNull() != Route.Operations) vm.open(Route.Operations)
            i.action == Intent.ACTION_VIEW -> i.data?.let { vm.openFromOutside(it, i.type) }
            i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE -> vm.shared = Outside.shared(this, i)
        }
    }

    /** Desktop mode's shortcuts: they come before anything on screen. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = vm.desk && vm.deskKeys?.invoke(event) == true || super.dispatchKeyEvent(event)

    private fun wantsDesk(mode: DeskMode, c: Configuration) = when (mode) {
        DeskMode.ALWAYS -> true
        DeskMode.NEVER -> false
        DeskMode.AUTO -> onDesktop(c)
    }

    /**
     * Whether this window is on a desktop: Samsung DeX, any other screen that isn't the phone's,
     * a desktop dock, or a floating window that's as wide as a tablet.
     */
    private fun onDesktop(c: Configuration): Boolean {
        val screen = display
        return samsungDex(c) || samsungDex(resources.configuration) || screen != null && screen.displayId != Display.DEFAULT_DISPLAY ||
            c.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_DESK ||
            // Android has no public way to ask for this one
            c.screenWidthDp >= 600 && "mWindowingMode=freeform" in c.toString()
    }

    /** What Samsung says to look at (developer.samsung.com/samsung-dex): two fields of its own in Android's Configuration. */
    private fun samsungDex(c: Configuration): Boolean = runCatching {
        val k = c.javaClass
        k.getField("SEM_DESKTOP_MODE_ENABLED").getInt(null) == k.getField("semDesktopModeEnabled").getInt(c)
    }.getOrDefault(false)

    companion object {
        const val EXTRA_SERVER = "server"
        const val EXTRA_OPERATIONS = "operations"
    }
}
