package com.mooslabs.url2server

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class Protocol(val label: String, val defaultPort: Int) {
    FTP("FTP", 21), SMB("SMB", 445), SFTP("SFTP", 22), WEBDAV("WebDAV", 80)
}

data class Server(
    var id: Long = 0, var name: String = "", var protocol: Protocol = Protocol.FTP,
    var host: String = "", var port: Int = 21, var username: String = "",
    var password: String = "", var path: String = "/",
    var supportsResume: Boolean? = null
) {
    fun displayPath(): String = "${protocol.label.lowercase()}://$host:$port${Paths.normalizeDir(path)}"
}

enum class TState { QUEUED, RUNNING, PAUSED, COMPLETED, CANCELLED, FAILED }

data class Transfer(
    var id: Long = 0, var url: String = "", var serverId: Long = 0,
    var filename: String = "", var remotePath: String = "",
    var totalSize: Long = -1, var downloaded: Long = 0, var uploaded: Long = 0,
    var state: TState = TState.QUEUED, var prioritized: Boolean = false,
    var startedAt: Long = System.currentTimeMillis(), var error: String = "",
    var queuePos: Int = 0
)

object Crypto {
    private const val ALIAS = "url2server_pw"
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }
    fun decrypt(enc: String): String {
        if (enc.isEmpty() || !enc.contains(":")) return ""
        return try {
            val (iv, data) = enc.split(":", limit = 2)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(data, Base64.NO_WRAP)))
        } catch (e: Exception) { "" }
    }
}

class Store(ctx: Context) : SQLiteOpenHelper(ctx, "url2server.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE servers(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT,protocol TEXT,host TEXT,port INTEGER,username TEXT,password TEXT,path TEXT,resume INTEGER)")
        db.execSQL("CREATE TABLE transfers(id INTEGER PRIMARY KEY AUTOINCREMENT,url TEXT,serverId INTEGER,filename TEXT,remotePath TEXT,totalSize INTEGER,downloaded INTEGER,uploaded INTEGER,state TEXT,prio INTEGER,startedAt INTEGER,error TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    fun saveServer(s: Server): Long {
        val v = ContentValues().apply {
            put("name", s.name); put("protocol", s.protocol.name); put("host", s.host)
            put("port", s.port); put("username", s.username)
            put("password", Crypto.encrypt(s.password)); put("path", s.path)
            put("resume", s.supportsResume?.let { if (it) 1 else 0 })
        }
        return if (s.id == 0L) writableDatabase.insert("servers", null, v)
        else { writableDatabase.update("servers", v, "id=?", arrayOf(s.id.toString())); s.id }
    }
    fun servers(): List<Server> {
        val out = mutableListOf<Server>()
        readableDatabase.rawQuery("SELECT * FROM servers ORDER BY name", null).use { c ->
            while (c.moveToNext()) out.add(Server(
                c.getLong(0), c.getString(1) ?: "", Protocol.valueOf(c.getString(2)),
                c.getString(3) ?: "", c.getInt(4), c.getString(5) ?: "",
                Crypto.decrypt(c.getString(6) ?: ""), c.getString(7) ?: "/",
                if (c.isNull(8)) null else c.getInt(8) == 1))
        }
        return out
    }
    fun server(id: Long): Server? = servers().firstOrNull { it.id == id }
    fun deleteServer(id: Long) = writableDatabase.delete("servers", "id=?", arrayOf(id.toString()))

    fun saveTransfer(t: Transfer): Long {
        val v = ContentValues().apply {
            put("url", t.url); put("serverId", t.serverId); put("filename", t.filename)
            put("remotePath", t.remotePath); put("totalSize", t.totalSize)
            put("downloaded", t.downloaded); put("uploaded", t.uploaded)
            put("state", t.state.name); put("prio", if (t.prioritized) 1 else 0)
            put("startedAt", t.startedAt); put("error", t.error)
        }
        return if (t.id == 0L) writableDatabase.insert("transfers", null, v)
        else { writableDatabase.update("transfers", v, "id=?", arrayOf(t.id.toString())); t.id }
    }
    fun transfers(): List<Transfer> {
        val out = mutableListOf<Transfer>()
        readableDatabase.rawQuery("SELECT * FROM transfers ORDER BY startedAt", null).use { c ->
            while (c.moveToNext()) out.add(Transfer(
                c.getLong(0), c.getString(1) ?: "", c.getLong(2), c.getString(3) ?: "",
                c.getString(4) ?: "", c.getLong(5), c.getLong(6), c.getLong(7),
                TState.valueOf(c.getString(8)), c.getInt(9) == 1, c.getLong(10), c.getString(11) ?: ""))
        }
        return out
    }
    fun transfer(id: Long): Transfer? = transfers().firstOrNull { it.id == id }
    fun deleteTransfer(id: Long) = writableDatabase.delete("transfers", "id=?", arrayOf(id.toString()))
}

object Fmt {
    fun size(b: Long): String = when {
        b < 0 -> "?"
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> "%.1f KB".format(b / 1024.0)
        b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
        else -> "%.2f GB".format(b / 1073741824.0)
    }
    fun speed(bps: Long): String = size(bps) + "/s"
    fun pct(done: Long, total: Long): String =
        if (total > 0) "${(done * 100 / total).coerceIn(0, 100)}%" else "—%"
    /** Bar right side: transferred amount + direction arrow only. */
    fun barRight(done: Long, upload: Boolean): String =
        "${size(done)} ${if (upload) "⟰" else "⟱"}"
    /** Notification progress: "⟱% ⟰%" percent only (Muhammad, 2026-12-18). */
    fun notifProgress(downloaded: Long, uploaded: Long, total: Long): String =
        "⟱${pct(downloaded, total)} ⟰${pct(uploaded, total)}"
    /** Average percent (down+up)/2 for the notification title, so
     *  progress is visible without expanding (Muhammad, 2026-12-18). */
    fun avgPct(downloaded: Long, uploaded: Long, total: Long): Int =
        if (total > 0) (((downloaded + uploaded) * 100 / (2 * total))
            .coerceIn(0, 100)).toInt() else 0
    fun notifTitle(downloaded: Long, uploaded: Long, total: Long,
                   filename: String): String =
        if (total > 0) "${avgPct(downloaded, uploaded, total)}% $filename"
        else filename
}
