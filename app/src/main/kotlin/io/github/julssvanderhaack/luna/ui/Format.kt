package io.github.julssvanderhaack.luna.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import io.github.julssvanderhaack.luna.I18n
import io.github.julssvanderhaack.luna.tr

private val ES get() = I18n.locale
private val english get() = I18n.lang != "es"

/** 1536 → "1,5 kB", as GNOME and desktop Luna count (powers of 1000). */
fun formatSize(bytes: Long): String {
    if (bytes < 1000) return "$bytes B"
    val units = listOf("kB", "MB", "GB", "TB")
    var v = bytes / 1000.0
    var i = 0
    while (v >= 1000 && i < units.lastIndex) {
        v /= 1000
        i++
    }
    return if (v < 10) String.format(ES, "%.1f %s", v, units[i]) else String.format(ES, "%.0f %s", v, units[i])
}

/** "35 MB/s". */
fun formatSpeed(bytesPerSecond: Double) = "${formatSize(bytesPerSecond.toLong())}/s"

/** What's left: "12 s", "5 min 40 s", "2 h 5 min"; rounded up, so it doesn't sit at zero. */
fun formatLeft(seconds: Double): String {
    val s = kotlin.math.ceil(seconds).toLong().coerceAtLeast(1)
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min" + if (s % 60 > 0) " ${s % 60} s" else ""
        else -> "${s / 3600} h" + if (s % 3600 >= 60) " ${s % 3600 / 60} min" else ""
    }
}

/** Formatters and calendars are slow to make and not thread-safe: one set per thread, reused. */
private class DateTools {
    val time = SimpleDateFormat("HH:mm", ES)
    val day = SimpleDateFormat(if (english) "MMM d" else "d MMM", ES)
    val full = SimpleDateFormat(if (english) "MMM d, yyyy" else "d MMM yyyy", ES)
    val short = SimpleDateFormat("dd/MM/yy", ES)
    val c: Calendar = Calendar.getInstance()
    val n: Calendar = Calendar.getInstance()
}
private val dateTools = ThreadLocal.withInitial { DateTools() }

/** Today: "14:32"; yesterday: "ayer"; this year: "12 oct"; otherwise "12 oct 2024". */
fun formatDate(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return ""
    val t = dateTools.get()!!
    val c = t.c.apply { timeInMillis = millis }
    val n = t.n.apply { timeInMillis = now }
    val sameYear = c.get(Calendar.YEAR) == n.get(Calendar.YEAR)
    val dayDiff = n.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR)
    val date = Date(millis)
    return when {
        sameYear && dayDiff == 0 -> t.time.format(date)
        sameYear && dayDiff == 1 -> tr("ayer")
        sameYear -> t.day.format(date).trimEnd('.')
        else -> t.full.format(date).replace(".", "")
    }
}

/** For the lists of desktop mode, which have room: «hoy, 10:01», «ayer, 22:15», «12 oct, 9:30», «12 oct 2024». */
fun formatWhen(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return ""
    val t = dateTools.get()!!
    val c = t.c.apply { timeInMillis = millis }
    val n = t.n.apply { timeInMillis = now }
    val date = Date(millis)
    val time = t.time.format(date)
    val days = n.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR)
    return when {
        c.get(Calendar.YEAR) != n.get(Calendar.YEAR) -> t.full.format(date).replace(".", "")
        days == 0 -> tr("hoy, %1", time)
        days == 1 -> tr("ayer, %1", time)
        else -> "${t.day.format(date).trimEnd('.')}, $time"
    }
}

/** For the cards of desktop mode, where there's little room: «24/12/26». */
fun formatShort(millis: Long): String = dateTools.get()!!.short.format(Date(millis))

fun formatFullDate(millis: Long): String =
    if (millis <= 0) "—" else SimpleDateFormat(if (english) "EEEE, MMMM d, yyyy, HH:mm" else "EEEE, d 'de' MMMM 'de' yyyy, HH:mm", ES).format(Date(millis))

/** plural(3, "carpeta", "carpetas") → "3 carpetas"; the words are translated. */
fun plural(n: Int, one: String, many: String) = if (n == 1) "1 ${tr(one)}" else "$n ${tr(many)}"
