package io.github.julssvanderhaack.luna.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.RenameRule
import io.github.julssvanderhaack.luna.fs.Renaming
import io.github.julssvanderhaack.luna.tr

/** Desktop Luna's «Renombrar en lote»: the rule on top and, as it's typed, what every name ends up like. */
@Composable
fun BatchRenameDialog(vm: MainViewModel, loc: Loc, entries: List<FileEntry>, onDismiss: () -> Unit, onOk: (List<Pair<FileEntry, String>>) -> Unit) {
    var rule by remember { mutableStateOf(RenameRule()) }
    var start by remember { mutableStateOf("1") }
    val sorted = remember(entries, rule.byDate) { Renaming.order(rule, entries) }
    val (names, wrong) = remember(rule, sorted) { Renaming.apply(rule, sorted) }
    // what each folder has already
    val taken by produceState(emptyMap<String, Set<String>>(), entries) { value = vm.namesIn(loc, entries.map { it.parent }.distinct()) }
    val problems = remember(sorted, names, taken) { Renaming.problems(sorted, names, taken) }
    val bad = problems.count { it != null }
    val changes = sorted.indices.any { sorted[it].name != names[it] }
    LunaDialog(
        onDismissRequest = onDismiss, width = 780.dp,
        title = { Text(tr("Renombrar %1 elementos", entries.size)) },
        text = {
            Column {
                Choices {
                    Column {
                        PickOne(RenameRule.Mode.entries.map { it.label }, rule.mode.ordinal, Modifier.fillMaxWidth(), tr("Cambiar")) { rule = rule.copy(mode = RenameRule.Mode.entries[it]) }
                        when (rule.mode) {
                            RenameRule.Mode.REPLACE -> {
                                LunaField(rule.find, { rule = rule.copy(find = it) }, Modifier.fillMaxWidth(), label = tr("Buscar"), error = wrong != null, more = wrong)
                                LunaField(rule.replace, { rule = rule.copy(replace = it) }, Modifier.fillMaxWidth(), label = tr("Reemplazar por"))
                                CheckLine(tr("Expresión regular (\\1… en el reemplazo)"), rule.regex) { rule = rule.copy(regex = it) }
                                CheckLine(tr("Distinguir mayúsculas"), rule.caseSensitive) { rule = rule.copy(caseSensitive = it) }
                            }
                            RenameRule.Mode.TEMPLATE -> {
                                LunaField(
                                    rule.pattern, { rule = rule.copy(pattern = it) }, Modifier.fillMaxWidth(), label = tr("Plantilla"),
                                    more = tr("{nombre}: el nombre actual · {n}: el número · {fecha}: la fecha de modificación (AAAA-MM-DD)"),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LunaField(start, { t ->
                                        start = t.filter { it.isDigit() }.take(6)
                                        rule = rule.copy(start = start.toIntOrNull() ?: 0)
                                    }, Modifier.weight(1f), label = tr("Empezar en"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
                                    PickOne((0..6).map { if (it == 0) tr("Las necesarias") else "$it" }, rule.digits.coerceAtMost(6), Modifier.weight(1f), tr("Cifras")) { rule = rule.copy(digits = it) }
                                }
                                PickOne(listOf(tr("Nombre"), tr("Fecha de modificación")), if (rule.byDate) 1 else 0, Modifier.fillMaxWidth(), tr("Numerar por")) { rule = rule.copy(byDate = it == 1) }
                            }
                            RenameRule.Mode.ADD -> {
                                LunaField(rule.prefix, { rule = rule.copy(prefix = it) }, Modifier.fillMaxWidth(), label = tr("Al principio"))
                                LunaField(rule.suffix, { rule = rule.copy(suffix = it) }, Modifier.fillMaxWidth(), label = tr("Al final"))
                            }
                            RenameRule.Mode.CASE -> PickOne(RenameRule.Case.entries.map { it.label }, rule.case.ordinal, Modifier.fillMaxWidth(), tr("Poner")) { rule = rule.copy(case = RenameRule.Case.entries[it]) }
                        }
                        CheckLine(tr("No tocar la extensión"), rule.keepExt) { rule = rule.copy(keepExt = it) }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                LazyColumn(Modifier.heightIn(max = 220.dp).fillMaxWidth()) {
                    items(sorted.indices.toList(), key = { sorted[it].path }) { i ->
                        val same = sorted[i].name == names[i]
                        Column(Modifier.padding(vertical = 3.dp)) {
                            if (!same) Text(
                                sorted[i].name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                names[i], style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontWeight = if (same) FontWeight.Normal else FontWeight.SemiBold,
                                color = if (problems[i] != null) MaterialTheme.colorScheme.error else if (same) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                            )
                            problems[i]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                if (bad > 0) Text(
                    tr("Hay nombres que no se pueden usar (en rojo)"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = { DialogButton(tr("Renombrar"), enabled = changes && bad == 0 && wrong == null) { onOk(sorted.zip(names)) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}
