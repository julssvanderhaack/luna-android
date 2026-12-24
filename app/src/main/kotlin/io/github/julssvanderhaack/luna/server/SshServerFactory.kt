package io.github.julssvanderhaack.luna.server

import io.github.julssvanderhaack.luna.tr
import io.github.julssvanderhaack.luna.settings.ServerConfig
import org.apache.sshd.common.AttributeRepository
import org.apache.sshd.common.SshException
import org.apache.sshd.common.config.keys.AuthorizedKeyEntry
import org.apache.sshd.common.config.keys.PublicKeyEntryResolver
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory
import org.apache.sshd.common.kex.KexProposalOption
import org.apache.sshd.common.session.Session
import org.apache.sshd.common.session.SessionListener
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.password.PasswordAuthenticator
import org.apache.sshd.server.auth.pubkey.KeySetPublickeyAuthenticator
import org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.session.ServerSession
import org.apache.sshd.sftp.server.FileHandle
import org.apache.sshd.sftp.server.Handle
import org.apache.sshd.sftp.server.SftpEventListener
import org.apache.sshd.sftp.server.SftpSubsystemFactory
import java.io.File
import java.io.IOException
import java.nio.file.CopyOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.PublicKey

/**
 * The SFTP-only server behind [SftpServerService], kept apart from the
 * Android service so the JVM tests run the very same configuration.
 * [knock] hears about everyone who comes to the door.
 */
fun buildSshServer(cfg: ServerConfig, hostKey: File, knock: ((Session, Knock, String?) -> Unit)? = null): SshServer =
    SshServer.setUpDefaultServer().apply {
        port = cfg.port
        keyPairProvider = SimpleGeneratorHostKeyProvider(hostKey.toPath())
        passwordAuthenticator = PasswordAuthenticator { u, p, s ->
            (u == cfg.user && cfg.password.isNotEmpty() && p == cfg.password).also { ok ->
                s.setAttribute(TRIED, true)
                if (!ok) knock?.invoke(s, Knock.WRONG, u)
            }
        }
        val keys = authorizedKeys(cfg.authorizedKeys).takeIf { it.isNotEmpty() }?.let { KeySetPublickeyAuthenticator("luna", it) }
        publickeyAuthenticator = PublickeyAuthenticator { u, k, s ->
            // a client offers all the keys it has before asking for the password: that's no news
            (u == cfg.user && keys?.authenticate(u, k, s) == true).also { if (!it) s.setAttribute(NO_KEY, true) }
        }
        keyboardInteractiveAuthenticator = null
        fileSystemFactory = VirtualFileSystemFactory(File(cfg.root).toPath())
        subsystemFactories = listOf(SftpSubsystemFactory.Builder().build().also { if (cfg.readOnly) it.addSftpEventListener(ReadOnly) })
        knock?.let { addSessionListener(Doorman(it)) }
    }

/** What can happen with somebody who comes to the server. */
enum class Knock {
    /** Only the connection: nobody has got in yet. */
    CAME,
    IN,
    /** The user or the password isn't right. */
    WRONG,
    /** Gone after being in. */
    LEFT,
    /** Gone after offering only keys that aren't on the list. */
    NO_KEY,
    /** Gone before even trying, which is what a PC does when it remembers another host key for this address. */
    TURNED_BACK,
    /** Gone because the two programs didn't get to understand each other. */
    NO_DEAL,
}

private val TRIED = AttributeRepository.AttributeKey<Boolean>()
private val NO_KEY = AttributeRepository.AttributeKey<Boolean>()
private val INSIDE = AttributeRepository.AttributeKey<Boolean>()
private val TROUBLE = AttributeRepository.AttributeKey<String>()

private class Doorman(private val knock: (Session, Knock, String?) -> Unit) : SessionListener {
    override fun sessionCreated(session: Session) = knock(session, Knock.CAME, null)

    override fun sessionEvent(session: Session, event: SessionListener.Event) {
        if (event != SessionListener.Event.Authenticated) return
        session.setAttribute(INSIDE, true)
        knock(session, Knock.IN, null)
    }

    override fun sessionNegotiationEnd(
        session: Session, clientProposal: MutableMap<KexProposalOption, String>?, serverProposal: MutableMap<KexProposalOption, String>?,
        negotiatedOptions: MutableMap<KexProposalOption, String>?, reason: Throwable?,
    ) = trouble(session, reason)

    override fun sessionException(session: Session, t: Throwable) = trouble(session, t)

    private fun trouble(session: Session, t: Throwable?) {
        // hanging up isn't a problem of understanding
        if (t == null || t !is SshException && t is IOException || session.getAttribute(TROUBLE) != null) return
        session.setAttribute(TROUBLE, t.message ?: t.javaClass.simpleName)
    }

    override fun sessionClosed(session: Session) {
        val trouble = session.getAttribute(TROUBLE)
        when {
            session.getAttribute(INSIDE) == true -> knock(session, Knock.LEFT, null)
            // that's been said already
            session.getAttribute(TRIED) == true -> {}
            session.getAttribute(NO_KEY) == true -> knock(session, Knock.NO_KEY, null)
            trouble != null -> knock(session, Knock.NO_DEAL, trouble)
            else -> knock(session, Knock.TURNED_BACK, null)
        }
    }
}

/** Parses pasted authorized_keys text one line at a time, so a bad line doesn't lose the good ones. */
fun authorizedKeys(text: String): List<PublicKey> = text.lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith('#') }
    .mapNotNull { line ->
        runCatching {
            AuthorizedKeyEntry.parseAuthorizedKeyEntry(line, null)?.resolvePublicKey(null, PublicKeyEntryResolver.IGNORING)
        }.getOrNull()
    }
    .toList()

/** Refuses anything that would change a file when the server is read-only. */
private object ReadOnly : SftpEventListener {
    private fun no(): Nothing = throw IOException(tr("Servidor de solo lectura"))
    override fun opening(session: ServerSession, remoteHandle: String, localHandle: Handle) {
        if (localHandle is FileHandle) {
            val o = localHandle.openOptions
            if (StandardOpenOption.WRITE in o || StandardOpenOption.APPEND in o || StandardOpenOption.CREATE in o) no()
        }
    }
    override fun creating(session: ServerSession, path: Path, attrs: MutableMap<String, *>) = no()
    override fun moving(session: ServerSession, srcPath: Path, dstPath: Path, opts: MutableCollection<CopyOption>) = no()
    override fun removing(session: ServerSession, path: Path, isDirectory: Boolean) = no()
    override fun linking(session: ServerSession, source: Path, target: Path, symLink: Boolean) = no()
    override fun modifyingAttributes(session: ServerSession, path: Path, attrs: MutableMap<String, *>) = no()
}
