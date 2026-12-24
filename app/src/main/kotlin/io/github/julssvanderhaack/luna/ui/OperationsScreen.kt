package io.github.julssvanderhaack.luna.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.Finished
import io.github.julssvanderhaack.luna.Operation
import io.github.julssvanderhaack.luna.fs.Rates
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.DeskProgress
import io.github.julssvanderhaack.luna.ui.desk.LocalLook
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** «quedan 5 min 40 s», «Finalizando…» or «Calculando…». */
fun leftText(left: Double?) = when {
    left == null -> tr("Calculando…")
    left <= 0 -> tr("Finalizando…")
    else -> formatLeft(left)
}

private fun percent(f: Float) = "${(f * 100).toInt()} %"

/** The line at the foot of the phone's screens while something is going on; tapping it shows the details. */
@Composable
fun OperationsStrip(vm: MainViewModel, onOpen: () -> Unit) {
    val running by vm.operations.running.collectAsStateWithLifecycle()
    val beat by vm.operations.beat.collectAsStateWithLifecycle()
    val ops = remember(running, beat) { running.filter { it.shown } }
    if (ops.isEmpty()) return
    val all = remember(ops, beat) { vm.operations.overall(ops) }
    val first by ops[0].progress.collectAsStateWithLifecycle()
    Surface(
        onClick = onOpen, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp, shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (ops.size > 1) tr("%1 operaciones en curso", ops.size) else first.title,
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val facts = when {
                        ops[0].cancelling && ops.size == 1 -> tr("Cancelando…")
                        first.counting && ops.size == 1 -> tr("Calculando…")
                        else -> listOfNotNull(
                            all.fraction?.let(::percent),
                            all.speed.takeIf { it > 0 }?.let(::formatSpeed),
                            all.left?.takeIf { it > 0 }?.let { tr("quedan %1", formatLeft(it)) },
                        ).joinToString(" · ").ifEmpty { first.current }
                    }
                    if (facts.isNotEmpty()) Text(facts, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (ops.size == 1) IconButton(onClick = ops[0]::cancel) { Icon(Icons.Rounded.Close, tr("Cancelar")) }
                else Icon(Icons.Rounded.ExpandLess, tr("Ver las operaciones"), modifier = Modifier.padding(12.dp))
            }
            Bar(all.fraction, Modifier.padding(end = 12.dp))
        }
    }
}

@Composable
private fun Bar(fraction: Float?, modifier: Modifier = Modifier) {
    if (LocalLook.current != null) return DeskProgress(fraction, modifier)
    if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = modifier.fillMaxWidth())
    else LinearProgressIndicator(modifier.fillMaxWidth())
}

/** One operation with everything there's to know about it, like desktop Luna's transfers panel. */
@Composable
fun OperationCard(op: Operation, beat: Int, modifier: Modifier = Modifier) {
    val p by op.progress.collectAsStateWithLifecycle()
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(
                if (op.cancelling) tr("Cancelando…") else p.fraction?.let(::percent) ?: tr("Calculando…"),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp),
            )
            IconButton(onClick = op::cancel, enabled = !op.cancelling, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, tr("Cancelar"), modifier = Modifier.size(18.dp)) }
        }
        if (p.current.isNotEmpty()) Text(p.current, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
        Bar(p.fraction)
        if (!p.bytes) return@Column
        if (p.total > 0) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${formatSize(p.done)} / ${formatSize(p.total)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (p.files > 1) Text(tr("%1 de %2 archivos", p.filesDone, p.files), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // read again on every beat
        val (speed, left) = remember(beat, p.counting) { op.rates.speed to op.rates.left(p) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Fact(tr("Velocidad"), formatSpeed(speed), Modifier.weight(1f))
            Fact(tr("Tiempo restante"), leftText(left), Modifier.weight(1f))
        }
        SpeedChart(op.rates, beat, Modifier.fillMaxWidth().padding(top = 6.dp))
        if (p.from.isNotEmpty()) Place(tr("Origen"), p.from)
        if (p.to.isNotEmpty()) Place(tr("Destino"), p.to)
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Place(label: String, path: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(64.dp))
        Text(path, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The speed of the last half minute. */
@Composable
private fun SpeedChart(rates: Rates, beat: Int, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val points = remember(beat) { rates.points.map { it.at to it.speed } }
    val span = if (points.isEmpty()) 5_000L else (points.last().first - points.first().first).coerceIn(5_000L, Rates.WINDOW)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.06f))) {
            val grid = color.copy(alpha = 0.16f)
            for (i in 1..7) drawLine(grid, Offset(size.width * i / 8, 0f), Offset(size.width * i / 8, size.height))
            for (i in 1..3) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4))
            if (points.isEmpty()) return@Canvas
            val edge = 3.dp.toPx()
            val w = size.width - 2 * edge
            val h = size.height - 2 * edge
            val now = points.last().first
            val top = points.maxOf { it.second }.coerceAtLeast(1.0)
            val at = points.map { (t, v) -> Offset(edge + w * (1f - (now - t).toFloat() / span), edge + h - h * 0.88f * (v / top).toFloat()) }
            if (at.size > 1) {
                val line = Path().apply {
                    moveTo(at[0].x, at[0].y)
                    at.drop(1).forEach { lineTo(it.x, it.y) }
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(at.last().x, edge + h)
                    lineTo(at[0].x, edge + h)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.4f), color.copy(alpha = 0.1f))))
                drawPath(line, color, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round))
            }
            drawCircle(color, 2.8.dp.toPx(), at.last())
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("−${span / 1000} s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tr("Ahora"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** «Operaciones»: what's going on, and the last hundred that ended. */
@Composable
fun OperationsScreen(vm: MainViewModel) {
    val running by vm.operations.running.collectAsStateWithLifecycle()
    val beat by vm.operations.beat.collectAsStateWithLifecycle()
    val history by vm.operations.history.collectAsStateWithLifecycle()
    BackScaffold(
        tr("Operaciones"), vm::back,
        actions = { if (history.isNotEmpty()) TextButton(onClick = vm.operations::forgetHistory) { Text(tr("Vaciar el historial")) } },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            if (running.isEmpty() && history.isEmpty()) item {
                Text(
                    tr("Todavía no hay operaciones."), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
                )
            }
            items(running, key = { "op:" + it.id }) { op ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    OperationCard(op, beat, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 16.dp, end = 16.dp))
                }
            }
            if (history.isNotEmpty()) {
                item { SectionTitle(tr("Historial"), start = 4.dp) }
                items(history, key = { "old:" + it.id }) { FinishedRow(it) }
            }
        }
    }
}

/** One that ended; unfolds to say what was done and what went wrong. */
@Composable
fun FinishedRow(f: Finished) {
    var open by rememberSaveable(f.id) { mutableStateOf(false) }
    val bad = f.errors.isNotEmpty()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = !open }.padding(vertical = 8.dp, horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.title, style = MaterialTheme.typography.bodyMedium, maxLines = if (open) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(Date(f.time))} · ${f.ending.label}", style = MaterialTheme.typography.bodySmall,
                    color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        if (open) SelectionContainer {
            Column(Modifier.padding(top = 4.dp)) {
                f.paths.take(50).forEach { (a, b) ->
                    Text(if (a == b) a else "$a → $b", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (f.paths.size > 50) Text(tr("… y %1 más", f.paths.size - 50), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                f.errors.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
