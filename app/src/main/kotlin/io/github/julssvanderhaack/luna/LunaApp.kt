package io.github.julssvanderhaack.luna

import android.app.Application
import io.github.julssvanderhaack.luna.fs.Volumes
import io.github.julssvanderhaack.luna.remote.ServerStore
import io.github.julssvanderhaack.luna.fs.Keyring
import io.github.julssvanderhaack.luna.fs.Visits
import io.github.julssvanderhaack.luna.remote.Discovery
import io.github.julssvanderhaack.luna.remote.LocalNetwork
import io.github.julssvanderhaack.luna.remote.Remotes
import io.github.julssvanderhaack.luna.settings.Settings
import io.github.julssvanderhaack.luna.theme.ThemeRepository
import io.github.julssvanderhaack.luna.ui.Thumbs
import io.github.julssvanderhaack.luna.fs.DirSizes
import io.github.julssvanderhaack.luna.fs.LabelStore
import io.github.julssvanderhaack.luna.fs.Trash
import io.github.julssvanderhaack.luna.ui.Clip
import io.github.julssvanderhaack.luna.ui.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.sshd.common.util.OsUtils
import org.apache.sshd.common.util.io.PathUtils
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime

class LunaApp : Application() {
    /** Outlives screens: copies keep going when you navigate away. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    lateinit var settings: Settings
    lateinit var themes: ThemeRepository
    lateinit var volumes: Volumes
    lateinit var servers: ServerStore
    lateinit var remotes: Remotes
    lateinit var visits: Visits
    lateinit var keyring: Keyring
    lateinit var discovery: Discovery
    lateinit var labels: LabelStore
    lateinit var sessions: SessionStore
    val operations = Operations(this, scope)
    val sizes = DirSizes(scope)

    /** How many of Luna's windows are on screen: on a desktop there can be several. */
    @Volatile
    var windows = 0
        private set
    val visible get() = windows > 0

    /** What's been copied or cut, to be pasted in any of them; and when, because what another app copies later goes before it. */
    val clip = MutableStateFlow<Clip?>(null)
    var clipAt = 0L

    /** The servers of the Wi-Fi are looked for only while there's a window to see them in. */
    fun windowShown() {
        if (windows++ == 0) discovery.start()
    }

    fun windowHidden() {
        if (--windows == 0) discovery.stop()
    }

    override fun onCreate() {
        super.onCreate()
        I18n.init(this)
        // MINA SSHD looks for ~ and the OS; on Android neither is what it expects
        OsUtils.setAndroid(true)
        System.setProperty("user.home", filesDir.path)
        PathUtils.setUserHomeFolderResolver { filesDir.toPath() }
        Thumbs.init(this)
        settings = Settings(this)
        themes = ThemeRepository(this)
        volumes = Volumes(this)
        servers = ServerStore(filesDir)
        remotes = Remotes(servers) { LocalNetwork.allowed(this) }
        visits = Visits(filesDir)
        keyring = Keyring(filesDir)
        discovery = Discovery(this)
        labels = LabelStore(filesDir)
        sessions = SessionStore(filesDir)
        // the phone's own SFTP server announces itself under this name: not something to connect to
        val device = android.provider.Settings.Global.getString(contentResolver, android.provider.Settings.Global.DEVICE_NAME)
        discovery.ownName = "Luna en ${device?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL}"
        scope.launch { emptyOldTrash() }
        scope.launch(Dispatchers.IO) { forgetDownloads() }
    }

    /** What's been in the trash for longer than Ajustes says goes for good: at the start, every six hours and when it changes. */
    private suspend fun emptyOldTrash() = settings.flow.map { it.trashDays }.distinctUntilChanged().collectLatest { days ->
        while (days > 0) {
            val gone = withContext(Dispatchers.IO) { volumes.list.value.sumOf { runCatching { Trash.purgeOlder(it.path, days) }.getOrDefault(0) } }
            if (gone > 0) operations.changed()
            delay(6 * 3_600_000L)
        }
    }

    /** Copies of servers' files that were opened from here: a week later nobody is looking at them. */
    private fun forgetDownloads() {
        val old = System.currentTimeMillis() - 7 * 86_400_000L
        for (dir in listOf("sftp", "archivos")) File(cacheDir, dir).walkBottomUp().forEach { f ->
            // folders only go if they're left empty; the date of a file is the server's, so what counts is when it came
            if (f.isDirectory) f.delete() else if (changed(f) < old) f.delete()
        }
    }

    private fun changed(f: File): Long = runCatching {
        (Files.getAttribute(f.toPath(), "unix:ctime") as FileTime).toMillis()
    }.getOrDefault(Long.MAX_VALUE)
}
