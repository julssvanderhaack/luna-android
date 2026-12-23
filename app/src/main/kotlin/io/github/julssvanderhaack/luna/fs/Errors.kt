package io.github.julssvanderhaack.luna.fs

import io.github.julssvanderhaack.luna.tr
import java.io.IOException

/** The whole chain of causes as one text: the useful code is often two exceptions down. */
private fun chain(x: Throwable) =
    generateSequence(x) { it.cause?.takeIf { c -> c !== it } }.take(6).joinToString(" ") { "${it.javaClass.simpleName} ${it.message.orEmpty()}" }

private fun has(text: String, vararg codes: String) = codes.any { Regex("(?<![A-Za-z_])${Regex.escape(it)}(?![A-Za-z_])").containsMatchIn(text) }

/** No space left, here or on the server: nothing else is going to fit either. */
fun isFull(x: Throwable): Boolean =
    has(chain(x), "ENOSPC", "No space left on device", "EDQUOT", "Disk quota exceeded", "STATUS_DISK_FULL", "SSH_FX_NO_SPACE_ON_FILESYSTEM", "SSH_FX_QUOTA_EXCEEDED")

/**
 * Why something failed, in words that go after «No se ha podido copiar «x»: ». Android
 * says «open failed: EACCES (Permission denied)» and every server has its own codes;
 * what isn't known is shown as it comes.
 */
fun reason(x: Throwable): String {
    val t = chain(x)
    return when {
        isFull(x) -> tr("no queda sitio")
        has(t, "EACCES", "EPERM", "Permission denied", "Operation not permitted", "AccessDeniedException", "SSH_FX_PERMISSION_DENIED", "STATUS_ACCESS_DENIED") ->
            tr("no hay permiso")
        has(t, "EROFS", "Read-only file system", "SSH_FX_WRITE_PROTECT") -> tr("la unidad es de solo lectura")
        has(t, "EFBIG", "File too large") -> tr("es demasiado grande para el formato de esta unidad")
        has(t, "ENOENT", "No such file or directory", "NoSuchFileException", "SSH_FX_NO_SUCH_FILE", "STATUS_OBJECT_NAME_NOT_FOUND", "STATUS_OBJECT_PATH_NOT_FOUND") ->
            tr("ya no está")
        has(t, "ENAMETOOLONG", "File name too long") -> tr("el nombre es demasiado largo")
        has(t, "ENOTEMPTY", "Directory not empty", "SSH_FX_DIR_NOT_EMPTY", "STATUS_DIRECTORY_NOT_EMPTY") -> tr("la carpeta no está vacía")
        has(t, "EIO", "ENODEV", "ENXIO", "ENOTCONN", "Input/output error", "Transport endpoint is not connected") ->
            tr("error de lectura o escritura: puede que la unidad se haya desconectado")
        has(t, "SocketTimeoutException", "ETIMEDOUT", "TimeoutException", "Connection timed out") -> tr("el servidor no responde")
        has(t, "ECONNRESET", "EPIPE", "ECONNREFUSED", "ENETUNREACH", "EHOSTUNREACH", "SocketException", "Connection reset", "Broken pipe", "TransportException", "ClosedChannelException", "EofException", "FTPConnectionClosedException") ->
            tr("se ha cortado la conexión")
        // FAT and exFAT refuse \ / : * ? " < > |
        has(t, "EINVAL", "Invalid argument", "EILSEQ") -> tr("esta unidad no admite ese nombre")
        else -> x.message?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()?.trimEnd('.') ?: x.javaClass.simpleName
    }
}

/** Ends the whole operation: the drive or the server is gone, or it's full, so trying the rest one by one is no use. */
internal class StopException(message: String) : IOException(message)
