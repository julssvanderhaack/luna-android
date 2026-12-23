package io.github.julssvanderhaack.luna.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.Question
import io.github.julssvanderhaack.luna.fs.Answer
import io.github.julssvanderhaack.luna.fs.ArchiveFormat
import io.github.julssvanderhaack.luna.fs.Choice
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.ImageFormat
import io.github.julssvanderhaack.luna.fs.KeyInfo
import io.github.julssvanderhaack.luna.fs.NeedsException
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.VolumeType
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.LocalLook
import io.github.julssvanderhaack.luna.ui.desk.mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val PASSWORD = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next)

@Composable
fun CompressDialog(entries: List<FileEntry>, onDismiss: () -> Unit, onOk: (String, ArchiveFormat) -> Unit) {
    var name by remember { mutableStateOf(entries.singleOrNull()?.let { if (it.isDir) it.name else it.name.substringBeforeLast('.') } ?: Paths.name(entries[0].parent).ifBlank { tr("Archivo") }) }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    val valid = name.isNotBlank() && '/' !in name
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Comprimir")) },
        text = {
            Choices {
                Column {
                    LunaField(name, { name = it }, Modifier.fillMaxWidth(), label = tr("Nombre"), suffix = format.ext)
                    Spacer(Modifier.size(8.dp))
                    ArchiveFormat.entries.forEach { f -> RadioLine(f.label, format == f) { format = f } }
                }
            }
        },
        confirmButton = { DialogButton(tr("Comprimir"), enabled = valid) { onOk(name.trim(), format) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** «Comprimir y cifrar…» of desktop Luna: a password, or the public keys of other people (or both). */
@Composable
fun EncryptDialog(vm: MainViewModel, entries: List<FileEntry>, onDismiss: () -> Unit, onOk: (String, String?, List<String>, Boolean) -> Unit) {
    val tarred = entries.size > 1 || entries[0].isDir
    var name by remember { mutableStateOf(entries.singleOrNull()?.name ?: tr("Archivo")) }
    var forPeople by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var deleteOriginals by remember { mutableStateOf(false) }
    val keys by produceState<List<KeyInfo>?>(null) { value = withContext(Dispatchers.IO) { runCatching { vm.luna.keyring.keys() }.getOrDefault(emptyList()) } }
    val ok = name.isNotBlank() && '/' !in name && if (forPeople) picked.isNotEmpty() else pw.length >= 4 && pw == pw2
    LunaDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text(if (tarred) tr("Comprimir y cifrar") else tr("Cifrar")) },
        text = {
            Choices {
                Column {
                    LunaField(name, { name = it }, Modifier.fillMaxWidth(), label = tr("Nombre"), suffix = if (tarred) ".tar.gpg" else ".gpg")
                    Spacer(Modifier.size(8.dp))
                    RadioLine(tr("Con una contraseña"), !forPeople) { forPeople = false }
                    RadioLine(tr("Para estas personas (sus claves públicas)"), forPeople) { forPeople = true }
                    if (!forPeople) {
                        LunaField(pw, { pw = it }, Modifier.fillMaxWidth(), label = tr("Contraseña"), secret = true, keyboard = PASSWORD)
                        LunaField(pw2, { pw2 = it }, Modifier.fillMaxWidth(), label = tr("Repítela"), secret = true, error = pw2.isNotEmpty() && pw != pw2, keyboard = PASSWORD)
                        Text(
                            tr("AES-256, como gpg -c: se abre con Luna, gpg o Kleopatra. Si la olvidas no hay forma de recuperarlo."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    } else when (val k = keys) {
                        null -> CircularProgressIndicator(Modifier.padding(16.dp))
                        else -> {
                            val usable = k.filter { it.canEncrypt }
                            if (usable.isEmpty()) Text(
                                tr("No hay claves públicas en Luna. Impórtalas en Ajustes → Claves OpenPGP (un .asc de gpg --export)."),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            usable.forEach { key ->
                                CheckLine(if (key.hasSecret) tr("%1 (tuya)", key.userId) else key.userId, key.fingerprint in picked) {
                                    picked = if (it) picked + key.fingerprint else picked - key.fingerprint
                                }
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    CheckLine(if (entries.size == 1) tr("Borrar el original después") else tr("Borrar los originales después"), deleteOriginals) { deleteOriginals = it }
                }
            }
        },
        confirmButton = {
            DialogButton(tr("Cifrar"), enabled = ok) { onOk(name.trim(), if (forPeople) null else pw, if (forPeople) picked.toList() else emptyList(), deleteOriginals) }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** Checks what the file needs first: a password, the passphrase of one of your keys, or a key Luna doesn't have. */
@Composable
fun DecryptDialog(vm: MainViewModel, loc: Loc, e: FileEntry, onDismiss: () -> Unit, onOk: (String?, String?) -> Unit) {
    val needs by produceState<Result<NeedsException>?>(null, e) { value = runCatching { vm.decryptNeeds(loc, e) } }
    var pw by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val n = needs?.getOrNull()
    val missingKey = n != null && !n.password && n.keys.isNotEmpty()
    fun go() {
        if (n != null) onOk(if (n.password) pw else null, if (n.password) null else pw)
    }
    LunaDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Key, null) },
        title = { Text(tr("Descifrar «%1»", e.name)) },
        text = {
            Column {
                when {
                    needs == null -> CircularProgressIndicator()
                    n == null -> Text(needs!!.exceptionOrNull()?.message ?: tr("No se puede leer"), color = MaterialTheme.colorScheme.error)
                    missingKey -> Text(tr("Está cifrado para %1. Importa esa clave secreta en Ajustes → Claves OpenPGP para abrirlo.", n.keys.joinToString(", ")))
                    else -> {
                        Text(
                            if (n.password) tr("Escribe la contraseña con la que se cifró.") else tr("Está cifrado para una de tus claves: escribe su frase (vacía si no tiene)."),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LunaField(
                            pw, { pw = it }, Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus), label = if (n.password) tr("Contraseña") else tr("Frase de la clave"),
                            secret = true, keyboard = PASSWORD.copy(imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { go() }),
                        )
                        TakeKeyboard(focus)
                    }
                }
            }
        },
        confirmButton = { if (n != null && !missingKey) DialogButton(tr("Descifrar")) { go() } },
        dismissButton = { if (missingKey) CancelButton(onDismiss, tr("Cerrar")) else CancelButton(onDismiss) },
    )
}

@Composable
fun ResizeDialog(onDismiss: () -> Unit, onOk: (Int) -> Unit) {
    val sizes = listOf(3840 to "3840 px (4K)", 2560 to "2560 px", 1920 to "1920 px (Full HD)", 1280 to "1280 px", 800 to "800 px", 400 to "400 px")
    var side by remember { mutableStateOf(1920) }
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Reducir tamaño")) },
        text = {
            Choices {
                Column {
                    Text(tr("Una copia con el lado largo como mucho de:"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
                    sizes.forEach { (px, label) -> RadioLine(label, side == px) { side = px } }
                }
            }
        },
        confirmButton = { DialogButton(tr("Reducir")) { onOk(side) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
fun ConvertDialog(entries: List<FileEntry>, onDismiss: () -> Unit, onOk: (ImageFormat) -> Unit) {
    val exts = entries.map { it.ext.replace("jpeg", "jpg") }.toSet()
    var format by remember { mutableStateOf(ImageFormat.entries.firstOrNull { it.ext !in exts } ?: ImageFormat.JPG) }
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Convertir a")) },
        text = {
            Choices {
                Column {
                    Text(tr("Se crea una copia en ese formato; el original no cambia."), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
                    ImageFormat.entries.forEach { f -> RadioLine(f.label, format == f) { format = f } }
                }
            }
        },
        confirmButton = { DialogButton(tr("Convertir")) { onOk(format) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** A name that's taken where something goes: replace (merge folders), keep both, or skip; optionally for every clash. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConflictDialog(q: Question) {
    val c = q.conflict
    val folders = c.incoming.isDir && c.existing.isDir
    var forAll by remember(q) { mutableStateOf(false) }
    fun pick(choice: Choice) = q.answer.complete(Answer(choice, forAll))
    val replace = if (folders) tr("Combinar") else tr("Reemplazar")
    val desk = LocalLook.current != null
    // the phone puts what it's for at the end; on the desktop it goes first
    val buttons = listOf<@Composable () -> Unit>(
        { DialogButton(replace) { pick(Choice.REPLACE) } },
        { DialogButton(tr("Conservar ambos"), main = !desk) { pick(Choice.KEEP_BOTH) } },
        { DialogButton(tr("Omitir"), main = !desk) { pick(Choice.SKIP) } },
        { CancelButton(q.operation::cancel, if (desk) tr("Cancelar") else tr("Cancelar todo")) },
    )
    LunaDialog(
        onDismissRequest = q.operation::cancel, dismissable = false, width = 600.dp,
        title = { Text(if (folders) tr("Ya hay una carpeta «%1»", c.incoming.name) else tr("Ya existe «%1»", c.incoming.name)) },
        text = {
            Column {
                if (folders) Text(tr("«Combinar» mete lo nuevo dentro de la que ya está y pregunta por cada archivo repetido."), style = MaterialTheme.typography.bodyMedium)
                else {
                    Text(tr("Nuevo: %1", describe(c.incoming)), style = MaterialTheme.typography.bodyMedium)
                    Text(tr("Existente: %1", describe(c.existing)), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.size(8.dp))
                CheckLine(if (folders) tr("Lo mismo con las demás carpetas") else tr("Lo mismo con los demás archivos"), forAll) { forAll = it }
            }
        },
        confirmButton = {
            if (desk) buttons.forEach { it() }
            else FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { buttons.reversed().forEach { it() } }
        },
    )
}

private fun describe(e: FileEntry) = (if (e.isDir) tr("Carpeta") else formatSize(e.size)) + " · " + formatWhen(e.modified)

/**
 * A folder anywhere (internal, USB, any saved server): for "Copiar a…", "Mover a…", comparing
 * and keeping what other apps share. Starts at [start], browses folders only.
 */
@Composable
fun FolderPickerDialog(vm: MainViewModel, title: String, confirm: String, start: Loc?, onDismiss: () -> Unit, onPick: (Loc) -> Unit) {
    var at by remember { mutableStateOf(start) }
    var creating by remember { mutableStateOf(false) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val servers by vm.servers.collectAsStateWithLifecycle()
    val tick by vm.tick.collectAsStateWithLifecycle()
    val here = at
    val list by produceState<Result<List<FileEntry>>?>(null, here, tick) {
        if (here == null) return@produceState
        value = runCatching {
            val real = vm.resolve(here)
            if (real != here) {
                at = real
                return@produceState
            }
            vm.list(real, settings).filter { it.isDir }
        }
    }
    LunaDialog(
        onDismissRequest = onDismiss, width = 560.dp,
        title = {
            Column {
                Text(title)
                Text(
                    when (here) {
                        null -> tr("Elige un sitio")
                        is Loc.Remote -> "${servers.firstOrNull { it.id == here.serverId }?.title ?: tr("Servidor")}:${here.path}"
                        else -> here.path
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            LazyColumn(Modifier.heightIn(min = 240.dp, max = 380.dp).fillMaxWidth()) {
                if (here == null) {
                    items(volumes) { v ->
                        PickRow(if (v.type == VolumeType.INTERNAL) Icons.Rounded.Home else if (v.type == VolumeType.USB) Icons.Rounded.Usb else Icons.Rounded.SdCard, v.label) { at = Loc.Local(v.path) }
                    }
                    items(settings.favorites.mapNotNull { locFromKey(it) }.filter { it.isFolder }) { f -> PickRow(Icons.Rounded.Star, Paths.name(f.path)) { at = f } }
                    items(servers) { s -> PickRow(Icons.Rounded.Dns, s.title) { at = Loc.Remote(s.id) } }
                } else {
                    item {
                        PickRow(Icons.Rounded.ArrowUpward, tr("Subir")) {
                            val vol = (here as? Loc.Local)?.let { vm.luna.volumes.of(it.path) }
                            at = when {
                                here is Loc.Local && (vol == null || vol.path == here.path) -> null
                                here is Loc.Remote && (here.path == "/" || here.path.isEmpty()) -> null
                                else -> here.at(Paths.parent(here.path))
                            }
                        }
                        PickRow(Icons.Rounded.CreateNewFolder, tr("Nueva carpeta…")) { creating = true }
                    }
                    when (val l = list) {
                        null -> item { DelayedSpinner() }
                        else -> l.fold(
                            onSuccess = { dirs -> items(dirs, key = { it.path }) { d -> PickRow(Icons.Rounded.Folder, d.name, arrow = true) { at = here.at(d.path) } } },
                            onFailure = { err -> item { Text(err.message ?: tr("No se puede abrir"), color = MaterialTheme.colorScheme.error) } },
                        )
                    }
                }
            }
        },
        confirmButton = { DialogButton(confirm, enabled = here != null && here.path.isNotEmpty()) { here?.let(onPick) } },
        dismissButton = { CancelButton(onDismiss) },
    )
    if (creating && here != null) NameDialog(tr("Nueva carpeta"), tr("Carpeta nueva"), selectStem = false, confirm = tr("Crear"), onDismiss = { creating = false }) { name ->
        creating = false
        vm.create(here, name, folder = true) { at = here.at(it) }
    }
}

@Composable
private fun PickRow(icon: ImageVector, text: String, arrow: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = if (LocalLook.current != null) 6.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 14.dp))
        if (arrow) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Ctrl+P of desktop Luna: type bits of a path, in any order; frequent folders first. */
@Composable
fun JumpDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val servers by vm.servers.collectAsStateWithLifecycle()
    val results by produceState<List<Loc>?>(null, q) {
        delay(if (q.isEmpty()) 0 else 120)
        value = vm.jumpCandidates(q)
    }
    fun go(l: Loc) {
        onDismiss()
        vm.browse(l)
    }
    LunaDialog(
        onDismissRequest = onDismiss, width = 620.dp,
        title = { Text(tr("Ir a una carpeta")) },
        text = {
            Column {
                TakeKeyboard(focus)
                LunaField(
                    q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus), hint = tr("fotos viaje, /storage/…"),
                    keyboard = KeyboardOptions(imeAction = ImeAction.Go),
                    actions = KeyboardActions(onGo = {
                        val typed = q.trim()
                        if (typed.startsWith("/") && java.io.File(typed).isDirectory) go(Loc.Local(typed)) else results?.firstOrNull()?.let(::go)
                    }),
                )
                LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(results.orEmpty(), key = { it.key }) { l ->
                        Row(Modifier.fillMaxWidth().clickable { go(l) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (l is Loc.Remote) Icons.Rounded.Dns else Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            Column(Modifier.padding(start = 14.dp)) {
                                Text(Paths.name(l.path), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (l is Loc.Remote) "${servers.firstOrNull { it.id == l.serverId }?.title}:${l.path}" else l.path,
                                    style = MaterialTheme.typography.bodySmall.mono(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (results?.isEmpty() == true) Text(tr("Nada coincide"), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { CancelButton(onDismiss, tr("Cerrar")) },
    )
}
