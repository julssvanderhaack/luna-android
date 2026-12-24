package io.github.julssvanderhaack.luna

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import io.github.julssvanderhaack.luna.ui.formatLeft
import io.github.julssvanderhaack.luna.ui.formatSpeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps Luna alive, and the phone awake, while there are operations going on, so leaving a
 * big copy running and turning the screen off doesn't cut it. Its notification shows how
 * they're doing; it goes away with the last one.
 */
class OperationsService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var following = false
    private var lastStart = 0

    private val operations get() = (application as LunaApp).operations

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) operations.cancelAll()
        startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        lastStart = startId
        if (!following) {
            following = true
            holdLocks()
            scope.launch { follow() }
        }
        return START_NOT_STICKY
    }

    private suspend fun follow() {
        val nm = getSystemService(NotificationManager::class.java)
        while (true) {
            while (operations.running.value.isNotEmpty()) {
                nm.notify(ID, notification())
                // Android drops the updates of an app that sends more than a few a second
                delay(700)
            }
            if (stopSelfResult(lastStart)) break
            // it has been started once more («Cancelar») and that hasn't got here yet: let it in
            delay(100)
        }
        running = false
    }

    @Suppress("DEPRECATION")
    private fun holdLocks() {
        // six hours: if something hangs, the battery doesn't go with it
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "luna:operaciones").apply { acquire(6 * 3_600_000L) }
        wifiLock = getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "luna:operaciones").apply { acquire() }
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Copias y otras operaciones"), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPERATIONS, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val cancel = PendingIntent.getService(
            this, 3, Intent(this, OperationsService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        val ops = operations.running.value
        val all = operations.overall(ops)
        val asking = operations.questions.value.firstOrNull()
        val first = ops.firstOrNull()?.progress?.value
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_copy)
            .setContentTitle(if (ops.size > 1) tr("%1 operaciones en curso", ops.size) else first?.title.orEmpty())
            .setContentText(
                when {
                    asking != null -> tr("Ya existe «%1»: toca para decidir", asking.conflict.existing.name)
                    first?.counting == true -> tr("Calculando…")
                    else -> listOfNotNull(
                        all.fraction?.let { "${(it * 100).toInt()} %" },
                        all.speed.takeIf { it > 0 }?.let { formatSpeed(it) },
                        all.left?.takeIf { it > 0 }?.let { tr("quedan %1", formatLeft(it)) },
                    ).joinToString(" · ").ifEmpty { first?.current.orEmpty() }
                },
            )
            .setProgress(1000, ((all.fraction ?: 0f) * 1000).toInt(), all.fraction == null)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, if (ops.size > 1) tr("Cancelar todo") else tr("Cancelar"), cancel).build())
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
        return b.build()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        wifiLock?.takeIf { it.isHeld }?.release()
        running = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "operations"
        private const val ID = 2
        const val ACTION_CANCEL = "io.github.julssvanderhaack.luna.CANCEL_OPERATIONS"

        @Volatile
        private var running = false

        /** Does nothing if it's on already. Only with Luna on screen; if Android refuses anyway the copy goes on, just less protected. */
        fun start(context: Context) {
            if (running) return
            running = try {
                context.startForegroundService(Intent(context, OperationsService::class.java))
                true
            } catch (_: IllegalStateException) {
                false
            }
        }

        /** «Terminado» for a long one that ended while you were doing something else. */
        fun tellFinished(context: Context, title: String, text: String) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, tr("Operaciones terminadas"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                context, 4, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPERATIONS, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            nm.notify(
                ID_DONE,
                Notification.Builder(context, CHANNEL_DONE).setSmallIcon(R.drawable.ic_stat_copy).setContentTitle(title).setContentText(text)
                    .setContentIntent(open).setAutoCancel(true).build(),
            )
        }

        private const val CHANNEL_DONE = "operations_done"
        private const val ID_DONE = 3
    }
}
