package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.I18n
import io.github.julssvanderhaack.luna.tr
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle

enum class GroupBy(val label: String) { NONE(tr("Sin agrupar")), TYPE(tr("Por tipo")), DATE(tr("Por fecha")), MONTH(tr("Por meses")) }

/** A heading of a grouped list. They keep their [order] whichever way the files are sorted. */
data class Group(val order: Int, val label: String)

/** Where each date group starts. By the calendar, not by subtracting 24 hours: some days have 23. */
class DateBounds(now: Long = System.currentTimeMillis(), val zone: ZoneId = ZoneId.systemDefault()) {
    private fun start(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val today = start(day)
    val yesterday = start(day.minusDays(1))
    val week = start(day.minusDays(6))
    val month = start(day.withDayOfMonth(1))
    val year = start(day.withDayOfYear(1))
}

private val NO_DATE get() = Group(Int.MAX_VALUE, tr("Sin fecha"))

fun groupOf(e: FileEntry, by: GroupBy, b: DateBounds): Group = when (by) {
    GroupBy.NONE -> Group(0, "")
    GroupBy.TYPE -> Group(e.kind.ordinal, e.kind.plural)
    GroupBy.DATE -> {
        val t = e.modified
        when {
            t <= 0 -> NO_DATE
            t >= b.today -> Group(0, tr("Hoy"))
            t >= b.yesterday -> Group(1, tr("Ayer"))
            t >= b.week -> Group(2, tr("Esta semana"))
            t >= b.month -> Group(3, tr("Este mes"))
            t >= b.year -> Group(4, tr("Este año"))
            else -> Instant.ofEpochMilli(t).atZone(b.zone).year.let { Group(20_000 - it, it.toString()) }
        }
    }
    GroupBy.MONTH -> if (e.modified <= 0) NO_DATE else Instant.ofEpochMilli(e.modified).atZone(b.zone).let {
        val name = it.month.getDisplayName(TextStyle.FULL_STANDALONE, I18n.locale).replaceFirstChar { c -> c.uppercase(I18n.locale) }
        // newest first
        Group(1_000_000 - (it.year * 12 + it.monthValue), if (it.toInstant().toEpochMilli() >= b.year) name else tr("%1 de %2", name, it.year))
    }
}

/** An already sorted list cut into groups; inside each one the order stays. Only groups with something in them. */
fun grouped(sorted: List<FileEntry>, by: GroupBy, bounds: DateBounds = DateBounds()): List<Pair<Group, List<FileEntry>>> {
    if (by == GroupBy.NONE) return listOf(Group(0, "") to sorted)
    return sorted.groupBy { groupOf(it, by, bounds) }.toList().sortedBy { it.first.order }
}
