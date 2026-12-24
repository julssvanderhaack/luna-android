package io.github.julssvanderhaack.luna.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.julssvanderhaack.luna.remote.Found
import io.github.julssvanderhaack.luna.remote.Protocol
import io.github.julssvanderhaack.luna.remote.Server
import io.github.julssvanderhaack.luna.server.Knock
import io.github.julssvanderhaack.luna.server.ServerState
import io.github.julssvanderhaack.luna.server.SftpServerService
import io.github.julssvanderhaack.luna.server.Visit
import io.github.julssvanderhaack.luna.server.authorizedKeys
import io.github.julssvanderhaack.luna.settings.ServerConfig
import io.github.julssvanderhaack.luna.settings.Settings
import io.github.julssvanderhaack.luna.theme.LocalPalette
import io.github.julssvanderhaack.luna.theme.compose
import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.ui.desk.mono
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EditServerScreen(vm: MainViewModel, id: String?, found: Found? = null) {
    val context = LocalContext.current
    val original = remember(id) {
        id?.let { vm.luna.servers.find(it) }
            ?: found?.let { Server(name = it.name, host = it.host, port = it.port, user = it.user, protocol = it.protocol) }
            ?: Server()
    }
    var protocol by remember { mutableStateOf(original.protocol) }
    var share by remember { mutableStateOf(original.share) }
    var name by remember { mutableStateOf(original.name) }
    var host by remember { mutableStateOf(original.host) }
    var port by remember { mutableStateOf(original.port.toString()) }
    var user by remember { mutableStateOf(original.user) }
    var password by remember { mutableStateOf(original.password.orEmpty()) }
    var savePassword by remember { mutableStateOf(id == null || original.password != null) }
    var showPw by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf<Uri?>(null) }
    var keyName by remember { mutableStateOf(if (original.hasKey) tr("Clave guardada") else null) }
    var passphrase by remember { mutableStateOf(original.keyPassphrase.orEmpty()) }
    var startPath by remember { mutableStateOf(original.startPath) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            key = uri
            keyName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: tr("Clave")
        }
    }
    // SMB and FTP can go in as guest/anonymous; SMB needs the shared folder's name
    val valid = host.isNotBlank() && (user.isNotBlank() || protocol != Protocol.SFTP) && port.toIntOrNull() in 1..65535 &&
        (protocol != Protocol.SMB || share.isNotBlank())

    BackScaffold(
        if (id == null) tr("Nuevo servidor") else tr("Editar servidor"), vm::back,
        actions = {
            DialogButton(tr("Guardar"), enabled = valid) {
                vm.saveServer(
                    original.copy(
                        name = name.trim(), host = host.trim(), port = port.toInt(), user = user.trim(),
                        password = if (savePassword) password else null,
                        keyPassphrase = passphrase.ifEmpty { null },
                        hasKey = original.hasKey && keyName != null,
                        startPath = startPath.trim(),
                        protocol = protocol,
                        share = share.trim().trim('/', '\\'),
                    ),
                    key,
                )
                vm.back()
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(tr("Protocolo"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            OptionChips(Protocol.entries.map { it to it.label }, protocol) { p ->
                // the port follows the protocol unless you had typed your own
                if (port.toIntOrNull() == protocol.defaultPort) port = p.defaultPort.toString()
                protocol = p
            }
            Field(tr("Servidor (IP o nombre)"), host, { host = it }, KeyboardType.Uri)
            Field(tr("Puerto"), port, { port = it.filter(Char::isDigit) }, KeyboardType.Number)
            if (protocol == Protocol.SMB) Field(tr("Carpeta compartida (p. ej. Público)"), share, { share = it })
            Field(
                when (protocol) {
                    Protocol.SFTP -> tr("Usuario")
                    Protocol.SMB -> tr("Usuario (DOMINIO\\usuario; vacío = invitado)")
                    else -> tr("Usuario (vacío = anónimo)")
                },
                user, { user = it },
            )
            LunaField(
                password, { password = it }, Modifier.fillMaxWidth().padding(vertical = 4.dp), label = tr("Contraseña"), secret = !showPw,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailing = {
                    IconButton(onClick = { showPw = !showPw }) {
                        Icon(if (showPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (showPw) tr("Ocultar") else tr("Mostrar"))
                    }
                },
            )
            CheckLine(tr("Guardar la contraseña en el móvil (si no, la pide al conectar)"), savePassword) { savePassword = it }
            if (protocol == Protocol.SFTP) {
                Spacer(Modifier.height(8.dp))
                Text(tr("Clave privada (opcional)"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    tr("Copia al móvil tu ~/.ssh/id_ed25519 (o id_rsa) del PC y elígela aquí. Luna guarda una copia privada."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LunaButton(keyName ?: tr("Elegir archivo de clave")) { picker.launch(arrayOf("*/*")) }
                    if (keyName != null) DialogButton(tr("Quitar"), main = false) { key = null; keyName = null }
                }
                if (keyName != null) LunaField(
                    passphrase, { passphrase = it }, Modifier.fillMaxWidth().padding(vertical = 4.dp), label = tr("Frase de la clave (si tiene)"), secret = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
            if (protocol == Protocol.FTPS) Text(
                tr("FTP con TLS explícito (AUTH TLS), también para los datos. El FTP normal va sin cifrar: úsalo solo en tu red."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            Field(tr("Nombre (opcional)"), name, { name = it })
            Field(if (protocol == Protocol.SFTP) tr("Carpeta inicial (vacío = tu carpeta personal)") else tr("Carpeta inicial (vacío = la raíz)"), startPath, { startPath = it }, KeyboardType.Uri)
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, type: KeyboardType = KeyboardType.Text) {
    LunaField(
        value, onChange, Modifier.fillMaxWidth().padding(vertical = 4.dp), label = label,
        keyboard = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
    )
}

/**
 * Starts the server, asking first for what it can't do without: the local network, because since
 * Android 17 nobody gets in without that permission, and notifications, which is how you stop it.
 */
@Composable
fun rememberServerStarter(vm: MainViewModel): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { SftpServerService.start(context) }
    val network = rememberNetworkAsk(vm, refused = { SftpServerService.refuse(tr("sin el permiso de red local, Android no deja que nadie entre en el móvil")) }) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        else SftpServerService.start(context)
    }
    return { network(true) }
}

@Composable
fun PhoneServerScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val state by SftpServerService.state.collectAsStateWithLifecycle()
    val volumes by vm.volumes.collectAsStateWithLifecycle()
    val start = rememberServerStarter(vm)
    var cfg by remember { mutableStateOf<ServerConfig?>(null) }
    var dirty by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cfg = vm.serverConfig() }
    fun edit(c: ServerConfig) {
        cfg = c
        dirty = true
    }
    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sftp", text))
        vm.say(tr("Copiado"))
    }

    BackScaffold(
        tr("Servidor SFTP del móvil"), vm::back,
        actions = {
            DialogButton(tr("Guardar"), enabled = dirty && (cfg?.port ?: 0) in 1024..65535) {
                cfg?.let { vm.setServerConfig(it) }
                dirty = false
                if (state.running) vm.say(tr("Guardado. Detén y vuelve a iniciar el servidor para aplicarlo"))
            }
        },
    ) { pad ->
        val c = cfg ?: return@BackScaffold
        val portOk = c.port in 1024..65535
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                when {
                                    state.running -> tr("Activo")
                                    state.starting -> tr("Arrancando…")
                                    else -> tr("Detenido")
                                },
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                                color = if (state.running) LocalPalette.current.green.compose() else MaterialTheme.colorScheme.onSurface,
                            )
                            if (state.running) Text(
                                if (state.clients == 0) tr("Nadie conectado") else plural(state.clients, "conexión", "conexiones"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.running) LunaButton(tr("Detener"), danger = true) { SftpServerService.stop(context) }
                        else LunaButton(tr("Iniciar"), enabled = !state.starting && portOk) { if (dirty) { vm.setServerConfig(c); dirty = false }; start() }
                    }
                    state.error?.let { Text(tr("No se ha podido iniciar: %1", it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                    if (state.running) {
                        if (state.addresses.isEmpty()) Text(
                            tr("El móvil no está en ninguna red Wi-Fi. Conéctalo a la misma red que el PC."),
                            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp),
                        )
                        if (state.addresses.isNotEmpty()) {
                            Text(tr("Desde el PC (Nautilus, Luna o el gestor de archivos):"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                            state.addresses.forEach { ip -> CopyLine("sftp://${state.user}@$ip:${state.port}/", ::copy) }
                            Text(tr("Desde una terminal:"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                            state.addresses.forEach { ip -> CopyLine("sftp -P ${state.port} ${state.user}@$ip", ::copy) }
                        }
                        Text(tr("Huella del móvil (la verás al conectar la primera vez):"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                        Text(state.fingerprint, style = MaterialTheme.typography.bodySmall.mono())
                        Visits(state, ::copy)
                    }
                }
            }

            SectionTitle(tr("Acceso"), start = 0.dp)
            Field(tr("Usuario"), c.user, { edit(c.copy(user = it.filter { ch -> !ch.isWhitespace() })) })
            LunaField(
                c.password, { edit(c.copy(password = it)) }, Modifier.fillMaxWidth().padding(vertical = 4.dp), label = tr("Contraseña"), mono = true,
                trailing = {
                    Row {
                        IconButton(onClick = { copy(c.password) }) { Icon(Icons.Rounded.ContentCopy, tr("Copiar")) }
                        IconButton(onClick = { edit(c.copy(password = Settings.newPassword())) }) { Icon(Icons.Rounded.Refresh, tr("Nueva contraseña")) }
                    }
                },
            )
            LunaField(
                if (c.port == 0) "" else c.port.toString(), { edit(c.copy(port = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0)) },
                Modifier.fillMaxWidth().padding(vertical = 4.dp), label = tr("Puerto"), error = !portOk,
                // Android apps can't listen below 1024
                more = if (portOk) null else tr("Entre 1024 y 65535"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            LunaField(
                c.authorizedKeys, { edit(c.copy(authorizedKeys = it)) }, Modifier.fillMaxWidth().padding(vertical = 4.dp),
                label = tr("Claves públicas autorizadas (opcional)"), hint = "ssh-ed25519 AAAA… julss@pc", mono = true, lines = 3,
                more = if (c.authorizedKeys.isBlank()) tr("Pega el contenido de ~/.ssh/id_ed25519.pub del PC para entrar sin contraseña")
                else plural(authorizedKeys(c.authorizedKeys).size, "clave válida", "claves válidas"),
            )

            SectionTitle(tr("Qué ve el PC"), start = 0.dp)
            volumes.forEach { v -> RadioLine("${v.label} · ${v.path}", c.root == v.path) { edit(c.copy(root = v.path)) } }
            if (volumes.none { it.path == c.root }) RadioLine(c.root, true) {}
            SwitchRow(tr("Solo lectura"), tr("El PC puede ver y copiar, pero no cambiar ni borrar nada"), c.readOnly, inset = false) { edit(c.copy(readOnly = it)) }
            Text(
                tr("Solo SFTP: no hay terminal ni redirección de puertos. El servidor sigue activo con la pantalla apagada ") +
                    tr("hasta que lo detengas desde aquí o desde la notificación."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** Who has come to the server: from the PC it's often hard to tell why it doesn't let you in. */
@Composable
private fun Visits(state: ServerState, copy: (String) -> Unit) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Text(tr("Últimas conexiones:"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
    if (state.visits.isEmpty()) Text(
        tr("Todavía nadie. Si el PC se queda esperando y aquí no sale nada, no le llega el aviso: comprueba que los dos están en la misma red Wi-Fi y que no es una red de invitados."),
        style = MaterialTheme.typography.bodySmall, color = dim,
    )
    state.visits.forEach { v ->
        Text(
            buildAnnotatedString {
                append("${CLOCK.format(Date(v.time))}  ${v.who}  ")
                val color = when (v.knock) {
                    Knock.IN -> LocalPalette.current.green.compose()
                    Knock.CAME, Knock.LEFT -> dim
                    else -> MaterialTheme.colorScheme.error
                }
                withStyle(SpanStyle(color = color)) { append(v.says()) }
            },
            style = MaterialTheme.typography.bodySmall, color = dim, modifier = Modifier.padding(top = 2.dp),
        )
    }
    if (state.visits.any { it.knock == Knock.TURNED_BACK }) {
        Text(
            tr("Si el PC dice que la huella ha cambiado, es que recuerda otra para esta dirección. Para que la olvide:"),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
        )
        state.addresses.forEach { ip -> CopyLine("ssh-keygen -R '[$ip]:${state.port}'", copy) }
    }
}

private val CLOCK = SimpleDateFormat("HH:mm", Locale.ROOT)

private fun Visit.says(): String = when (knock) {
    Knock.CAME -> tr("conectando…")
    Knock.IN -> tr("dentro")
    Knock.LEFT -> tr("se ha ido")
    Knock.WRONG -> tr("el usuario («%1») o la contraseña no son correctos", detail)
    Knock.NO_KEY -> tr("no ha dado la contraseña, y su clave no está autorizada")
    Knock.TURNED_BACK -> tr("se ha ido sin probar la contraseña")
    Knock.NO_DEAL -> tr("no se han entendido: %1", detail.orEmpty().take(160))
}

@Composable
private fun CopyLine(text: String, copy: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium.mono(), modifier = Modifier.weight(1f))
        IconButton(onClick = { copy(text) }) { Icon(Icons.Rounded.ContentCopy, tr("Copiar")) }
    }
}
