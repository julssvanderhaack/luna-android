package io.github.julssvanderhaack.luna.remote

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.julssvanderhaack.luna.tr
import java.io.IOException
import java.net.InetAddress

/**
 * From Android 17 an app needs a permission for all that has to do with the network the phone is in:
 * looking at it, connecting to one of its computers and letting one of them in, which is what the
 * phone's own server does. Without it nothing says no: the connection just never arrives. So Luna
 * asks for it before, and says so when it's missing.
 */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 37 || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Whether [host] is in the phone's own network, and not somewhere on the Internet. Blocking: a name has to be looked up. */
    fun has(host: String): Boolean = runCatching { InetAddress.getAllByName(host).any(::isLocal) }.getOrDefault(false)

    internal fun isLocal(a: InetAddress): Boolean = when {
        a.isLoopbackAddress -> false
        // 10.x, 172.16-31.x, 192.168.x, 169.254.x, fe80::
        a.isSiteLocalAddress || a.isLinkLocalAddress -> true
        // fc00::/7, the private ones of IPv6
        else -> a.address.let { it.size == 16 && it[0].toInt() and 0xFE == 0xFC }
    }
}

/** The server is in the phone's network, and Android hasn't let Luna into it yet. */
class NoNetworkException : IOException(tr("Desde Android 17, Luna necesita tu permiso para conectarse a los equipos de tu red."))
