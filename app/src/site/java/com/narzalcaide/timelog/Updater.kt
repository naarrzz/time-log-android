package com.narzalcaide.timelog

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Checks GitHub Releases for a newer TimeLog.apk and offers it in one tap, like Punla does. The page itself is the live
 * site, so this is only for changes to the app around it (its own screens, the notification, the widget).
 *
 * An app from outside the Play Store can't install itself silently: Android always shows its own Install screen,
 * and the first time it asks to allow installs from Time Log. So the flow is Update, then Install.
 * Every release has to be signed with the same key as the installed one, or Android refuses the update.
 * What's new comes from changes.json, which goes with every release next to the APK.
 */
object Updater {
    const val AVAILABLE = true

    private const val RELEASES = "${BuildConfig.RELEASES}/releases"
    private const val APK_NAME = "TimeLog.apk"
    private const val CHECK_EVERY = 6 * 60 * 60 * 1000L
    private const val SNOOZE = 24 * 60 * 60 * 1000L
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var busy = false
    /** This open of the app has looked already. */
    @Volatile private var looked = false
    /** The popup on screen, and whether an update is downloading: never a second one over either. */
    private var popup: WeakReference<Dialog>? = null
    @Volatile private var downloading = false

    private fun prefs(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)

    fun installedVersion(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"

    /** "v0.3.1" > "0.3.0", number by number. */
    fun isNewer(tag: String, current: String): Boolean {
        val a = tag.trimStart('v', 'V').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val b = current.trimStart('v', 'V').split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The app was opened anew, or after a while away. Android can keep it running for days, so [looked] starts over here. */
    fun opened() { looked = false }

    /**
     * Quietly looks for an update and asks when there is one: on every open of the app, also after a "Mamaya". When it only
     * comes back to the front, at most every 6 hours and not within a day of "Mamaya". The app never waits for the answer,
     * and the popup waits for the logo to leave.
     */
    fun checkInBackground(activity: MainActivity) {
        val p = prefs(activity)
        val now = System.currentTimeMillis()
        val opening = !looked
        if (busy || !opening && now - p.getLong("checked", 0) < CHECK_EVERY) return
        busy = true
        thread(name = "update-check") {
            try {
                val tag = fetchLatest() ?: return@thread
                looked = true   // not before it could look: with no internet the next return to the app tries again
                p.edit().putLong("checked", now).apply()
                if (!isNewer(tag, installedVersion(activity))) return@thread
                if (!opening && p.getString("snoozedTag", null) == tag && now - p.getLong("snoozedAt", 0) < SNOOZE) return@thread
                val changes = changes(tag)
                main.post { activity.afterCover { ask(activity, tag, changes) } }
            } catch (_: Exception) {
                // No internet or GitHub is busy: try again next time.
            } finally {
                busy = false
            }
        }
    }

    /** Settings, Check for updates: asks right away, even after a "Mamaya", and says so when there's nothing newer. */
    fun checkNow(activity: MainActivity) {
        if (busy) return
        busy = true
        toast(activity, "Checking for updates…", "Chine-check kung may update…")
        thread(name = "update-check-now") {
            try {
                val tag = fetchLatest() ?: throw IOException("no release")
                prefs(activity).edit().putLong("checked", System.currentTimeMillis()).apply()
                val newer = isNewer(tag, installedVersion(activity))
                val changes = if (newer) changes(tag) else null
                main.post {
                    val v = installedVersion(activity)
                    if (newer) ask(activity, tag, changes) else toast(activity, "$v is the latest.", "Latest na ang $v mo.")
                }
            } catch (_: Exception) {
                main.post { toast(activity, "Couldn't check. Try again later.", "Di ma-check. Try ulit mamaya.", long = true) }
            } finally {
                busy = false
            }
        }
    }

    private fun toast(on: MainActivity, en: String, fil: String, long: Boolean = false) =
        Toast.makeText(on, if (on.english) en else fil, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    /** The newest release's tag. /releases/latest redirects to it and, unlike GitHub's API, isn't rate limited per network. */
    private fun fetchLatest(): String? {
        val conn = open(URL("$RELEASES/latest"), 10_000)
        try {
            if (conn.responseCode !in 300..399) return null
            return conn.getHeaderField("Location")?.substringAfter("/releases/tag/", "")?.substringBefore('?')?.ifBlank { null }
        } finally {
            conn.disconnect()
        }
    }

    /** changes.json as text. Null: the popup shows without what's new. */
    private fun changes(tag: String): String? = try {
        get(URL("$RELEASES/download/$tag/changes.json"), 10_000) { it.readBytes().decodeToString() }
    } catch (_: Exception) {
        null
    }

    /** What changed in every version after the installed one, newest first. */
    fun since(json: String?, installed: String, latest: String, english: Boolean): List<Release> = try {
        val list = JSONArray(json ?: "[]")
        (0 until list.length()).map(list::getJSONObject)
            .filter { isNewer(it.optString("v"), installed) && !isNewer(it.optString("v"), latest) }
            .map { o ->
                val n = o.optJSONArray(if (english) "en" else "fil") ?: o.optJSONArray("en") ?: JSONArray()
                Release(o.optString("v"), (0 until n.length()).map(n::getString))
            }
            .filter { it.notes.isNotEmpty() }
    } catch (_: Exception) {
        emptyList()
    }

    private fun ask(activity: MainActivity, tag: String, changes: String?) {
        if (activity.isFinishing || activity.isDestroyed || downloading || popup?.get()?.isShowing == true) return
        val latest = tag.trimStart('v', 'V'); val installed = installedVersion(activity); val en = activity.english
        popup = WeakReference(UpdateDialog(activity, activity.pageNow, en).show(
            latest, installed, since(changes, installed, latest, en),
            onUpdate = { download(activity, tag) },
            onLater = { prefs(activity).edit().putString("snoozedTag", tag).putLong("snoozedAt", System.currentTimeMillis()).apply() },
        ))
    }

    private fun download(activity: MainActivity, tag: String) {
        if (downloading) return
        downloading = true
        toast(activity, "Downloading…", "Dina-download…")
        val out = File(File(activity.cacheDir, "updates").apply { mkdirs() }, APK_NAME)
        thread(name = "update-download") {
            try {
                get(URL("$RELEASES/download/$tag/$APK_NAME"), 60_000) { input -> out.outputStream().use { input.copyTo(it) } }
                main.post { install(activity, out) }
            } catch (_: Exception) {
                main.post { toast(activity, "Couldn't download the update. Try again later.", "Di na-download ang update. Try ulit mamaya.", long = true) }
            } finally {
                downloading = false
            }
        }
    }

    private fun open(url: URL, wait: Int) = (url.openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "TimeLog-Android")
        connectTimeout = 15_000
        readTimeout = wait
    }

    /** A file of a release. GitHub sends it from another host, so the redirects are followed by hand. */
    private fun <T> get(from: URL, wait: Int, read: (java.io.InputStream) -> T): T {
        var url = from
        repeat(5) {
            val conn = open(url, wait)
            try {
                val code = conn.responseCode
                if (code in 300..399) url = URL(url, conn.getHeaderField("Location"))
                else if (code == 200) return conn.inputStream.use(read)
                else throw IOException("HTTP $code")
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("too many redirects")
    }

    private fun install(activity: MainActivity, apk: File) {
        val uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            toast(activity, "Couldn't open the installer.", "Di mabuksan ang installer.", long = true)
        }
    }
}
