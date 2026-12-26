package com.narzalcaide.timelog

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * A start or stop tapped on the widget, the notification, Quick Settings or an app icon shortcut, without opening the app.
 * It keeps the time of the tap ([at], also its ID), so the log starts then and not when it got through.
 * Same format as the iPhone app and POST /tl/queue.
 */
data class Tap(val kind: String, val tile: String?, val at: Long, val sent: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("kind", kind).put("tile", tile ?: JSONObject.NULL)
        .put("kasabay", JSONArray()).put("at", at).put("sent", sent)

    companion object {
        const val START = "start"
        const val STOP = "stop"

        fun list(json: String?): List<Tap> = try {
            val a = JSONArray(json ?: "[]")
            (0 until a.length()).map { a.getJSONObject(it) }
                .map { Tap(it.getString("kind"), if (it.isNull("tile")) null else it.getString("tile"), it.getLong("at"), it.optBoolean("sent")) }
        } catch (_: JSONException) {
            emptyList()
        }

        fun json(list: List<Tap>) = JSONArray(list.map { it.toJson() }).toString()

        /** The server has these. The newest one stays until the page has seen it, so the app never opens on the old tile. */
        fun markSent(list: List<Tap>, done: Set<Long>): List<Tap> {
            val marked = list.map { if (it.at in done) it.copy(sent = true) else it }
            val newest = marked.filter { it.sent }.maxOfOrNull { it.at }
            return marked.filter { !it.sent || it.at == newest }
        }
    }
}

/** Taps wait here until the page says they're in the logs, so none is lost offline or when the app is closed. */
object TapQueue {
    private const val KEY = "taps"
    private const val ACCOUNT = "account"   // the page is signed in. Stays when only the token is gone (expired).
    private fun prefs(c: Context) = c.getSharedPreferences(PhoneToken.PREFS, Context.MODE_PRIVATE)

    @Synchronized fun load(c: Context): List<Tap> = Tap.list(prefs(c).getString(KEY, null))

    // commit, not apply: Android may stop the app right after a tap.
    @Synchronized private fun change(c: Context, f: (List<Tap>) -> List<Tap>) {
        prefs(c).edit().putString(KEY, Tap.json(f(load(c)))).commit()
    }

    @Synchronized fun add(c: Context, kind: String, tile: String?): Tap {
        val last = load(c).maxOfOrNull { it.at } ?: 0
        val now = System.currentTimeMillis()
        val tap = Tap(kind, tile, if (last - now in 0..999) last + 1 else now)   // two taps never share a time
        change(c) { it + tap }
        return tap
    }

    fun markSent(c: Context, done: Set<Long>) = change(c) { Tap.markSent(it, done) }
    fun remove(c: Context, done: Set<Long>) = change(c) { list -> list.filter { it.at !in done } }

    /**
     * No account on the page. If there was one, its taps go with it, so they never end up in the next account's logs.
     * A guest's taps stay: the page logs them.
     */
    @Synchronized fun signedOut(c: Context) {
        PhoneToken.delete(c)
        if (!prefs(c).getBoolean(ACCOUNT, false)) return
        change(c) { emptyList() }
        prefs(c).edit().remove(ACCOUNT).commit()
    }

    @Synchronized fun signedIn(c: Context, token: String) {
        PhoneToken.save(c, token)
        prefs(c).edit().putBoolean(ACCOUNT, true).commit()
    }
}

/** Starts and stops without opening the app. */
object Taps {
    fun start(c: Context, tile: String) = make(c, Tap.START, tile)
    fun stop(c: Context) = make(c, Tap.STOP, null)

    /** Main thread. Everything switches at once; [done] runs when the try to save it is over. */
    private fun make(c: Context, kind: String, tile: String?, done: () -> Unit = {}) {
        val context = c.applicationContext
        val tap = TapQueue.add(context, kind, tile)
        Store.load(context)?.with(tap)?.let { Store.save(context, it); Show.all(context, it) }
        // With the app in front, its page logs the tap itself. Otherwise it goes to the server from here.
        if (MainActivity.front?.takeTaps() == true) { SendTapsJob.schedule(context, 20_000); return done() }
        SendTapsJob.schedule(context, 10_000)   // in case this try fails: again once there's internet
        thread(name = "send-taps") {
            if (TapSender.flush(context) != TapSender.Result.FAILED) SendTapsJob.cancel(context)
            done()
        }
    }

    fun handle(c: Context, intent: Intent, done: () -> Unit) {
        val tile = intent.data?.takeIf { it.host == "tile" }?.pathSegments?.firstOrNull()
        when {
            intent.data?.host == "stop" -> make(c, Tap.STOP, null, done)
            tile != null -> make(c, Tap.START, tile, done)
            else -> done()
        }
    }
}

/** Taps on the widget and Stop in the notification land here (Notifs.tap). Not exported: only Time Log's own buttons. */
class TapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Taps.handle(context, intent) { pending.finish() }
    }
}

/**
 * Saves taps to the account with a token that can only do this one thing (POST /tl/queue on the watch server). With no
 * token (no account) or no internet the taps stay in the queue, and the page logs them when the app opens.
 */
object TapSender {
    enum class Result { DONE, NO_TOKEN, FAILED }

    private const val BATCH = 50   // the most the server takes at once

    /** Off the main thread. Sending a tap twice is safe: the server leaves out what it already has. */
    @Synchronized fun flush(c: Context): Result {
        while (true) {
            if (MainActivity.pageHasTaps) return Result.FAILED   // the open page is logging them now: check again later
            val waiting = TapQueue.load(c).filter { !it.sent }.take(BATCH)
            if (waiting.isEmpty()) return Result.DONE
            val token = PhoneToken.load(c) ?: return Result.NO_TOKEN
            val done = try { post(c, token, waiting) } catch (_: IOException) { null } catch (_: JSONException) { null } ?: return Result.FAILED
            if (done.isEmpty()) return if (PhoneToken.load(c) == null) Result.NO_TOKEN else Result.DONE   // too old for the server: left for the page
            TapQueue.markSent(c, done)
        }
    }

    private fun post(c: Context, token: String, taps: List<Tap>): Set<Long>? {
        val conn = (URL(BuildConfig.TAPS + "/tl/queue").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 3_000
            readTimeout = 5_000   // a widget tap has 10 seconds in all
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            conn.outputStream.use { it.write("""{"taps":${Tap.json(taps)}}""".toByteArray()) }
            if (conn.responseCode == 401) { PhoneToken.delete(c, ifStill = token); return emptySet() }   // signed out or expired: the page gives a new one
            if (conn.responseCode != 200) return null
            val done = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONArray("done")
            return (0 until done.length()).map { done.getLong(it) }.toSet()
        } finally {
            conn.disconnect()
        }
    }
}

/** Tries again by itself once there's internet, also after a restart. */
class SendTapsJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "send-taps-job") { jobFinished(params, TapSender.flush(applicationContext) == TapSender.Result.FAILED) }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 1
        private fun jobs(c: Context) = c.getSystemService(JobScheduler::class.java)

        fun schedule(c: Context, delay: Long) {
            if (PhoneToken.load(c) == null) return   // no account: the page logs them when the app opens
            jobs(c).schedule(
                JobInfo.Builder(ID, ComponentName(c, SendTapsJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setMinimumLatency(delay)
                    .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .setPersisted(true)
                    .build(),
            )
        }

        fun cancel(c: Context) = jobs(c).cancel(ID)
    }
}
