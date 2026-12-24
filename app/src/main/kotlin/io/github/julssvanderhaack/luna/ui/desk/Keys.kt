package io.github.julssvanderhaack.luna.ui.desk

import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import io.github.julssvanderhaack.luna.fs.FileEntry
import io.github.julssvanderhaack.luna.fs.Paths
import io.github.julssvanderhaack.luna.fs.fold
import io.github.julssvanderhaack.luna.settings.DeskView
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.Loc
import io.github.julssvanderhaack.luna.ui.Route
import io.github.julssvanderhaack.luna.ui.homeDir
import io.github.julssvanderhaack.luna.ui.isFolder

/** Every shortcut of desktop mode and what it does, for «Atajos de teclado». The same ones as desktop Luna. */
val SHORTCUT_LIST = listOf(
    "Alt+←, Alt+→" to tr("Atrás y adelante"),
    "Alt+↑, Retroceso" to tr("Carpeta superior"),
    "Alt+Inicio" to tr("Carpeta personal"),
    "Ctrl+P" to tr("Ir a una carpeta"),
    "Ctrl+Mayús+P" to tr("Paleta de comandos"),
    "Ctrl+T, Ctrl+W" to tr("Pestaña nueva y cerrar pestaña"),
    "Ctrl+Mayús+T" to tr("Recuperar la última pestaña cerrada"),
    "Ctrl+Tab" to tr("Pestaña siguiente"),
    "Ctrl+N" to tr("Ventana nueva"),
    "F5, Ctrl+R" to tr("Actualizar"),
    "Ctrl+L, Alt+D" to tr("Escribir la ruta"),
    "Ctrl+F" to tr("Buscar archivos o texto"),
    "Espacio" to tr("Vista previa"),
    "a…z" to tr("Saltar al archivo que empieza así"),
    "Ctrl+H" to tr("Mostrar u ocultar archivos ocultos"),
    "Ctrl+1…6" to tr("Iconos, Compacta, Lista, Lista detallada, Árbol y Columnas"),
    "Ctrl++, Ctrl+−, Ctrl+rueda" to tr("Iconos más grandes y más pequeños"),
    "Mayús+F10, Menú" to tr("Menú de lo seleccionado"),
    "F2" to tr("Renombrar (en lote, con varios)"),
    "Supr" to tr("Mover a la papelera"),
    "Mayús+Supr" to tr("Eliminar definitivamente"),
    "Ctrl+C, Ctrl+X, Ctrl+V" to tr("Copiar, cortar y pegar"),
    "Ctrl+A" to tr("Seleccionar todo"),
    "Ctrl+Intro" to tr("Abrir en pestaña nueva"),
    "Ctrl+Mayús+I" to tr("Invertir la selección"),
    "Ctrl+Z, Ctrl+Y" to tr("Deshacer y rehacer"),
    "Ctrl+Mayús+N" to tr("Nueva carpeta"),
    "Ctrl+Mayús+C" to tr("Copiar la ruta"),
    "Alt+Intro" to tr("Propiedades"),
    "F3" to tr("Vista dividida"),
    "F6" to tr("Pasar al otro panel"),
    "F9" to tr("Barra lateral"),
    "Ctrl+D" to tr("Añadir la carpeta a marcadores"),
    "Ctrl+," to tr("Ajustes"),
)

/**
 * What the keys do in the window: the same as in desktop Luna. They come here before any
 * field or button gets them; true if they were for this.
 */
fun Desk.onKey(e: KeyEvent): Boolean {
    // an open menu or a dialog keeps the keyboard for itself
    if (e.action != KeyEvent.ACTION_DOWN || menus.open != null || actions.dialog != null) return false
    val ctrl = e.isCtrlPressed
    val shift = e.isShiftPressed
    val alt = e.isAltPressed
    if (e.keyCode == KeyEvent.KEYCODE_ESCAPE && !ctrl && !alt) return escape()
    if (overKeys?.invoke(e) == true) return true
    // what's over the window has its own keys
    if (ask != null || vm.stack.size > 1) return false
    if (e.keyCode == KeyEvent.KEYCODE_BACK) return pane.back.isNotEmpty().also { if (it && e.repeatCount == 0) back() }
    if (e.keyCode == KeyEvent.KEYCODE_FORWARD) return true.also { if (e.repeatCount == 0) forward() }
    if (shortcut(e.keyCode, ctrl, shift, alt)) return true
    if (typing > 0 || elsewhere) return false
    if (finder.active && side == Side.SEARCH && settings.desk.sidebar && finder.hits.isNotEmpty() && foundKey(e, ctrl, shift, alt)) return true
    return fileKey(e, ctrl, shift, alt)
}

/** One thing at a time, the last one first. In a field, it's for the field. */
private fun Desk.escape(): Boolean {
    when {
        drag.active -> drag.cancel()
        pathList != null -> pathList = null
        transfers -> closeTransfers()
        ask != null -> ask = null
        vm.stack.size > 1 -> vm.back()
        typing > 0 -> return false
        bands.any { it.active } -> bands.forEach { it.undo() }
        finder.active && finder.selected.isNotEmpty() -> {
            finder.pick(emptySet(), null)
            finder.active = false
        }
        pane.selected.isNotEmpty() -> pane.clear()
        vm.clip.value?.cut == true -> vm.clearClip()
    }
    // never on to Android, which would make a «back» of it and put Luna away
    return true
}

/** The ones that work everywhere, also while something is being typed. */
private fun Desk.shortcut(k: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): Boolean {
    val writing = typing > 0
    when {
        alt && !ctrl -> when (k) {
            KeyEvent.KEYCODE_DPAD_LEFT -> back()
            KeyEvent.KEYCODE_DPAD_RIGHT -> forward()
            KeyEvent.KEYCODE_DPAD_UP -> up()
            KeyEvent.KEYCODE_MOVE_HOME -> go(Loc.Local(homeDir))
            KeyEvent.KEYCODE_D -> typePath()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> properties()
            else -> return false
        }
        ctrl && shift -> when (k) {
            KeyEvent.KEYCODE_T -> vm.reopenTab()
            KeyEvent.KEYCODE_P -> ask = Ask.Palette
            KeyEvent.KEYCODE_TAB -> vm.stepTab(-1)
            KeyEvent.KEYCODE_N -> create(true)
            KeyEvent.KEYCODE_F -> search()
            KeyEvent.KEYCODE_C -> if (writing) return false else copyPath()
            KeyEvent.KEYCODE_Z -> if (writing) return false else vm.redo()
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS -> zoom(1)
            else -> return false
        }
        ctrl -> when (k) {
            KeyEvent.KEYCODE_T -> vm.newTab()
            KeyEvent.KEYCODE_N -> vm.newWindow?.invoke()
            KeyEvent.KEYCODE_W -> vm.closeTab(vm.tabIndex)
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_PAGE_DOWN -> vm.stepTab(1)
            KeyEvent.KEYCODE_PAGE_UP -> vm.stepTab(-1)
            KeyEvent.KEYCODE_R -> refresh()
            KeyEvent.KEYCODE_P -> ask = Ask.Jump
            KeyEvent.KEYCODE_L -> typePath()
            KeyEvent.KEYCODE_F -> search()
            KeyEvent.KEYCODE_H -> vm.setShowHidden(!settings.showHidden)
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_6 -> show(DeskView.entries[k - KeyEvent.KEYCODE_1])
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> zoom(1)
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> zoom(-1)
            KeyEvent.KEYCODE_Y -> if (writing) return false else vm.redo()
            KeyEvent.KEYCODE_D -> pane.loc.takeIf { it.isFolder && !vm.isFavorite(it) }?.let { vm.toggleFavorite(it) }
            KeyEvent.KEYCODE_COMMA -> vm.open(Route.Settings)
            else -> return false
        }
        shift -> return false
        else -> when (k) {
            KeyEvent.KEYCODE_F5 -> refresh()
            KeyEvent.KEYCODE_F3 -> split()
            KeyEvent.KEYCODE_F6 -> otherPane()
            KeyEvent.KEYCODE_F9 -> toggleSide()
            else -> return false
        }
    }
    return true
}

private fun stepOf(k: Int) = when (k) {
    KeyEvent.KEYCODE_DPAD_UP -> Step.UP
    KeyEvent.KEYCODE_DPAD_DOWN -> Step.DOWN
    KeyEvent.KEYCODE_DPAD_LEFT -> Step.LEFT
    KeyEvent.KEYCODE_DPAD_RIGHT -> Step.RIGHT
    KeyEvent.KEYCODE_MOVE_HOME -> Step.HOME
    KeyEvent.KEYCODE_MOVE_END -> Step.END
    KeyEvent.KEYCODE_PAGE_UP -> Step.PAGE_UP
    KeyEvent.KEYCODE_PAGE_DOWN -> Step.PAGE_DOWN
    else -> null
}

/** On the files of the folder. */
private fun Desk.fileKey(e: KeyEvent, ctrl: Boolean, shift: Boolean, alt: Boolean): Boolean {
    if (alt) return false
    val k = e.keyCode
    stepOf(k)?.let { return true.also { _ -> move(it, ctrl, shift) } }
    when {
        k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER -> open(newTab = ctrl)
        k == KeyEvent.KEYCODE_SPACE && ctrl -> pane.current?.let { pane.toggle(it) }
        k == KeyEvent.KEYCODE_SPACE && !shift && !typingName(e.eventTime) -> if (e.repeatCount == 0) preview()
        ctrl && shift -> if (k == KeyEvent.KEYCODE_I) invert() else return false
        ctrl -> when (k) {
            KeyEvent.KEYCODE_Z -> vm.undo()
            KeyEvent.KEYCODE_A -> selectAll()
            KeyEvent.KEYCODE_C -> copy(false)
            KeyEvent.KEYCODE_X -> copy(true)
            KeyEvent.KEYCODE_V -> paste()
            else -> return false
        }
        k == KeyEvent.KEYCODE_FORWARD_DEL -> trash(forever = shift)
        k == KeyEvent.KEYCODE_F10 && shift || k == KeyEvent.KEYCODE_MENU -> menus.at(currentSpot(), keyboard = true, build = itemMenu())
        k == KeyEvent.KEYCODE_F2 -> rename()
        k == KeyEvent.KEYCODE_DEL -> up()
        else -> {
            // typing jumps to the name that starts like that
            val c = e.unicodeChar
            if (c == 0 || c and android.view.KeyCharacterMap.COMBINING_ACCENT != 0 || Character.isISOControl(c)) return false
            jumpTo(String(Character.toChars(c)), e.eventTime)
        }
    }
    return true
}

/** Under the one the arrows are on, for its menu. */
private fun Desk.currentSpot(): Offset {
    val p = pane
    val at = p.spots[p.current ?: p.selected.firstOrNull()]?.takeIf { it.isAttached }?.boundsInWindow() ?: p.spots.values.firstOrNull { it.isAttached }?.boundsInWindow()
    return at?.let { Offset(it.left + 24, it.bottom - 6) } ?: Offset(window.center.x, window.center.y / 2)
}

/** The arrows and the rest: they pick, with Shift from where they started, and with Ctrl they only go round. */
fun Desk.move(step: Step, ctrl: Boolean, shift: Boolean) {
    val p = pane
    val s = sight(p)
    val rows = s.rows
    if (rows.isEmpty()) return
    val at = rows.indexOfFirst { it.path == p.current }
    if (at >= 0 && !ctrl && !shift && (step == Step.LEFT || step == Step.RIGHT)) {
        val e = rows[at]
        if (s.depths != null) return fold(p, s, at, e, step)
        if (s.columns) return cross(p, e, step)
    }
    // with nothing pointed at, the last one or the first
    val next = if (at < 0) (if (step == Step.END) rows.lastIndex else 0) else s.step(at, step)
    val path = rows[next].path
    when {
        shift -> p.pickTo(path, rows.map { it.path }, adding = ctrl)
        ctrl -> {
            p.walking = true
            p.current = path
        }
        else -> {
            p.pick(path)
            if (s.columns) p.openColumn(path, path.takeIf { rows[next].isDir })
        }
    }
    p.reveal++
}

/** In the tree: → unfolds, and ← folds or goes up to the folder it's in. */
private fun fold(p: Pane, s: Desk.Sight, at: Int, e: FileEntry, step: Step) {
    if (step == Step.RIGHT) {
        if (e.isDir && e.path !in p.expanded) p.toggleOpen(e.path, true)
    } else if (e.isDir && e.path in p.expanded) p.toggleOpen(e.path, false)
    else if (s.depths!![at] > 0) {
        p.pick(Paths.parent(e.path))
        p.reveal++
    }
}

/** In the columns: → goes into the folder, and ← back to it. */
private fun cross(p: Pane, e: FileEntry, step: Step) {
    if (step == Step.RIGHT) {
        if (!e.isDir) return
        p.openColumn(e.path, e.path)
        val first = p.kids[e.path]?.firstOrNull() ?: return
        p.pick(first.path)
        if (first.isDir) p.openColumn(first.path, first.path)
    } else {
        val folder = p.columns.lastOrNull { d -> p.kids[d]?.any { it.path == e.path } == true } ?: return
        p.pick(folder)
        p.openColumn(folder, folder)
    }
    p.reveal++
}

/** On what has been found, once one of them has been clicked. */
private fun Desk.foundKey(e: KeyEvent, ctrl: Boolean, shift: Boolean, alt: Boolean): Boolean {
    if (alt) return false
    val f = finder
    val list = f.picked()
    val root = f.root
    when (val k = e.keyCode) {
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> open(list, newTab = ctrl, where = root, among = f.entries())
        KeyEvent.KEYCODE_DPAD_UP -> f.step(-1, shift)
        KeyEvent.KEYCODE_DPAD_DOWN -> f.step(1, shift)
        KeyEvent.KEYCODE_PAGE_UP -> f.step(-10, shift)
        KeyEvent.KEYCODE_PAGE_DOWN -> f.step(10, shift)
        KeyEvent.KEYCODE_MOVE_HOME -> f.step(-f.hits.size, shift)
        KeyEvent.KEYCODE_MOVE_END -> f.step(f.hits.size, shift)
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> f.current?.let { f.fold(it, k == KeyEvent.KEYCODE_DPAD_LEFT) }
        KeyEvent.KEYCODE_SPACE -> if (e.repeatCount == 0) preview(list, root, f.entries())
        KeyEvent.KEYCODE_FORWARD_DEL -> trash(list, forever = shift, where = root)
        KeyEvent.KEYCODE_F2 -> rename(list, root, found = true)
        KeyEvent.KEYCODE_C -> if (ctrl) copy(false, list, root) else return false
        KeyEvent.KEYCODE_X -> if (ctrl) copy(true, list, root) else return false
        KeyEvent.KEYCODE_A -> if (ctrl) f.pick(f.entries().mapTo(HashSet()) { it.path }, f.current) else return false
        else -> return false
    }
    return true
}

// what has been typed to jump to a name, and when
private var typed = ""
private var typedAt = 0L

private fun typingName(now: Long) = typed.isNotEmpty() && now - typedAt < 1_000

/** To the next one that starts like what's being typed; the same letter again goes on to the next. */
private fun Desk.jumpTo(c: String, now: Long) {
    typed = if (typingName(now)) typed + c else c
    typedAt = now
    val rows = sight().rows
    if (rows.isEmpty()) return
    val same = typed.all { it.equals(typed[0], ignoreCase = true) }
    val wanted = fold(if (same) typed.take(1) else typed)
    val at = rows.indexOfFirst { it.path == pane.current }
    val from = if (same) at + 1 else maxOf(at, 0)
    val i = rows.indices.map { (from + it) % rows.size }.firstOrNull { fold(rows[it].name).startsWith(wanted) } ?: return
    pane.pick(rows[i].path)
    pane.reveal++
}
