package io.github.julssvanderhaack.luna.ui

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.julssvanderhaack.luna.remote.LocalNetwork

/**
 * Asks Android for the way into the local network ([LocalNetwork]) and goes on with [then] once it's
 * given, which is at once if it already was. After two times no, Android doesn't ask any more: with
 * byHand (it was you who pressed something), it opens Luna's page in Android's settings instead.
 */
@Composable
fun rememberNetworkAsk(vm: MainViewModel, refused: () -> Unit = {}, then: () -> Unit): (byHand: Boolean) -> Unit {
    val context = LocalContext.current
    val go by rememberUpdatedState(then)
    val no by rememberUpdatedState(refused)
    var asked by remember { mutableLongStateOf(0L) }
    var byHand by remember { mutableStateOf(false) }
    var away by remember { mutableStateOf(false) }
    fun given() {
        // the servers around can be looked for from now on
        vm.luna.discovery.start()
        go()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) return@rememberLauncherForActivityResult given()
        // an answer that comes straight away is Android's own: it hasn't shown anything
        if (byHand && SystemClock.elapsedRealtime() - asked < 500) {
            away = runCatching {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }.isSuccess
        }
        no()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (away) {
            away = false
            if (LocalNetwork.allowed(context)) given()
        }
    }
    return { hand ->
        if (LocalNetwork.allowed(context)) given() else {
            byHand = hand
            asked = SystemClock.elapsedRealtime()
            ask.launch(LocalNetwork.PERMISSION)
        }
    }
}
