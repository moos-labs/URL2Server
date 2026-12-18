package com.mooslabs.url2server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.concurrent.thread

object Engine {
    val speeds = ConcurrentHashMap<Long, Pair<Long, Long>>() // id -> (dlBps, ulBps)
    @Volatile var listener: (() -> Unit)? = null
    private val running = ConcurrentHashMap<Long, Thread>()
    private val flags = ConcurrentHashMap<Long, String>() // pause/cancel
    @Volatile private var anyPrioritized = false

    fun notifyChanged() { listener?.invoke() }

    fun start(ctx: Context, t: Transfer) {
        synchronized(running) { if (running.containsKey(t.id)) return
            running[t.id] = Thread.currentThread() }
        flags.remove(t.id)
        val th = thread(name = "transfer-${t.id}", priority = if (t.prioritized) Thread.MAX_PRIORITY else Thread.NORM_PRIORITY) {
            try { run(ctx.applicationContext, t.id) }
            finally { running.remove(t.id); speeds.remove(t.id); notifyChanged(); maybeStartQueued(ctx) }
        }
        synchronized(running) { running[t.id] = th }
    }
    fun pause(id: Long) { flags[id] = "pause" }
    fun cancel(id: Long) { flags[id] = "cancel" }
    fun isRunning(id: Long) = running.containsKey(id)

    fun maybeStartQueued(ctx: Context) {
        val store = Store(ctx)
        val all = store.transfers()
        val activeRunning = all.any { it.state == TState.RUNNING }
        if (activeRunning) return
        val next = all.filter { it.state == TState.QUEUED }.minByOrNull { it.startedAt } ?: return
        next.state = TState.RUNNING; store.saveTransfer(next)
        startService(ctx); start(ctx, next); notifyChanged()
    }

    fun startService(ctx: Context) {
        val i = Intent(ctx, TransferService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        } catch (e: Exception) {
            // Android 15+: dataSync FGS blocked from boot/background or 6h
            // ceiling exhausted. Fall back to expedited WorkManager, which
            // restarts transfers when allowed; state is persisted, resume
            // continues from server offset.
            ResumeWorker.enqueue(ctx)
        }
    }

    private class Paused : Exception()
    private class Cancelled : Exception()

    private fun checkFlag(id: Long) {
        when (flags[id]) { "pause" -> throw Paused(); "cancel" -> throw Cancelled() }
    }

    private fun filenameFrom(conn: HttpURLConnection): String =
        Paths.deriveFilename(conn.getHeaderField("Content-Disposition"), conn.url.path) {
            "download-${System.currentTimeMillis()}"
        }

    private fun openHttp(url: String, offset: Long): HttpURLConnection {
        var u = URL(url); var redirects = 0
        while (true) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000; c.readTimeout = 60000
            c.setRequestProperty("User-Agent", "URL2Server/1.0")
            if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
            val code = c.responseCode
            if (code in 301..308 && code != 304) {
                val loc = c.getHeaderField("Location") ?: throw IOException("Redirect without Location")
                c.disconnect(); u = URL(u, loc)
                if (++redirects > 10) throw IOException("Too many redirects")
                continue
            }
            if (code == 416 && offset > 0) return c // range beyond EOF: already complete
            if (code !in 200..299) { c.disconnect(); throw IOException("HTTP $code from source") }
            return c
        }
    }

    private fun run(ctx: Context, id: Long) {
        val store = Store(ctx)
        var attempt = 0
        while (true) {
            val t = store.transfer(id) ?: return
            val server = store.server(t.serverId)
            if (server == null) { fail(ctx, store, t, "Server deleted"); return }
            try {
                transferOnce(ctx, store, t, server)
                val done = store.transfer(id) ?: return
                done.state = TState.COMPLETED; done.error = ""
                if (done.totalSize > 0) { done.downloaded = done.totalSize; done.uploaded = done.totalSize }
                store.saveTransfer(done)
                Notifier.done(ctx, done)
                return
            } catch (e: Paused) {
                val cur = store.transfer(id) ?: return
                cur.state = TState.PAUSED; store.saveTransfer(cur); return
            } catch (e: Cancelled) {
                val cur = store.transfer(id) ?: return
                cleanup(ctx, cur, server)
                cur.state = TState.CANCELLED; store.saveTransfer(cur); return
            } catch (e: Exception) {
                attempt++
                val cur = store.transfer(id) ?: return
                if (flags[id] == "pause") { cur.state = TState.PAUSED; store.saveTransfer(cur); return }
                if (flags[id] == "cancel") {
                    cleanup(ctx, cur, server); cur.state = TState.CANCELLED; store.saveTransfer(cur); return
                }
                if (attempt >= 5) { fail(ctx, store, cur, e.message ?: "Failed"); return }
                cur.error = "Retry $attempt: ${e.message}"; store.saveTransfer(cur); notifyChanged()
                Thread.sleep(2000L * attempt * attempt)
            }
        }
    }

    private fun fail(ctx: Context, store: Store, t: Transfer, msg: String) {
        t.state = TState.FAILED; t.error = msg; store.saveTransfer(t)
        Notifier.failed(ctx, t, msg)
    }

    private fun cleanup(ctx: Context, t: Transfer, server: Server) {
        runCatching { File(ctx.filesDir, "dl-${t.id}.part").delete() }
        if (t.remotePath.isNotEmpty()) runCatching {
            val c = clientFor(server, ctx); c.delete(t.remotePath); c.close()
        }
    }

    private fun transferOnce(ctx: Context, store: Store, t: Transfer, server: Server) {
        val client = clientFor(server, ctx)
        try {
            // Per-operation resume detection.
            var resume = server.supportsResume
            if (resume == null) {
                resume = client.probe()
                server.supportsResume = resume; store.saveServer(server)
            }
            if (t.filename.isEmpty()) {
                val head = openHttp(t.url, 0)
                t.filename = filenameFrom(head)
                if (head.contentLengthLong > 0) t.totalSize = head.contentLengthLong
                head.disconnect()
                store.saveTransfer(t)
            }
            if (t.remotePath.isEmpty()) {
                t.remotePath = autoRename(client, server.path, t.filename)
                store.saveTransfer(t)
            }
            if (resume) streaming(ctx, store, t, server, client)
            else fallback(ctx, store, t, server, client)
        } finally { client.close() }
    }

    private fun streaming(ctx: Context, store: Store, t: Transfer, server: Server, client: ServerClient) {
        var offset = client.size(t.remotePath).coerceAtLeast(0)
        if (t.totalSize > 0 && offset >= t.totalSize) {
            t.downloaded = t.totalSize; t.uploaded = t.totalSize; store.saveTransfer(t); return
        }
        val conn = openHttp(t.url, offset)
        if (conn.responseCode == 416) { conn.disconnect()
            t.downloaded = offset; t.uploaded = offset; store.saveTransfer(t); return }
        if (offset > 0 && conn.responseCode == 200) offset = 0 // Range ignored: restart
        if (t.totalSize <= 0) {
            val len = conn.contentLengthLong
            if (len > 0) t.totalSize = len + offset
        }
        t.downloaded = offset; t.uploaded = offset; store.saveTransfer(t)
        val input = conn.inputStream
        val output = client.openWrite(t.remotePath, offset)
        try { pump(ctx, store, t, input, output, offset, both = true) }
        finally { runCatching { output.close() }; runCatching { input.close() }; conn.disconnect() }
    }

    private fun fallback(ctx: Context, store: Store, t: Transfer, server: Server, client: ServerClient) {
        val local = File(ctx.filesDir, "dl-${t.id}.part")
        var offset = if (local.exists()) local.length() else 0
        if (t.totalSize <= 0 || offset < t.totalSize) {
            if (t.totalSize > 0 && localFreeBytes(ctx.filesDir) < t.totalSize - offset)
                throw IOException("Not enough free space on phone for fallback download")
            val conn = openHttp(t.url, offset)
            if (offset > 0 && conn.responseCode == 200) { offset = 0; local.delete() }
            if (t.totalSize <= 0 && conn.contentLengthLong > 0) t.totalSize = conn.contentLengthLong + offset
            if (t.totalSize > 0 && localFreeBytes(ctx.filesDir) < t.totalSize - offset)
                throw IOException("Not enough free space on phone for fallback download")
            t.downloaded = offset; store.saveTransfer(t)
            val input = conn.inputStream
            val output = java.io.FileOutputStream(local, offset > 0)
            try { pump(ctx, store, t, input, output, offset, both = false) }
            finally { runCatching { output.close() }; runCatching { input.close() }; conn.disconnect() }
        }
        // Upload phase.
        t.uploaded = 0; store.saveTransfer(t)
        val input = local.inputStream()
        val output = client.openWrite(t.remotePath, 0)
        try { pump(ctx, store, t, input, output, 0, both = false, uploadPhase = true) }
        finally { runCatching { output.close() }; runCatching { input.close() } }
        local.delete()
    }

    private fun pump(ctx: Context, store: Store, t: Transfer, input: InputStream,
                     output: java.io.OutputStream, start: Long, both: Boolean,
                     uploadPhase: Boolean = false) {
        val buf = ByteArray(64 * 1024)
        var done = start
        var lastTime = System.currentTimeMillis(); var lastBytes = done
        var lastSave = 0L
        anyPrioritized = store.transfers().any { it.prioritized && it.state == TState.RUNNING }
        while (true) {
            checkFlag(t.id)
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            done += n
            // Prioritized transfers get max speed: throttle others while one is prioritized.
            if (!t.prioritized && anyPrioritized) Thread.sleep(30)
            val now = System.currentTimeMillis()
            if (now - lastTime >= 500) {
                val bps = (done - lastBytes) * 1000 / (now - lastTime)
                speeds[t.id] = if (uploadPhase) (0L to bps) else if (both) (bps to bps) else (bps to 0L)
                lastTime = now; lastBytes = done
                if (both) { t.downloaded = done; t.uploaded = done }
                else if (uploadPhase) t.uploaded = done else t.downloaded = done
                if (now - lastSave >= 2000) { store.saveTransfer(t); lastSave = now; anyPrioritized = store.transfers().any { it.prioritized && it.state == TState.RUNNING } }
                Notifier.progress(ctx, t)
                notifyChanged()
            }
        }
        output.flush()
        if (both) { t.downloaded = done; t.uploaded = done }
        else if (uploadPhase) t.uploaded = done else t.downloaded = done
        store.saveTransfer(t); notifyChanged()
    }
}

/**
 * Transfer sounds (Muhammad, 2026-12-18): short synthesized tones
 * bundled in res/raw (no external assets). Complete = ascending
 * celebratory arpeggio; Fail = descending sad tones. A third kind
 * Notification channels carry the sound (respect silent/DND and
 * per-channel user settings); in-app playback is the fallback when
 * notifications cannot alert, and also respects ringer mode.
 */
enum class SoundKind(val rawRes: Int, val channelId: String) {
    COMPLETE(R.raw.sound_complete, "complete_v2"),
    FAIL(R.raw.sound_fail, "fail_v2")
}

object Sounds {
    fun playInApp(ctx: Context, kind: SoundKind) {
        try {
            val am = ctx.getSystemService(android.media.AudioManager::class.java)
            if (am.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL) return
            val nm = ctx.getSystemService(NotificationManager::class.java)
            // Respect Do Not Disturb (priority/alarms-only/none filters).
            if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
            val afd = ctx.resources.openRawResourceFd(kind.rawRes) ?: return
            val mp = android.media.MediaPlayer()
            mp.setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setVolume(1f, 1f)
            mp.setOnCompletionListener { it.release() }
            mp.prepare(); mp.start()
        } catch (e: Exception) { /* sound is best-effort */ }
    }
}

object Notifier {
    const val CHANNEL = "transfers"
    fun ensure(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Transfers", NotificationManager.IMPORTANCE_LOW))
        // Channel sound/importance are immutable after creation. The v1
        // channels may have been created (in an intermediate release)
        // before/without their sound, which no later ensure() could fix
        // -- Muhammad heard no completion sound. v2 ids start clean;
        // delete the stale v1/alerts channels so Settings shows one set.
        nm.deleteNotificationChannel("alerts")
        nm.deleteNotificationChannel("complete_v1")
        nm.deleteNotificationChannel("fail_v1")
        for ((kind, name) in listOf(
            SoundKind.COMPLETE to "Transfer complete",
            SoundKind.FAIL to "Transfer failed")) {
            val ch = NotificationChannel(kind.channelId, name,
                NotificationManager.IMPORTANCE_HIGH)
            ch.enableVibration(true)
            ch.vibrationPattern = longArrayOf(0, 120, 80, 120)
            val uri = android.net.Uri.parse(
                "android.resource://${ctx.packageName}/${kind.rawRes}")
            ch.setSound(uri, android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            nm.createNotificationChannel(ch)
        }
    }
    /** Play in-app only when the notification itself cannot alert
     *  (permission off / channel silenced), avoiding double sound. */
    private fun maybePlayInApp(ctx: Context, kind: SoundKind) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val ch = nm.getNotificationChannel(kind.channelId)
        val canAlert = nm.areNotificationsEnabled() && ch != null &&
            ch.importance > NotificationManager.IMPORTANCE_LOW && ch.sound != null
        if (!canAlert) Sounds.playInApp(ctx, kind)
    }
    private fun openIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    /** ⟱/⟰ if the device font has them, else ↓/↑ (no tofu). */
    private fun notifText(t: Transfer): String {
        val p = android.graphics.Paint()
        return if (p.hasGlyph("⟱") && p.hasGlyph("⟰"))
            Fmt.notifProgress(t.downloaded, t.uploaded, t.totalSize)
        else "↓${Fmt.pct(t.downloaded, t.totalSize)} ↑${Fmt.pct(t.uploaded, t.totalSize)}"
    }
    /** Transfer whose progress notification IS the foreground-service
     *  notification (id 1): no separate generic "Transfers running"
     *  notification (Muhammad, 2026-12-18). Other transfers keep
     *  their own 1000+id progress notifications. */
    @Volatile var foregroundId: Long = -1L
    const val FOREGROUND_NOTIF_ID = 1

    fun progressNotification(ctx: Context, t: Transfer): Notification {
        val name = t.filename.ifEmpty { "Transferring…" }
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFF36E2C8.toInt())
            // avg% before filename: visible without expanding.
            .setContentTitle(Fmt.notifTitle(t.downloaded, t.uploaded,
                t.totalSize, name))
            .setSubText("URL2Server")
            .setContentText(notifText(t))
            .setProgress(100, Fmt.avgPct(t.downloaded, t.uploaded, t.totalSize),
                t.totalSize <= 0)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(openIntent(ctx)).build()
    }
    fun progress(ctx: Context, t: Transfer) {
        ensure(ctx)
        val id = if (t.id == foregroundId) FOREGROUND_NOTIF_ID
                 else 1000 + t.id.toInt()
        ctx.getSystemService(NotificationManager::class.java)
            .notify(id, progressNotification(ctx, t))
    }
    fun done(ctx: Context, t: Transfer) {
        ensure(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancel(1000 + t.id.toInt())
        maybePlayInApp(ctx, SoundKind.COMPLETE)
        nm.notify(2000 + t.id.toInt(), NotificationCompat.Builder(ctx, SoundKind.COMPLETE.channelId)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFF36E2C8.toInt())
            .setContentTitle("Transfer complete")
            .setContentText(t.filename)
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("${t.filename}\n${t.remotePath}"))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openIntent(ctx)).build())
    }
    fun failed(ctx: Context, t: Transfer, msg: String) {
        ensure(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancel(1000 + t.id.toInt())
        maybePlayInApp(ctx, SoundKind.FAIL)
        nm.notify(3000 + t.id.toInt(), NotificationCompat.Builder(ctx, SoundKind.FAIL.channelId)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFFD64545.toInt())
            .setContentTitle("Transfer failed: ${t.filename}")
            .setContentText(msg).setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(openIntent(ctx)).build())
    }
}

class TransferService : Service() {
    private var wake: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.ensure(this)
        // Foreground notification is the active transfer's own progress
        // notification, not a separate "Transfers running" one.
        val first = Store(this).transfers()
            .firstOrNull { it.state == TState.RUNNING }
        Notifier.foregroundId = first?.id ?: -1L
        val n: Notification = if (first != null)
            Notifier.progressNotification(this, first)
        else NotificationCompat.Builder(this, Notifier.CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFF36E2C8.toInt())
            .setContentTitle("URL2Server").setContentText("Transfers running")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(Notifier.FOREGROUND_NOTIF_ID, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(Notifier.FOREGROUND_NOTIF_ID, n)
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "URL2Server:transfer")
            .apply { setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L) }
        // Auto-resume anything that was running/queued (app death / restart).
        val store = Store(this)
        val all = store.transfers()
        all.filter { it.state == TState.RUNNING }.forEach { Engine.start(this, it) }
        if (all.none { it.state == TState.RUNNING }) Engine.maybeStartQueued(this)
        thread {
            while (true) {
                Thread.sleep(5000)
                val cur = Store(this).transfers()
                val running = cur.filter { it.state == TState.RUNNING }
                if (running.isEmpty()) {
                    Notifier.foregroundId = -1L
                    stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); break
                }
                if (running.none { it.id == Notifier.foregroundId }) {
                    // Foreground transfer finished; hand the slot (and
                    // its notification) to the next running transfer.
                    val next = running.first()
                    Notifier.foregroundId = next.id
                    getSystemService(NotificationManager::class.java).notify(
                        Notifier.FOREGROUND_NOTIF_ID,
                        Notifier.progressNotification(this, next))
                }
            }
        }
        return START_STICKY
    }
    // Android 15 dataSync 6h/24h ceiling: system calls this; stop within
    // seconds or crash. Transfers persist + resume from server offset;
    // expedited work restarts them when the budget resets / app foregrounded.
    override fun onTimeout(startId: Int, fgsType: Int) {
        ResumeWorker.enqueue(this)
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    override fun onDestroy() { runCatching { wake?.release() }; super.onDestroy() }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val all = Store(ctx).transfers()
        if (all.any { it.state == TState.RUNNING || it.state == TState.QUEUED })
            ResumeWorker.enqueue(ctx)
    }
}

/** Expedited work that (re)starts transfers. Legal from boot/background
 *  where a dataSync foreground service is not (Android 15+). */
class ResumeWorker(ctx: Context, params: androidx.work.WorkerParameters) :
    androidx.work.Worker(ctx, params) {
    override fun doWork(): Result {
        val store = Store(applicationContext)
        val all = store.transfers()
        val pending = all.filter { it.state == TState.RUNNING || it.state == TState.QUEUED }
        if (pending.isEmpty()) return Result.success()
        Engine.startService(applicationContext)
        pending.filter { it.state == TState.RUNNING }
            .forEach { Engine.start(applicationContext, it) }
        if (pending.none { it.state == TState.RUNNING })
            Engine.maybeStartQueued(applicationContext)
        return Result.success()
    }
    companion object {
        fun enqueue(ctx: Context) {
            val req = androidx.work.OneTimeWorkRequestBuilder<ResumeWorker>()
                .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                .build()
            androidx.work.WorkManager.getInstance(ctx).enqueueUniqueWork(
                "url2server-resume", androidx.work.ExistingWorkPolicy.KEEP, req)
        }
    }
}
