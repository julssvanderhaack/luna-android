package io.github.julssvanderhaack.luna.ui.desk

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.julssvanderhaack.luna.I18n
import io.github.julssvanderhaack.luna.fs.GroupBy
import io.github.julssvanderhaack.luna.fs.SortBy
import io.github.julssvanderhaack.luna.fs.fold
import io.github.julssvanderhaack.luna.settings.AppSettings
import io.github.julssvanderhaack.luna.settings.DeskMode
import io.github.julssvanderhaack.luna.settings.DeskSettings
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.theme.ThemeRepository
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.LanguageDialog
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.plural

private class Section(val name: String, val icon: Line)

private class Page(val name: String, val sections: List<Section> = emptyList())

/** One setting: which page and section it's in, what it's called and the words it can also be found by, and its controls. */
private class Setting(val page: Int, val section: Int, val name: String, val more: String = "", val note: String? = null, val control: @Composable () -> Unit)

/** The settings, as in desktop Luna: pages at the top, a field to look for one, and everything is kept as it's changed. */
@Composable
fun SettingsWindow(desk: Desk, s: AppSettings) {
    val l = look
    val vm = desk.vm
    val context = desk.context
    var page by rememberSaveable { mutableIntStateOf(0) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var languages by remember { mutableStateOf(false) }
    val pages = listOf(
        Page(tr("Vista")),
        Page(tr("Apariencia"), listOf(Section(tr("Tema y colores"), Line.EYE), Section(tr("Texto e idioma"), Line.EDIT), Section(tr("Ventana"), Line.SPLIT))),
        Page(tr("Comportamiento")),
        Page(tr("Red y cifrado")),
    )
    val all = settingsOf(desk, s) { languages = true }
    Modal(vm::back) {
        BoxWithConstraints {
            Column(
                Modifier.size(minOf(960.dp * l.k, maxWidth - 24.dp), minOf(560.dp * l.k + l.bh * 2, maxHeight - 24.dp)).panel(l).padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 22.dp),
            ) {
                Say(tr("Ajustes"), l.text(1.15f, bold = true), Modifier.padding(bottom = 14.dp))
                val measurer = rememberTextMeasurer()
                val density = androidx.compose.ui.platform.LocalDensity.current
                val buttons = with(density) { pages.map { measurer.measure(it.name, l.text(bold = true)).size.width.toDp() + 30.dp } }
                val narrow = buttons.fold(0.dp) { a, b -> a + b + 10.dp } + 150.dp * l.k > this@BoxWithConstraints.maxWidth - 76.dp
                val searching = query.isNotBlank()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (narrow) {
                        // without room for the buttons, a list with every page and section
                        val names = pages.flatMapIndexed { i, p -> if (p.sections.isEmpty()) listOf(Triple(i, 0, p.name)) else p.sections.mapIndexed { j, x -> Triple(i, j, "${p.name} › ${x.name}") } }
                        Combo(names.map { it.third }, names.indexOfFirst { it.first == page && (pages[page].sections.isEmpty() || it.second == section) }, Modifier.weight(1.4f)) {
                            page = names[it].first
                            section = names[it].second
                            query = ""
                        }
                    } else pages.forEachIndexed { i, p ->
                        FillButton(p.name, { page = i; section = 0; query = "" }, on = page == i && !searching)
                    }
                    DeskField(query, { query = it }, Modifier.weight(1f), hint = tr("Buscar en Ajustes"))
                }
                Rule(Modifier.padding(top = 10.dp))
                Row(Modifier.weight(1f).padding(top = 8.dp, bottom = 12.dp)) {
                    val sections = pages[page].sections.takeIf { !searching && !narrow }.orEmpty()
                    if (sections.isNotEmpty()) Column(
                        Modifier.width(186.dp * l.k).fillMaxHeight().clip(l.shape).background(l.mix(l.p.background, l.p.backgroundLight, 0.5)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) { sections.forEachIndexed { i, x -> SectionButton(x, i == section) { section = i } } }
                    val words = fold(query).split(' ').filter { it.isNotEmpty() }
                    val shown = if (searching) all.filter { o ->
                        val hay = fold("${o.name} ${o.more} ${o.note.orEmpty()} ${pages[o.page].name} ${pages[o.page].sections.getOrNull(o.section)?.name.orEmpty()}")
                        words.all { it in hay }
                    } else all.filter { it.page == page && (pages[page].sections.isEmpty() || it.section == section) }
                    ScrollBox(Modifier.weight(1f).padding(start = if (sections.isNotEmpty()) 18.dp else 2.dp)) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            if (shown.isEmpty()) Say(tr("Sin coincidencias"), l.text(color = l.muted), Modifier.padding(top = 8.dp))
                            var before = -1
                            shown.forEach { o ->
                                val where = o.page * 10 + o.section
                                if (searching && where != before) Say(
                                    listOfNotNull(pages[o.page].name, pages[o.page].sections.getOrNull(o.section)?.name).joinToString(" › "), l.text(0.92f, l.muted), Modifier.padding(top = if (before < 0) 0.dp else 8.dp),
                                )
                                before = where
                                SettingRow(o, if (sections.isNotEmpty()) 215.dp else 260.dp)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Say(tr("Se guarda al momento · Esc: cerrar"), l.text(color = l.muted), Modifier.weight(1f))
                    OutlineButton(tr("Cerrar"), vm::back, primary = true)
                }
            }
        }
    }
    if (languages) LanguageDialog(context) { languages = false }
}

@Composable
private fun SectionButton(x: Section, on: Boolean, onClick: () -> Unit) {
    val l = look
    val taps = remember { MutableInteractionSource() }
    val hot by taps.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(l.bh).clip(l.shape).background(if (on) l.accent.copy(alpha = 0.22f) else if (hot) l.raised else Color.Transparent).clickable(taps, null, onClick = onClick).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(x.icon, l.em(1.15f), if (on) l.accent else l.muted)
        Say(x.name, l.text(bold = on), Modifier.padding(start = 9.dp))
    }
}

/** The name in its column and the controls beside it; under it, if there's little room. */
@Composable
private fun SettingRow(o: Setting, wide: androidx.compose.ui.unit.Dp) {
    val l = look
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val label = wide * l.k
        val stacked = maxWidth < 460.dp * l.k
        @Composable
        fun rest() = Column {
            o.control()
            if (o.note != null) Say(o.note, l.text(0.9f, l.muted), Modifier.padding(top = 5.dp), lines = 6)
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (o.name.isNotEmpty()) Say(o.name, l.text(), lines = 3)
            rest()
        } else Row {
            Box(Modifier.width(label).heightIn(min = l.bh).padding(end = 14.dp), contentAlignment = Alignment.CenterStart) { Say(o.name, l.text(), lines = 3) }
            Box(Modifier.weight(1f)) { rest() }
        }
    }
}

private fun settingsOf(desk: Desk, s: AppSettings, onLanguage: () -> Unit): List<Setting> {
    val vm = desk.vm
    val context = desk.context
    val d = s.desk
    val def = DeskSettings()
    fun tick(page: Int, section: Int, group: String, text: String, on: Boolean, note: String? = null, set: (Boolean) -> Unit) =
        Setting(page, section, group, text, note) { DeskCheck(text, on, set) }
    fun <T> combo(page: Int, section: Int, name: String, options: List<Pair<T, String>>, value: T, more: String = "", note: String? = null, set: (T) -> Unit) =
        Setting(page, section, name, more + options.joinToString(" ") { it.second }, note) { Combo(options.map { it.second }, options.indexOfFirst { it.first == value }, Modifier.widthIn(max = 300.dp)) { set(options[it].first) } }
    fun <T> choice(page: Int, section: Int, name: String, options: List<Pair<T, String>>, value: T, note: String? = null, set: (T) -> Unit) =
        Setting(page, section, name, options.joinToString(" ") { it.second }, note) { Choice(options, value, onPick = set) }
    fun button(page: Int, section: Int, name: String, text: String, note: String? = null, go: () -> Unit) = Setting(page, section, name, text, note) { FillButton(text, go) }
    val groups = listOf(GroupBy.NONE to tr("Sin agrupar"), GroupBy.TYPE to tr("Tipo"), GroupBy.DATE to tr("Fecha de modificación"), GroupBy.MONTH to tr("Meses"))
    return listOfNotNull(
        combo(0, 0, tr("Modo de vista"), DeskView.entries.map { it to it.label }, desk.pane.view) { desk.show(it) },
        Setting(0, 0, tr("Tamaño de los iconos"), tr("zoom")) {
            Stepper("${d.icon * 100 / 64} %", { n -> vm.setDesk { it.copy(iconZoom = (it.iconZoom + n).coerceIn(DeskSettings.ICON_SIZES.indices)) } }, isDefault = d.iconZoom == def.iconZoom) { vm.setDesk { it.copy(iconZoom = def.iconZoom) } }
        },
        Setting(0, 0, tr("Tamaño en las listas"), tr("zoom")) {
            Stepper("${d.listIcon} px", { n -> vm.setDesk { it.copy(listZoom = (it.listZoom + n).coerceIn(DeskSettings.LIST_SIZES.indices)) } }, isDefault = d.listZoom == def.listZoom) { vm.setDesk { it.copy(listZoom = def.listZoom) } }
        },
        choice(0, 0, tr("Ordenar por"), listOf(SortBy.NAME to tr("Nombre"), SortBy.SIZE to tr("Tamaño"), SortBy.TYPE to tr("Tipo"), SortBy.DATE to tr("Fecha")), s.sort.by) { vm.setSort(s.sort.copy(by = it)) },
        tick(0, 0, "", tr("Orden descendente"), s.sort.descending) { vm.setSort(s.sort.copy(descending = it)) },
        tick(0, 0, "", tr("Carpetas primero"), s.sort.foldersFirst) { vm.setSort(s.sort.copy(foldersFirst = it)) },
        combo(0, 0, tr("Agrupar (vista de iconos)"), groups, s.group) { vm.setGroup(it) },
        combo(0, 0, tr("Agrupar todas las fotos y los vídeos"), groups, s.groupMedia) { vm.setGroupMedia(it) },
        tick(0, 0, "", tr("Mostrar archivos ocultos"), s.showHidden) { vm.setShowHidden(it) },
        tick(0, 0, "", tr("Medir lo que ocupan las carpetas en las vistas de lista"), s.folderSizes) { vm.setFolderSizes(it) },

        button(1, 0, tr("Tema"), ThemeRepository.displayName(s.theme), tr("Los de Omarchy y los de Luna, y los que te hagas tú.")) { vm.open(Route.Themes) },
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tick(1, 0, "", tr("Colores del fondo de pantalla"), s.dynamicColor, tr("Material You: ignora el tema elegido")) { vm.setDynamicColor(it) } else null,
        Setting(1, 1, tr("Tamaño de letra"), tr("texto grande")) {
            Stepper("${d.font} px", { n -> vm.setDesk { it.copy(font = (it.font + n).coerceIn(11, 24)) } }, isDefault = d.font == def.font) { vm.setDesk { it.copy(font = def.font) } }
        },
        button(1, 1, tr("Idioma"), tr(I18n.LANGUAGES.first { it.first == I18n.chosen(context) }.second), go = onLanguage),
        choice(
            1, 2, tr("Aspecto de escritorio"), DeskMode.entries.map { it to it.label }, d.mode, tr("Si no, Luna se ve como en el móvil."),
        ) { m -> vm.setDesk { it.copy(mode = m) } },
        tick(1, 2, "", tr("Barra lateral"), d.sidebar) { on -> vm.setDesk { it.copy(sidebar = on) } },
        choice(1, 2, tr("Iconos de los archivos"), listOf(true to tr("Los de la versión de escritorio"), false to tr("Un dibujo por tipo")), s.badges) { vm.setBadges(it) },

        tick(2, 0, tr("Abrir"), tr("Abrir con un solo clic"), d.singleClick) { on -> vm.setDesk { it.copy(singleClick = on) } },
        tick(2, 0, "", tr("Abrir en Luna los textos, los comprimidos y los documentos de Office"), s.openInLuna) { vm.setOpenInLuna(it) },
        tick(2, 0, tr("Pestañas"), tr("Recordar las pestañas al cerrar"), s.restoreTabs) { vm.setRestoreTabs(it) },
        tick(2, 0, tr("Papelera"), tr("Mover a la papelera al eliminar"), s.useTrash) { vm.setUseTrash(it) },
        combo(
            2, 0, tr("Caducidad de la papelera"), listOf(0, 7, 15, 30, 60, 90).map { it to if (it == 0) tr("Nunca") else plural(it, "día", "días") }, s.trashDays,
            note = tr("Lo que lleve más tiempo en ella se elimina para siempre."),
        ) { vm.setTrashDays(it) },

        button(3, 0, tr("Compartir este móvil"), tr("Servidor SFTP…"), tr("Para entrar en sus archivos desde el ordenador.")) { vm.open(Route.PhoneServer) },
        button(3, 0, tr("Servidores"), tr("Conectar a un servidor…")) { vm.open(Route.EditServer(null)) },
        button(3, 0, tr("Cifrado"), tr("Claves OpenPGP…"), tr("Las públicas de otras personas y las tuyas, para cifrar y descifrar como gpg")) { vm.open(Route.Keys) },
    )
}
