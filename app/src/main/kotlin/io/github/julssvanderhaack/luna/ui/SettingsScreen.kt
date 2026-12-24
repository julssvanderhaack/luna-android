package io.github.julssvanderhaack.luna.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.I18n
import io.github.julssvanderhaack.luna.settings.DeskMode
import io.github.julssvanderhaack.luna.settings.IconStyle
import io.github.julssvanderhaack.luna.theme.ThemeRepository
import io.github.julssvanderhaack.luna.tr

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    var askLanguage by remember { mutableStateOf(false) }
    var askTrash by remember { mutableStateOf(false) }
    var askDesk by remember { mutableStateOf(false) }
    var askIcons by remember { mutableStateOf(false) }
    if (askLanguage) LanguageDialog(context) { askLanguage = false }
    if (askTrash) TrashDialog(s.trashDays, { askTrash = false }) { vm.setTrashDays(it) }
    if (askDesk) DeskDialog(s.desk.mode, { askDesk = false }) { m -> vm.setDesk { it.copy(mode = m) } }
    if (askIcons) IconsDialog(s.icons, { askIcons = false }) { vm.setIcons(it) }
    BackScaffold(tr("Ajustes"), vm::back) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionTitle(tr("Apariencia"))
            NavRow(
                Icons.Rounded.Palette, tr("Tema"),
                if (s.dynamicColor) tr("Colores del fondo de pantalla") else ThemeRepository.displayName(s.theme),
            ) { vm.open(Route.Themes) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow(tr("Colores del fondo de pantalla"), tr("Material You: ignora el tema elegido"), s.dynamicColor) { vm.setDynamicColor(it) }
            }
            val chosen = remember { I18n.chosen(context) }
            NavRow(Icons.Rounded.Language, tr("Idioma"), tr(I18n.LANGUAGES.first { it.first == chosen }.second)) { askLanguage = true }
            NavRow(Icons.Rounded.GridView, tr("Iconos de los archivos"), s.icons.label) { askIcons = true }
            NavRow(Icons.Rounded.DesktopWindows, tr("Aspecto de escritorio"), s.desk.mode.label) { askDesk = true }
            SectionTitle(tr("Archivos"))
            SwitchRow(tr("Mostrar archivos ocultos"), tr("Los que empiezan por un punto"), s.showHidden) { vm.setShowHidden(it) }
            SwitchRow(tr("Carpetas primero"), null, s.sort.foldersFirst) { vm.setSort(s.sort.copy(foldersFirst = it)) }
            SwitchRow(tr("Tamaño de las carpetas"), tr("Lo que ocupa cada una con todo lo que lleva dentro"), s.folderSizes) { vm.setFolderSizes(it) }
            SwitchRow(tr("Abrir en Luna"), tr("Textos, Markdown, comprimidos y documentos de Office se abren en la vista previa de Luna"), s.openInLuna) { vm.setOpenInLuna(it) }
            SwitchRow(tr("Recuperar las pestañas"), tr("Al abrir Luna vuelven las que había, si eran más de una"), s.restoreTabs) { vm.setRestoreTabs(it) }
            SectionTitle(tr("Papelera"))
            SwitchRow(tr("Usar la papelera"), tr("Eliminar mueve a la papelera del móvil o del USB, y se puede deshacer"), s.useTrash) { vm.setUseTrash(it) }
            NavRow(
                Icons.Rounded.AutoDelete, tr("Vaciarla sola"), if (s.trashDays == 0) tr("Nunca") else tr("Lo que lleve más de %1 días", s.trashDays),
            ) { askTrash = true }
            NavRow(Icons.Rounded.Delete, tr("Papelera"), tr("Restaurar o vaciar")) { vm.open(Route.Trash) }
            SectionTitle(tr("Cifrado"))
            NavRow(Icons.Rounded.Key, tr("Claves OpenPGP"), tr("Las públicas de otras personas y las tuyas, para cifrar y descifrar como gpg")) { vm.open(Route.Keys) }
            SectionTitle(tr("Red"))
            NavRow(Icons.Rounded.Lan, tr("Servidor SFTP del móvil"), tr("Usuario, contraseña, claves y qué carpeta ve el PC")) { vm.open(Route.PhoneServer) }
            SectionTitle(tr("Acerca de"))
            NavRow(Icons.Rounded.Info, tr("Luna %1", version), tr("Explorador de archivos · GPL-3.0 · versión de escritorio en github.com/julssvanderhaack/luna")) {}
        }
    }
}

/** How long things stay in the trash. */
@Composable
fun TrashDialog(days: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Vaciar la papelera sola")) },
        text = {
            Column {
                listOf(0, 7, 15, 30, 60, 90).forEach { d ->
                    RadioLine(if (d == 0) tr("Nunca") else tr("Lo que lleve más de %1 días", d), d == days) {
                        onPick(d)
                        onDismiss()
                    }
                }
                Text(
                    tr("Se elimina para siempre. Luna lo mira al abrirse y cada seis horas mientras está abierta."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun DeskDialog(mode: DeskMode, onDismiss: () -> Unit, onPick: (DeskMode) -> Unit) {
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Aspecto de escritorio")) },
        text = {
            Column {
                Text(
                    tr("La barra lateral, las pestañas, los dos paneles y los atajos de teclado de Luna para el ordenador."), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                DeskMode.entries.forEach { m ->
                    RadioLine(m.label, m == mode) {
                        onPick(m)
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}

/** The two of desktop Luna, and the drawings that the phone had first. */
@Composable
private fun IconsDialog(style: IconStyle, onDismiss: () -> Unit, onPick: (IconStyle) -> Unit) {
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Iconos de los archivos")) },
        text = {
            Column {
                IconStyle.entries.forEach { i ->
                    RadioLine(i.label, i == style) {
                        onPick(i)
                        onDismiss()
                    }
                }
                Text(
                    tr("Con «Tarjetas», la cuadrícula enseña las fotos enteras, las primeras líneas de los textos y lo que ocupa cada cosa. Vale también para el aspecto de escritorio."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}

/** Picking a language restarts Luna: every text is looked up once, when it's drawn or made. */
@Composable
fun LanguageDialog(context: Context, onDismiss: () -> Unit) {
    val chosen = remember { I18n.chosen(context) }
    LunaDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Idioma")) },
        text = {
            Column {
                I18n.LANGUAGES.forEach { (code, name) ->
                    RadioLine(if (code.isEmpty()) tr(name) else name, code == chosen) {
                        onDismiss()
                        if (code != chosen) {
                            I18n.choose(context, code)
                            val restart = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            context.startActivity(restart)
                            Runtime.getRuntime().exit(0)
                        }
                    }
                }
                Text(
                    tr("Luna se reinicia para cambiar de idioma"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}
