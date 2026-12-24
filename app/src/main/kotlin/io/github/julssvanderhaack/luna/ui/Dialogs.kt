package io.github.julssvanderhaack.luna.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.I18n
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.InfoSection
import io.github.julssvanderhaack.luna.fs.Kind
import io.github.julssvanderhaack.luna.fs.MediaInfo
import io.github.julssvanderhaack.luna.fs.Mime
import io.github.julssvanderhaack.luna.fs.Perms
import io.github.julssvanderhaack.luna.fs.Renaming
import io.github.julssvanderhaack.luna.fs.Tally
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.LocalLook
import io.github.julssvanderhaack.luna.ui.desk.Tick
import io.github.julssvanderhaack.luna.ui.desk.mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Name field with the part before the extension selected, as in desktop Luna's rename. */
@Composable
fun NameDialog(title: String, initial: String, selectStem: Boolean, confirm: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    val stemEnd = if (selectStem) initial.lastIndexOf('.').takeIf { it > 0 } ?: initial.length else initial.length
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, stemEnd))) }
    val focus = remember { FocusRequester() }
    val name = value.text.trim()
    val problem = Renaming.invalid(name)
    val valid = problem == null
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                TakeKeyboard(focus)
                LunaField(
                    value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus), error = name.isNotEmpty() && !valid,
                    keyboard = KeyboardOptions(imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { if (valid) onOk(name) }),
                )
                if (name.isNotEmpty() && problem != null) Text(
                    problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = { DialogButton(confirm, enabled = valid) { onOk(name) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
fun DeleteDialog(entries: List<FileEntry>, onDismiss: () -> Unit, onOk: () -> Unit) {
    LunaDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error) },
        title = {
            Text(
                when {
                    entries.size == 1 -> tr("¿Eliminar «%1» definitivamente?", entries[0].name)
                    else -> tr("¿Eliminar %1 elementos definitivamente?", entries.size)
                },
            )
        },
        text = {
            Text(
                if (entries.any { it.isDir }) tr("Las carpetas se borran con todo lo que contienen. No se puede deshacer.")
                else tr("No se puede deshacer."),
            )
        },
        confirmButton = { DialogButton(tr("Eliminar"), danger = true, onClick = onOk) },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** "Abrir como": hand the file over as another type, for files with odd or missing extensions. */
@Composable
fun OpenAsDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val options = listOf(
        Triple(Mime.As.TEXT, Icons.AutoMirrored.Rounded.TextSnippet, tr("Texto")),
        Triple(Mime.As.IMAGE, Icons.Rounded.Image, tr("Imagen")),
        Triple(Mime.As.AUDIO, Icons.Rounded.AudioFile, tr("Audio")),
        Triple(Mime.As.VIDEO, Icons.Rounded.Movie, tr("Vídeo")),
        Triple(Mime.As.PDF, Icons.Rounded.PictureAsPdf, tr("Documento PDF")),
        Triple(Mime.As.ANY, Icons.AutoMirrored.Rounded.InsertDriveFile, tr("Otro (todas las aplicaciones)")),
    )
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Abrir como")) },
        text = {
            Column {
                options.forEach { (kind, icon, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(kind.mime) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}

@Composable
fun PropertiesDialog(vm: MainViewModel, loc: Loc, entries: List<FileEntry>, onDismiss: () -> Unit) {
    if (loc == Loc.Computer) return DriveProperties(vm, entries, onDismiss)
    val single = entries.singleOrNull()
    val needsCount = entries.any { it.isDir } || entries.size > 1
    val tally by produceState<Tally?>(null, entries) {
        value = if (needsCount) runCatching { vm.tally(loc, entries) }.getOrNull() else null
    }
    val rows = buildList {
        if (single != null) {
            add(tr("Nombre") to single.name)
            add(tr("Tipo") to if (single.isDir) tr("Carpeta") else "${Mime.describe(single.name)} · ${Mime.of(single.name)}")
        } else add(tr("Selección") to plural(entries.size, "elemento", "elementos"))
        add(tr("Ubicación") to entries.map { it.parent }.distinct().let { if (it.size == 1) it[0] else tr("%1 carpetas distintas", it.size) })
        if (needsCount) add(
            tr("Contenido") to (tally?.let { "${plural(it.files, "archivo", "archivos")}, ${plural(if (single != null) it.folders - 1 else it.folders, "carpeta", "carpetas")} · ${formatSize(it.bytes)}" }
                ?: tr("Calculando…")),
        ) else add(tr("Tamaño") to tr("%1 (%2 bytes)", formatSize(single!!.size), String.format(I18n.locale, "%,d", single.size)))
        if (single != null) add(tr("Modificado") to formatFullDate(single.modified))
        if (single?.isLink == true) add(tr("Enlace") to tr("Es un enlace simbólico"))
        if (loc !is Loc.Remote) {
            val path = single?.path ?: entries.first().parent
            vm.luna.volumes.of(path)?.let { v -> add(tr("Espacio libre") to tr("%1 de %2 en %3", formatSize(v.free), formatSize(v.total), v.label)) }
        }
    }
    val perms by produceState<Perms?>(null, single) { if (single != null) value = vm.permissions(loc, single) }
    var editPerms by remember { mutableStateOf(false) }
    // photos, videos and songs: what the file itself says (remote ones are fetched first, if not huge)
    val isMedia = single != null && !single.isDir && single.kind in setOf(Kind.IMAGE, Kind.VIDEO, Kind.AUDIO)
    val media by produceState<List<InfoSection>?>(null, single) {
        if (isMedia) value = withContext(Dispatchers.IO) {
            vm.mediaFile(loc, single, ImageViewer.MAX_REMOTE)?.let { MediaInfo.read(it) }.orEmpty()
        }
    }
    val context = LocalContext.current
    LunaDialog(
        onDismissRequest = onDismiss, width = 620.dp,
        title = { Text(tr("Propiedades")) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    rows.forEach { (k, v) -> PropertyRow(k, v) }
                    perms?.let { p ->
                        PropertyRow(tr("Permisos"), "${p.text} (${p.octal})")
                        PropertyRow(tr("Propietario"), if (p.group.isNotEmpty() && p.group != p.owner) tr("%1 · grupo %2", p.owner, p.group) else p.owner)
                        if (p.canChange && single != null) TextButton(onClick = { editPerms = true }, contentPadding = PaddingValues(0.dp)) { Text(tr("Cambiar permisos…")) }
                    }
                    if (isMedia) when (val m = media) {
                        null -> Text(
                            tr("Leyendo los metadatos…"), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
                        )
                        else -> m.forEach { section ->
                            Text(
                                section.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
                            )
                            section.rows.forEach { (k, v) -> PropertyRow(k, v) }
                            section.geo?.let { (lat, lon) ->
                                TextButton(
                                    onClick = {
                                        val uri = "geo:$lat,$lon?q=$lat,$lon".toUri()
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                ) { Text(tr("Ver en el mapa")) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { DialogButton(tr("Cerrar"), onClick = onDismiss) },
    )
    val p = perms
    if (editPerms && p != null && single != null) PermissionsDialog(single, p, onDismiss = { editPerms = false }) { mode, recursive ->
        editPerms = false
        vm.chmod(loc, single, mode, recursive)
        onDismiss()
    }
}

/** Desktop Luna's permissions tab: a box per bit, the octal value, the special bits, and "also inside". */
@Composable
private fun PermissionsDialog(e: FileEntry, p: Perms, onDismiss: () -> Unit, onOk: (Int, Boolean) -> Unit) {
    var mode by remember { mutableStateOf(p.mode and 0xFFF) }
    var octal by remember { mutableStateOf(p.octal) }
    var recursive by remember { mutableStateOf(false) }
    fun bit(b: Int) = mode and b != 0
    fun flip(b: Int) {
        mode = mode xor b
        octal = "%04o".format(mode)
    }
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Permisos de «%1»", e.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row {
                    Spacer(Modifier.width(100.dp))
                    listOf(tr("Leer"), tr("Escribir"), if (e.isDir) tr("Entrar") else tr("Ejecutar")).forEach {
                        Text(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(64.dp))
                    }
                }
                listOf(tr("Propietario") to 6, tr("Grupo") to 3, tr("Otros") to 0).forEach { (who, shift) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(who, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(100.dp))
                        listOf(4, 2, 1).forEach { b -> Box(Modifier.width(64.dp)) { Box1(bit(b shl shift)) { flip(b shl shift) } } }
                    }
                }
                listOf(0x800 to "Setuid", 0x400 to "Setgid", 0x200 to "Sticky").forEach { (b, label) -> CheckLine(label, bit(b)) { flip(b) } }
                LunaField(
                    octal, { t ->
                        octal = t.filter { it in '0'..'7' }.take(4)
                        octal.toIntOrNull(8)?.let { mode = it and 0xFFF }
                    },
                    Modifier.fillMaxWidth().padding(top = 8.dp), label = tr("Octal"),
                )
                if (e.isDir) CheckLine(tr("También a todo lo que hay dentro"), recursive) { recursive = it }
            }
        },
        confirmButton = { DialogButton(tr("Aplicar")) { onOk(mode, recursive) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** A tick with nothing beside it. */
@Composable
private fun Box1(on: Boolean, onChange: () -> Unit) {
    if (LocalLook.current != null) Tick(on, Modifier.padding(6.dp).clickable(onClick = onChange)) else Checkbox(on, { onChange() })
}

/** Whole drives: what's taken up and what's left, without counting everything in them. */
@Composable
private fun DriveProperties(vm: MainViewModel, entries: List<FileEntry>, onDismiss: () -> Unit) {
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val list = volumes.filter { v -> entries.any { it.path == v.path } }
    val total = list.sumOf { it.total }
    val free = list.sumOf { it.free }
    val used = if (total > 0) ((total - free).toFloat() / total).coerceIn(0f, 1f) else 0f
    fun size(n: Long) = tr("%1 (%2 bytes)", formatSize(n), String.format(I18n.locale, "%,d", n))
    LunaDialog(
        onDismissRequest = onDismiss, width = 620.dp,
        title = { Text(tr("Propiedades")) },
        text = {
            SelectionContainer {
                Column {
                    PropertyRow(tr("Nombre"), list.joinToString { it.label })
                    list.singleOrNull()?.let {
                        PropertyRow(tr("Tipo"), it.type.label)
                        PropertyRow(tr("Ubicación"), it.path)
                    }
                    PropertyRow(tr("Ocupado"), size(total - free))
                    PropertyRow(tr("Libre"), size(free))
                    PropertyRow(tr("Capacidad"), size(total))
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(used).background(if (used > 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary))
                    }
                }
            }
        },
        confirmButton = { DialogButton(tr("Cerrar"), onClick = onDismiss) },
    )
}

@Composable
private fun PropertyRow(k: String, v: String) {
    Row(Modifier.padding(vertical = 5.dp)) {
        Text(k, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(118.dp).padding(end = 8.dp))
        Text(v, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun HostKeyDialog(hostPort: String, fingerprint: String, changed: Boolean, onDismiss: () -> Unit, onTrust: () -> Unit) {
    LunaDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Warning, null, tint = if (changed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) },
        title = { Text(if (changed) tr("¡La huella del servidor ha cambiado!") else tr("Servidor nuevo")) },
        text = {
            Column {
                Text(
                    if (changed) tr("La clave de %1 no es la que se guardó. Puede que se haya reinstalado, ", hostPort) +
                        tr("o que alguien se esté haciendo pasar por él. Conéctate solo si sabes por qué ha cambiado.")
                    else tr("Es la primera vez que te conectas a %1. Comprueba que la huella coincide con la del servidor ", hostPort) +
                        tr("(ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub)."),
                )
                Text(fingerprint, style = MaterialTheme.typography.bodySmall.mono(), modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { DialogButton(if (changed) tr("Confiar en la nueva") else tr("Confiar y conectar"), onClick = onTrust) },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
fun PasswordDialog(title: String, wrong: Boolean, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                TakeKeyboard(focus)
                if (wrong) Text(tr("Usuario o contraseña incorrectos"), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
                LunaField(
                    pw, { pw = it }, Modifier.fillMaxWidth().focusRequester(focus), label = tr("Contraseña"), secret = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { onOk(pw) }),
                )
            }
        },
        confirmButton = { DialogButton(tr("Conectar")) { onOk(pw) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** What couldn't be done in an operation, one thing per line. */
@Composable
fun ProblemsDialog(p: Problems, onDismiss: () -> Unit) {
    val shown = p.errors.take(12)
    LunaDialog(
        onDismissRequest = onDismiss, width = 600.dp,
        icon = { Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(tr("Hubo problemas")) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (p.title.isNotEmpty()) Text(p.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                    shown.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
                    if (p.errors.size > shown.size) Text(tr("… y %1 más", p.errors.size - shown.size), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                }
            }
        },
        confirmButton = { DialogButton(tr("Aceptar"), onClick = onDismiss) },
    )
}
