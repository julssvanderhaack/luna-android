package io.github.julssvanderhaack.luna.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPasteSearch
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.DriveFolderUpload
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.fs.Archives
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Images
import io.github.julssvanderhaack.luna.fs.Tag
import io.github.julssvanderhaack.luna.fs.TrashItem
import io.github.julssvanderhaack.luna.fs.what
import io.github.julssvanderhaack.luna.theme.LocalPalette
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.tag

sealed interface FileDialog {
    data class Rename(val entry: FileEntry) : FileDialog
    data class BatchRename(val entries: List<FileEntry>) : FileDialog
    /** For good: what goes to the trash isn't asked about. */
    data class Delete(val entries: List<FileEntry>) : FileDialog
    /** Out of the trash, for good. */
    data class Purge(val items: List<TrashItem>) : FileDialog
    data class OpenAs(val entry: FileEntry) : FileDialog
    data class Properties(val entries: List<FileEntry>) : FileDialog
    data class Compress(val entries: List<FileEntry>) : FileDialog
    data class Create(val folder: Boolean) : FileDialog
    data class Encrypt(val entries: List<FileEntry>) : FileDialog
    data class Decrypt(val entry: FileEntry) : FileDialog
    data class Resize(val entries: List<FileEntry>) : FileDialog
    data class Convert(val entries: List<FileEntry>) : FileDialog
    /** "Copiar a…" / "Mover a…": pick a folder anywhere. */
    data class Pick(val entries: List<FileEntry>, val move: Boolean) : FileDialog
    data class ExtractTo(val entries: List<FileEntry>) : FileDialog
}

/** The long-press sheet and the dialogs it opens, shared by every file list. */
@Stable
class FileActions {
    /** What the sheet is about; null = closed. */
    var sheet by mutableStateOf<List<FileEntry>?>(null)
    var dialog by mutableStateOf<FileDialog?>(null)
}

val FileEntry.encrypted get() = !isDir && ext in setOf("gpg", "pgp")

/**
 * Tap on an entry: folders and photos open in Luna (swiping through the other
 * photos in [siblings]), and with "Abrir en Luna" on, texts, archives and
 * Office files go to the preview; encrypted ones ask for the password; the
 * rest open in their default app.
 */
fun openEntry(vm: MainViewModel, context: Context, loc: Loc, e: FileEntry, siblings: List<FileEntry> = listOf(e), actions: FileActions? = null) {
    when {
        e.isDir -> vm.browse(loc.at(e.path))
        ImageViewer.canShow(e) && !(loc is Loc.Remote && e.size > ImageViewer.MAX_REMOTE) -> {
            val images = siblings.filter { ImageViewer.canShow(it) }.ifEmpty { listOf(e) }
            vm.open(Route.Viewer(loc, images, images.indexOfFirst { it.path == e.path }.coerceAtLeast(0)))
        }
        e.encrypted && actions != null -> actions.dialog = FileDialog.Decrypt(e)
        vm.settings.value.openInLuna && Previews.opensInLuna(e) -> openPreview(vm, loc, e, siblings)
        else -> vm.localFiles(loc, listOf(e)) { Opener.open(context, it.first()) }
    }
}

fun openPreview(vm: MainViewModel, loc: Loc, e: FileEntry, siblings: List<FileEntry>) {
    val files = siblings.filter { Previews.canShow(it) }.ifEmpty { listOf(e) }
    vm.open(Route.Preview(loc, files, files.indexOfFirst { it.path == e.path }.coerceAtLeast(0)))
}

fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("ruta", text))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionsHost(
    vm: MainViewModel,
    loc: Loc,
    actions: FileActions,
    siblings: List<FileEntry> = emptyList(),
    onSelect: ((FileEntry) -> Unit)? = null,
) {
    val context = LocalContext.current
    val entries = actions.sheet
    if (entries != null && entries.isNotEmpty()) {
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val remote = loc is Loc.Remote
        val single = entries.singleOrNull()
        val anyDir = entries.any { it.isDir }
        val flat = !loc.isFolder
        val sameFolder = entries.map { it.parent }.distinct().size == 1
        val images = !remote && entries.all { Images.canEdit(it) }
        val labels by vm.labels.collectAsStateWithLifecycle()
        fun go(block: () -> Unit) {
            actions.sheet = null
            block()
        }
        ModalBottomSheet(onDismissRequest = { actions.sheet = null }, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
                SheetHeader(entries, !remote)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                if (single != null) {
                    if (single.isDir) {
                        SheetItem(Icons.Rounded.FolderOpen, tr("Abrir")) { go { vm.browse(loc.at(single.path)) } }
                        SheetItem(Icons.Rounded.Tab, tr("Abrir en una pestaña nueva")) { go { vm.newTab(Route.Browse(loc.at(single.path))) } }
                    } else {
                        SheetItem(Icons.AutoMirrored.Rounded.OpenInNew, if (single.ext == "apk") tr("Instalar") else tr("Abrir")) { go { openEntry(vm, context, loc, single, siblings.ifEmpty { listOf(single) }, actions) } }
                        if (Previews.canShow(single)) SheetItem(Icons.Rounded.Visibility, tr("Vista previa")) {
                            go { openPreview(vm, loc, single, siblings.ifEmpty { listOf(single) }) }
                        }
                        SheetItem(Icons.Rounded.Apps, tr("Abrir con…")) {
                            go { vm.localFiles(loc, entries) { Opener.open(context, it.first(), chooser = true) } }
                        }
                        SheetItem(Icons.Rounded.Category, tr("Abrir como…")) { go { actions.dialog = FileDialog.OpenAs(single) } }
                    }
                }
                if (!anyDir) SheetItem(Icons.Rounded.Share, tr("Compartir")) {
                    go { vm.localFiles(loc, entries) { Opener.share(context, it) } }
                }
                if (!remote) {
                    val starred = entries.all { labels.isStarred(it.path) }
                    SheetItem(if (starred) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd, if (starred) tr("Quitar de destacados") else tr("Destacar")) { go { vm.star(entries, !starred) } }
                    TagRow(entries.map { labels.tagOf(it.path) }.distinct().singleOrNull()) { t -> go { vm.tag(entries, t) } }
                }
                if (onSelect != null && single != null) SheetItem(Icons.Rounded.CheckCircle, tr("Seleccionar")) { go { onSelect(single) } }
                if (remote) SheetItem(Icons.Rounded.Download, tr("Descargar en el móvil")) { go { vm.download(loc, entries) } }
                SheetItem(Icons.Rounded.ContentCopy, tr("Copiar")) { go { vm.copy(loc, entries, cut = false); vm.say(tr("Ve a otra carpeta y pulsa Pegar")) } }
                SheetItem(Icons.Rounded.ContentCut, tr("Cortar")) { go { vm.copy(loc, entries, cut = true); vm.say(tr("Ve a otra carpeta y pulsa Pegar para moverlo")) } }
                SheetItem(Icons.Rounded.FileCopy, tr("Copiar a…")) { go { actions.dialog = FileDialog.Pick(entries, move = false) } }
                SheetItem(Icons.AutoMirrored.Rounded.DriveFileMove, tr("Mover a…")) { go { actions.dialog = FileDialog.Pick(entries, move = true) } }
                if (single != null) SheetItem(Icons.Rounded.DriveFileRenameOutline, tr("Renombrar…")) { go { actions.dialog = FileDialog.Rename(single) } }
                else if (!flat) SheetItem(Icons.Rounded.DriveFileRenameOutline, tr("Renombrar en lote…")) { go { actions.dialog = FileDialog.BatchRename(entries) } }
                if (vm.canTrash(loc, entries)) {
                    SheetItem(Icons.Rounded.Delete, tr("Mover a la papelera"), danger = true) { go { vm.delete(loc, entries) } }
                    SheetItem(Icons.Rounded.DeleteForever, tr("Eliminar definitivamente…"), danger = true) { go { actions.dialog = FileDialog.Delete(entries) } }
                } else SheetItem(Icons.Rounded.Delete, tr("Eliminar…"), danger = true) { go { actions.dialog = FileDialog.Delete(entries) } }
                if (entries.all { !it.isDir && Archives.canOpen(it.name) }) {
                    SheetItem(Icons.Rounded.Unarchive, tr("Extraer aquí")) { go { vm.extract(loc, entries) } }
                    SheetItem(Icons.Rounded.DriveFolderUpload, tr("Extraer en…")) { go { actions.dialog = FileDialog.ExtractTo(entries) } }
                }
                if (sameFolder && !flat) {
                    SheetItem(Icons.Rounded.FolderZip, tr("Comprimir…")) { go { actions.dialog = FileDialog.Compress(entries) } }
                }
                if (single != null && single.encrypted) SheetItem(Icons.Rounded.LockOpen, tr("Descifrar aquí")) { go { actions.dialog = FileDialog.Decrypt(single) } }
                else if (sameFolder) SheetItem(Icons.Rounded.Lock, tr("Cifrar…")) { go { actions.dialog = FileDialog.Encrypt(entries) } }
                if (images) {
                    SheetItem(Icons.AutoMirrored.Rounded.RotateLeft, tr("Girar a la izquierda")) { go { vm.rotate(loc, entries, 270) } }
                    SheetItem(Icons.AutoMirrored.Rounded.RotateRight, tr("Girar a la derecha")) { go { vm.rotate(loc, entries, 90) } }
                    SheetItem(Icons.Rounded.PhotoSizeSelectLarge, tr("Reducir tamaño…")) { go { actions.dialog = FileDialog.Resize(entries) } }
                    SheetItem(Icons.Rounded.Transform, tr("Convertir a…")) { go { actions.dialog = FileDialog.Convert(entries) } }
                }
                if (single != null && single.isDir) {
                    val fav = loc.at(single.path)
                    if (vm.isFavorite(fav)) SheetItem(Icons.Rounded.Star, tr("Quitar de favoritos")) { go { vm.toggleFavorite(fav) } }
                    else SheetItem(Icons.Rounded.StarBorder, tr("Añadir a favoritos")) { go { vm.toggleFavorite(fav) } }
                    SheetItem(Icons.Rounded.DonutLarge, tr("Qué ocupa espacio")) { go { vm.open(Route.Usage(fav)) } }
                }
                if (anyDir && !remote && entries.all { it.isDir }) SheetItem(Icons.Rounded.ContentPasteSearch, tr("Buscar duplicados…")) { go { vm.open(Route.Duplicates(entries.map { it.path })) } }
                if (entries.all { it.isDir } && entries.size <= 2) SheetItem(Icons.Rounded.Compare, if (single == null) tr("Comparar las dos carpetas") else tr("Comparar con otra carpeta…")) {
                    go { vm.open(Route.Compare(loc.at(entries[0].path), entries.getOrNull(1)?.let { loc.at(it.path) })) }
                }
                if (single != null && flat) SheetItem(Icons.AutoMirrored.Rounded.DriveFileMove, tr("Abrir la carpeta que lo contiene")) {
                    go { vm.reveal(loc, single.path) }
                }
                if (single != null) SheetItem(Icons.Rounded.Link, tr("Copiar ruta")) {
                    go { copyText(context, single.path); vm.say(tr("Ruta copiada")) }
                }
                SheetItem(Icons.Rounded.Info, tr("Propiedades")) { go { actions.dialog = FileDialog.Properties(entries) } }
            }
        }
    }

    val close = { actions.dialog = null }
    when (val d = actions.dialog) {
        null -> {}
        is FileDialog.Rename -> NameDialog(
            title = tr("Renombrar"), initial = d.entry.name, selectStem = !d.entry.isDir, confirm = tr("Renombrar"),
            onDismiss = close,
        ) { vm.rename(loc.at(d.entry.parent), d.entry, it); close() }
        is FileDialog.BatchRename -> BatchRenameDialog(vm, loc, d.entries, onDismiss = close) { vm.renameMany(loc, it); close() }
        is FileDialog.Delete -> DeleteDialog(d.entries, onDismiss = close) {
            vm.delete(loc, d.entries, forever = true); close()
        }
        is FileDialog.Purge -> PurgeDialog(d.items, all = false, onDismiss = close) { vm.purge(d.items); close() }
        is FileDialog.OpenAs -> OpenAsDialog(onDismiss = close) { mime ->
            close()
            vm.localFiles(loc, listOf(d.entry)) { Opener.open(context, it.first(), mime, chooser = true) }
        }
        is FileDialog.Properties -> PropertiesDialog(vm, loc, d.entries) { close() }
        is FileDialog.Compress -> CompressDialog(d.entries, onDismiss = close) { name, format -> vm.compress(loc, d.entries, name, format); close() }
        is FileDialog.Create -> NameDialog(
            title = if (d.folder) tr("Nueva carpeta") else tr("Nuevo archivo"), confirm = tr("Crear"),
            initial = if (d.folder) tr("Carpeta nueva") else tr("Archivo nuevo.txt"), selectStem = !d.folder,
            onDismiss = close,
        ) { vm.create(loc, it, d.folder); close() }
        is FileDialog.Encrypt -> EncryptDialog(vm, d.entries, onDismiss = close) { name, pw, keys, delete ->
            vm.encrypt(loc, d.entries, name, pw, keys, delete); close()
        }
        is FileDialog.Decrypt -> DecryptDialog(vm, loc, d.entry, onDismiss = close) { pw, keyPw ->
            close()
            vm.decrypt(loc, d.entry, pw, keyPw) { actions.dialog = FileDialog.Decrypt(d.entry) }
        }
        is FileDialog.Resize -> ResizeDialog(onDismiss = close) { vm.resize(loc, d.entries, it); close() }
        is FileDialog.Convert -> ConvertDialog(d.entries, onDismiss = close) { vm.convert(loc, d.entries, it); close() }
        is FileDialog.Pick -> FolderPickerDialog(
            vm, if (d.move) tr("Mover a") else tr("Copiar a"), if (d.move) tr("Mover aquí") else tr("Copiar aquí"),
            start = loc.takeIf { it.isFolder }?.at(d.entries.first().parent), onDismiss = close,
        ) { dest ->
            close()
            vm.transfer(vm.vfsIdOf(loc), d.entries, vm.vfsIdOf(dest), dest.path, d.move)
        }
        is FileDialog.ExtractTo -> FolderPickerDialog(
            vm, tr("Extraer en"), tr("Extraer aquí"), start = loc.takeIf { it.isFolder }?.at(d.entries.first().parent), onDismiss = close,
        ) { dest ->
            close()
            vm.extract(loc, d.entries, dest)
        }
    }
}

/** Desktop Luna's seven colours, and none. */
@Composable
private fun TagRow(current: Tag?, onPick: (Tag?) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.Label, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Row(Modifier.weight(1f).padding(start = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Tag.entries.forEach { t ->
                val c = p.tag(t)
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { onPick(if (t == current) null else t) }.semantics { contentDescription = t.label; selected = t == current },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                        if (t == current) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(entries: List<FileEntry>, local: Boolean) {
    val single = entries.singleOrNull()
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (single != null) FileIcon(single, 48.dp, local)
        else FileIcon(FileEntry("", "", entries.all { it.isDir }, 0, 0), 48.dp, false)
        Column(Modifier.padding(start = 14.dp)) {
            Text(
                single?.name ?: what(entries.map { it.name }), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
                single == null -> formatSize(entries.filter { !it.isDir }.sumOf { it.size }).let { tr("%1 en archivos", it) }
                single.isDir -> formatDate(single.modified)
                else -> listOf(formatSize(single.size), formatDate(single.modified)).filter { it.isNotEmpty() }.joinToString(" · ")
            }
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SheetItem(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) color else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Text(text, color = color, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 20.dp))
    }
}
