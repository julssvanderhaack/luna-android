package io.github.julssvanderhaack.luna

import android.app.ActivityOptions
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import android.view.WindowInsets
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

open class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    /** Its tabs are the ones that come back when Luna is opened again, and what other apps send comes to it. */
    protected open val first = true

    /** When it came on screen, or went from the phone's to a desktop. */
    private var shownAt = 0L
    private var there = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // the tabs of the last time go on screen from the first frame
        if (first) vm.restore(same = savedInstanceState != null) else vm.startApart(savedInstanceState?.getString(TABS))
        vm.newWindow = ::openWindow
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
        shownAt = SystemClock.elapsedRealtime()
        there = onDesktop(resources.configuration)
        vm.luna.windowShown()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (onDesktop(newConfig) == there) return
        there = !there
        shownAt = SystemClock.elapsedRealtime()
    }

    override fun onStop() {
        vm.luna.windowHidden()
        vm.rememberNow()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!first) outState.putString(TABS, vm.layout().toJson().toString())
    }

    override fun onDestroy() {
        vm.newWindow = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (asksForAnother(intent)) openWindow() else handle(intent)
    }

    /**
     * On a desktop, Luna's icon opens one more window, as in desktop Luna. If this one was minimized
     * or on the phone's screen (it has just come), it was to have it there; and on the phone there's only one.
     */
    private fun asksForAnother(i: Intent): Boolean {
        if (i.action != Intent.ACTION_MAIN || !onDesktop(resources.configuration)) return false
        return i.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK != 0 || i.hasCategory(Intent.CATEGORY_LAUNCHER) && SystemClock.elapsedRealtime() - shownAt > 700
    }

    /** One more window, a little below and to the right of this one so that both are seen. */
    private fun openWindow() {
        val i = Intent(this, WindowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        val here = windowManager.currentWindowMetrics.bounds
        val whole = windowManager.maximumWindowMetrics
        val bars = whole.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        val screen = whole.bounds.run { Rect(left + bars.left, top + bars.top, right - bars.right, bottom - bars.bottom) }
        val step = (32 * resources.displayMetrics.density).toInt()
        val at = Rect(here).apply { offset(step, step) }
        if (!screen.contains(at)) at.offsetTo(screen.left + step, screen.top + step)
        // from one that takes the whole screen, Android says where
        val options = if (screen.contains(at)) ActivityOptions.makeBasic().setLaunchBounds(at).toBundle() else null
        runCatching { startActivity(i, options) }.onFailure { vm.say(tr("Android no ha dejado abrir otra ventana.")) }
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
        private const val TABS = "tabs"
    }
}

/** «Ventana nueva», on a desktop: the same, but nothing is left of it when it's closed. */
class WindowActivity : MainActivity() {
    override val first = false
}
