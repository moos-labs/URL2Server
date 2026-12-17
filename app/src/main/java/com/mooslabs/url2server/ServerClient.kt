package com.mooslabs.url2server

import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import jcifs.smb.SmbFileOutputStream
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import java.security.MessageDigest
import java.security.PublicKey
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Properties

interface ServerClient {
    /** Connect + verify writable. Returns resume support. Throws with clear message. */
    fun probe(): Boolean
    fun exists(path: String): Boolean
    fun size(path: String): Long
    /** Open for writing at [offset] (0 = truncate/overwrite, >0 = append/resume). */
    fun openWrite(path: String, offset: Long): OutputStream
    fun delete(path: String)
    fun listDirs(path: String): List<String>
    fun close()
}

fun clientFor(s: Server, ctx: android.content.Context? = null): ServerClient = when (s.protocol) {
    Protocol.FTP -> FtpClient(s)
    Protocol.SMB -> SmbClient(s)
    Protocol.SFTP -> SftpClient(s, ctx)
    Protocol.WEBDAV -> WebDavClient(s)
}

fun joinPath(base: String, name: String): String = Paths.joinFile(base, name)

fun autoRename(client: ServerClient, dir: String, filename: String): String {
    var candidate = joinPath(dir, filename)
    if (!client.exists(candidate)) return candidate
    var i = 1
    while (true) {
        candidate = joinPath(dir, Paths.renamed(filename, i))
        if (!client.exists(candidate)) return candidate
        i++
    }
}

private fun friendly(e: Exception): IOException {
    var root: Throwable = e
    while (root.cause != null && root.cause !== root) root = root.cause!!
    val causeMsg = root.message?.takeIf { it.isNotBlank() && it != e.message }
    val m = (e.message ?: e.javaClass.simpleName) +
        (causeMsg?.let { " (cause: $it)" } ?: "")
    return IOException(when {
        m.contains("530") || m.contains("Login", true) || m.contains("auth", true) ||
            m.contains("Access is denied", true) || m.contains("401") || m.contains("403") ->
            "incorrect auth ($m)"
        m.contains("UnknownHost") || m.contains("timed out", true) ||
            m.contains("Connection refused", true) || m.contains("unreachable", true) ->
            "unreachable server ($m)"
        m.contains("550") || m.contains("Permission", true) || m.contains("not writable", true) ->
            "path not writable ($m)"
        else -> m
    }, e)
}

class FtpClient(private val s: Server) : ServerClient {
    private var ftp: FTPClient? = null
    private fun connect(): FTPClient {
        ftp?.let { if (it.isConnected) return it }
        val c = FTPClient()
        c.connectTimeout = 15000; c.defaultTimeout = 30000; c.dataTimeout = java.time.Duration.ofSeconds(60); c.controlKeepAliveTimeout = 30
        try {
            c.connect(s.host, s.port)
            if (!c.login(s.username.ifEmpty { "anonymous" }, s.password))
                throw IOException("530 Login incorrect")
            c.enterLocalPassiveMode()
            c.setFileType(FTP.BINARY_FILE_TYPE)
            c.bufferSize = 64 * 1024
        } catch (e: Exception) { throw friendly(e) }
        ftp = c; return c
    }
    override fun probe(): Boolean {
        val c = connect()
        val test = joinPath(s.path, ".url2server-probe")
        try {
            if (!c.storeFile(test, ByteArrayInputStream("probe".toByteArray())))
                throw IOException("550 not writable: ${c.replyString}")
            // Resume probe: append and check size grew.
            val ok = c.appendFile(test, ByteArrayInputStream("x".toByteArray())) &&
                size(test) == 6L
            c.deleteFile(test)
            return ok
        } catch (e: Exception) { runCatching { c.deleteFile(test) }; throw friendly(e) }
    }
    override fun exists(path: String): Boolean = size(path) >= 0 ||
        runCatching { connect().listFiles(path).isNotEmpty() }.getOrDefault(false)
    override fun size(path: String): Long {
        val c = connect()
        return try {
            val files = c.listFiles(path)
            if (files.size == 1 && !files[0].isDirectory) files[0].size else -1
        } catch (e: Exception) { -1 }
    }
    override fun openWrite(path: String, offset: Long): OutputStream {
        val c = connect()
        val out = try {
            if (offset > 0) { c.setRestartOffset(offset); c.storeFileStream(path) }
            else c.storeFileStream(path)
        } catch (e: Exception) { throw friendly(e) }
            ?: throw IOException("550 not writable: ${c.replyString}")
        return object : OutputStream() {
            override fun write(b: Int) = out.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun flush() = out.flush()
            override fun close() {
                out.close()
                if (!c.completePendingCommand()) throw IOException("FTP write failed: ${c.replyString}")
            }
        }
    }
    override fun delete(path: String) {
        if (!connect().deleteFile(path)) throw IOException("Delete failed: ${connect().replyString}")
    }
    override fun listDirs(path: String): List<String> =
        connect().listDirectories(path).map { it.name }.sorted()
    override fun close() { runCatching { ftp?.logout(); ftp?.disconnect() }; ftp = null }
}

class SmbClient(private val s: Server) : ServerClient {
    // Router Samba 3.0 is SMB1-only: SMB2 negotiation fails with
    // "Failed to connect: 0.0.0.0<00>/host". Try modern first, then
    // SMB1-only context. resolveOrder=DNS stops NetBIOS name lookups
    // for IP hosts; DFS/signing off for old Samba.
    private fun makeCtx(maxVersion: String): CIFSContext {
        val props = Properties().apply {
            setProperty("jcifs.smb.client.minVersion", "SMB1")
            setProperty("jcifs.smb.client.maxVersion", maxVersion)
            setProperty("jcifs.resolveOrder", "DNS")
            setProperty("jcifs.smb.client.dfs.disabled", "true")
            setProperty("jcifs.smb.client.port139.enabled", "true")
            setProperty("jcifs.smb.client.signingPreferred", "false")
            setProperty("jcifs.smb.client.ipcSigningEnforced", "false")
            setProperty("jcifs.smb.client.disablePlainTextPasswords", "false")
            setProperty("jcifs.smb.client.responseTimeout", "30000")
            setProperty("jcifs.smb.client.soTimeout", "60000")
            setProperty("jcifs.smb.client.connTimeout", "15000")
        }
        val base = BaseContext(PropertyConfiguration(props))
        return if (s.username.isEmpty()) base.withAnonymousCredentials()
        else base.withCredentials(NtlmPasswordAuthenticator(null, s.username, s.password))
    }
    private var ctx: CIFSContext? = null
    private fun contexts(): List<CIFSContext> =
        ctx?.let { listOf(it) } ?: listOf(makeCtx("SMB311"), makeCtx("SMB1"))

    private fun file(c: CIFSContext, path: String, isDir: Boolean): SmbFile =
        SmbFile(Paths.smbUrl(s.host, s.port, path, isDir), c)

    /** Run [op], falling back to SMB1-only context on negotiation failure. */
    private fun <T> withCtx(op: (CIFSContext) -> T): T {
        var last: Exception? = null
        for (c in contexts()) {
            try { val r = op(c); ctx = c; return r }
            catch (e: Exception) {
                last = e
                val m = e.message ?: ""
                val negotiable = m.contains("not compatible", true) ||
                    m.contains("Failed to connect", true) ||
                    m.contains("negotiat", true)
                if (!negotiable || ctx != null) throw friendly(e)
            }
        }
        throw friendly(last ?: IOException("SMB connect failed"))
    }

    override fun probe(): Boolean {
        val test = joinPath(s.path, ".url2server-probe")
        return withCtx { c ->
            SmbFileOutputStream(file(c, test, false)).use { it.write("probe".toByteArray()) }
            val ok = try {
                SmbFileOutputStream(file(c, test, false), true).use { it.write("x".toByteArray()) }
                file(c, test, false).length() == 6L
            } catch (e: Exception) { false }
            runCatching { file(c, test, false).delete() }
            ok
        }
    }
    override fun exists(path: String): Boolean =
        runCatching { withCtx { file(it, path, false).exists() } }.getOrDefault(false)
    override fun size(path: String): Long = runCatching {
        withCtx { c -> val f = file(c, path, false)
            if (f.exists() && !f.isDirectory) f.length() else -1 }
    }.getOrDefault(-1)
    override fun openWrite(path: String, offset: Long): OutputStream =
        withCtx { SmbFileOutputStream(file(it, path, false), offset > 0) }
    override fun delete(path: String) { withCtx { file(it, path, false).delete() } }
    override fun listDirs(path: String): List<String> = withCtx { c ->
        file(c, path, true).listFiles().filter { it.isDirectory }
            .map { it.name.trimEnd('/') }.sorted()
    }
    override fun close() { runCatching { ctx?.close() }; ctx = null }
}

class SftpClient(private val s: Server, private val appCtx: android.content.Context? = null) : ServerClient {
    private var ssh: SSHClient? = null
    private fun connect(): SSHClient {
        ssh?.let { if (it.isConnected) return it }
        val c = SSHClient()
        c.addHostKeyVerifier(TofuVerifier(appCtx, s.host, s.port))
        c.connectTimeout = 15000; c.timeout = 60000
        try {
            c.connect(s.host, s.port)
            c.authPassword(s.username, s.password)
        } catch (e: Exception) { throw friendly(e) }
        ssh = c; return c
    }
    override fun probe(): Boolean {
        val test = joinPath(s.path, ".url2server-probe")
        try {
            openWrite(test, 0).use { it.write("probe".toByteArray()) }
            val ok = try {
                openWrite(test, 5).use { it.write("x".toByteArray()) }
                size(test) == 6L
            } catch (e: Exception) { false }
            runCatching { delete(test) }
            return ok
        } catch (e: Exception) { runCatching { delete(test) }; throw friendly(e) }
    }
    override fun exists(path: String): Boolean = runCatching {
        connect().newSFTPClient().use { it.statExistence(path) != null }
    }.getOrDefault(false)
    override fun size(path: String): Long = runCatching {
        connect().newSFTPClient().use { it.stat(path).size }
    }.getOrDefault(-1)
    override fun openWrite(path: String, offset: Long): OutputStream {
        val sftp = connect().newSFTPClient()
        val modes = if (offset > 0) setOf(OpenMode.WRITE, OpenMode.APPEND, OpenMode.CREAT)
            else setOf(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)
        val remote = try { sftp.open(path, modes) } catch (e: Exception) { throw friendly(e) }
        val raw = remote.RemoteFileOutputStream(offset)
        return object : OutputStream() {
            override fun write(b: Int) = raw.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = raw.write(b, off, len)
            override fun flush() = raw.flush()
            override fun close() { raw.close(); remote.close(); sftp.close() }
        }
    }
    override fun delete(path: String) {
        try { connect().newSFTPClient().use { it.rm(path) } } catch (e: Exception) { throw friendly(e) }
    }
    override fun listDirs(path: String): List<String> = try {
        connect().newSFTPClient().use { c ->
            c.ls(path).filter { it.isDirectory }.map { it.name }.sorted()
        }
    } catch (e: Exception) { throw friendly(e) }
    override fun close() { runCatching { ssh?.disconnect() }; ssh = null }
}

class WebDavClient(private val s: Server) : ServerClient {
    private fun url(path: String): URL {
        val p = (if (path.startsWith("/")) path else "/$path").split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val scheme = if (s.port == 443) "https" else "http"
        return URL("$scheme://${s.host}:${s.port}$p")
    }
    private fun conn(path: String, method: String): HttpURLConnection {
        val c = url(path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000; c.readTimeout = 60000
        if (s.username.isNotEmpty()) {
            val auth = android.util.Base64.encodeToString(
                "${s.username}:${s.password}".toByteArray(), android.util.Base64.NO_WRAP)
            c.setRequestProperty("Authorization", "Basic $auth")
        }
        return c
    }
    override fun probe(): Boolean {
        val test = joinPath(s.path, ".url2server-probe")
        try {
            openWrite(test, 0).use { it.write("probe".toByteArray()) }
            runCatching { delete(test) }
            return false // WebDAV PUT has no standard append/resume -> fallback route
        } catch (e: Exception) { throw friendly(e) }
    }
    override fun exists(path: String): Boolean = runCatching {
        val c = conn(path, "HEAD"); val code = c.responseCode; c.disconnect(); code in 200..299
    }.getOrDefault(false)
    override fun size(path: String): Long = runCatching {
        val c = conn(path, "HEAD"); val len = c.contentLengthLong; c.disconnect(); len
    }.getOrDefault(-1)
    override fun openWrite(path: String, offset: Long): OutputStream {
        if (offset > 0) throw IOException("WebDAV does not support resume")
        val c = conn(path, "PUT")
        c.doOutput = true
        c.setChunkedStreamingMode(64 * 1024)
        val raw = try { c.outputStream } catch (e: Exception) { throw friendly(e) }
        return object : OutputStream() {
            override fun write(b: Int) = raw.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = raw.write(b, off, len)
            override fun flush() = raw.flush()
            override fun close() {
                raw.close()
                val code = c.responseCode
                if (code !in 200..299) throw IOException(
                    if (code == 401 || code == 403) "incorrect auth (HTTP $code)"
                    else "not writable (HTTP $code)")
                c.disconnect()
            }
        }
    }
    override fun delete(path: String) {
        val c = conn(path, "DELETE"); val code = c.responseCode; c.disconnect()
        if (code !in 200..299 && code != 404) throw IOException("Delete failed (HTTP $code)")
    }
    override fun listDirs(path: String): List<String> {
        val c = conn(path, "PROPFIND")
        c.setRequestProperty("Depth", "1")
        val code = c.responseCode
        if (code !in 200..299) { c.disconnect(); throw IOException("PROPFIND failed (HTTP $code)") }
        val body = c.inputStream.bufferedReader().readText(); c.disconnect()
        val hrefs = Regex("<[^>]*href[^>]*>([^<]+)</[^>]*href>", RegexOption.IGNORE_CASE)
            .findAll(body).map { it.groupValues[1] }.toList()
        return hrefs.drop(1).filter { it.endsWith("/") }
            .map { java.net.URLDecoder.decode(it.trimEnd('/').substringAfterLast('/'), "UTF-8") }
            .filter { it.isNotEmpty() }.sorted()
    }
    override fun close() {}
}

fun localFreeBytes(dir: File): Long = dir.usableSpace

/** Trust-on-first-use host key pinning (issue #8). First key seen for
 *  host:port is stored; a changed key is rejected. */
class TofuVerifier(private val ctx: android.content.Context?,
                   private val host: String, private val port: Int) : HostKeyVerifier {
    override fun verify(hostname: String?, port: Int, key: PublicKey): Boolean {
        val fp = MessageDigest.getInstance("SHA-256").digest(key.encoded)
            .joinToString(":") { "%02x".format(it) }
        val prefs = ctx?.getSharedPreferences("sftp_hostkeys", android.content.Context.MODE_PRIVATE)
            ?: return true
        val id = "$host:$port"
        val stored = prefs.getString(id, null)
        return if (stored == null) { prefs.edit().putString(id, fp).apply(); true }
               else stored == fp
    }
    override fun findExistingAlgorithms(hostname: String?, port: Int): List<String> = emptyList()
}
