package com.kadai.app.feature.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.kadai.app.BuildConfig
import com.kadai.app.KadaiApp
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Where new versions are published. The files in each release keep these names: see release.sh. */
private const val RELEASES = "https://github.com/deepakraaaj/mudhalali/releases/"

/** Looking again each time the app comes on screen would be too often. */
private const val CHECK_EVERY_MS = 10 * 60_000L
private const val RESULT = "com.kadai.app.UPDATE_RESULT"

/** "1.10.0" is newer than "1.9.9". What is not a version number is not newer. */
fun isNewer(a: String, b: String): Boolean {
    fun parts(v: String): List<Int>? = v.split('.').map { it.toIntOrNull() }.takeIf { null !in it }?.filterNotNull()
    val x = parts(a) ?: return false
    val y = parts(b) ?: return false
    return (0 until maxOf(x.size, y.size)).map { (x.getOrElse(it) { 0 }).compareTo(y.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } == 1
}

/** The version a "latest release" page leads to. Null when nothing is published. */
fun versionIn(address: String?): String? = address?.substringAfter("/tag/v", "")?.takeIf { Regex("""\d+(\.\d+)*""").matches(it) }

/** What a version brings, in the shop's language. Empty when it does not say. */
fun readNews(json: String, language: String): List<String> = try {
    JSONObject(json).optJSONArray(language)?.let { all -> (0 until minOf(all.length(), 6)).map { all.getString(it) } }.orEmpty()
} catch (_: JSONException) { emptyList() }

/** What this version brought. The same file is published with each release, for the phones still to update. */
fun Context.newsHere(language: String) = readNews(assets.open("whats-new.json").bufferedReader().use { it.readText() }, language)

private fun <T> ask(address: String, method: String = "GET", follow: Boolean = true, use: (HttpURLConnection) -> T): T {
    val link = URL(address).openConnection() as HttpURLConnection
    try {
        link.connectTimeout = 10_000; link.readTimeout = 20_000
        link.requestMethod = method; link.instanceFollowRedirects = follow
        return use(link)
    } finally { link.disconnect() }
}

/** From where the "latest" page leads: that needs no account and has no limit. Throws when offline. */
internal fun latestVersion(): String? = ask(RELEASES + "latest", "HEAD", follow = false) { versionIn(it.getHeaderField("Location") ?: if (it.responseCode < 500) null else throw IOException("HTTP ${it.responseCode}")) }

internal fun newsOf(version: String, language: String): List<String> = try {
    ask("${RELEASES}download/v$version/whats-new.json") { if (it.responseCode == 200) readNews(it.inputStream.bufferedReader().use { r -> r.readText() }, language) else emptyList() }
} catch (_: IOException) { emptyList() }

enum class Trouble { DOWNLOAD, INSTALL }

/** [version] is newer than this one and can be installed. [percent] is set while it is being fetched, 100 while Android installs it. */
data class UpdateState(val version: String? = null, val news: List<String> = emptyList(), val percent: Int? = null, val trouble: Trouble? = null)

/** Finds a newer version, downloads it and hands it to Android, which refuses one signed by anyone else. One for the whole app. */
class Updates(private val app: KadaiApp) {
    private val now = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = now
    private var checkedAt = 0L

    /** Quietly, when the app comes on screen. Offline it is asked again next time. */
    suspend fun look() {
        if (System.currentTimeMillis() - checkedAt < CHECK_EVERY_MS) return
        try { check() } catch (_: IOException) { }
    }

    /** Throws when offline, so "you have the newest" is never said without knowing. */
    suspend fun check(): Boolean {
        val found = withContext(Dispatchers.IO) { latestVersion() }?.takeIf { isNewer(it, BuildConfig.VERSION_NAME) }
        checkedAt = System.currentTimeMillis()
        if (found != now.value.version) {
            now.update { it.copy(version = found, news = emptyList()) }
            if (found != null) app.scope.launch { val news = withContext(Dispatchers.IO) { newsOf(found, app.prefs.language) }; now.update { it.copy(news = news) } }
        }
        return found != null
    }

    fun install() {
        val version = now.value.version ?: return
        if (now.value.percent != null) return
        now.update { it.copy(percent = 0, trouble = null) }
        app.scope.launch {
            val trouble = try {
                val apk = withContext(Dispatchers.IO) { download(version) }
                now.update { it.copy(percent = 100) }
                try { if (hand(apk)) null else Trouble.INSTALL } catch (_: IOException) { Trouble.INSTALL } catch (_: RuntimeException) { Trouble.INSTALL }
            } catch (_: IOException) { Trouble.DOWNLOAD }
            now.update { it.copy(percent = null, trouble = trouble) }
        }
    }

    private fun download(version: String): File {
        val folder = File(app.cacheDir, "updates")
        val apk = File(folder, "mudhalali-$version.apk")
        // Fetched before, but not installed then.
        if (isUpdate(apk)) return apk
        folder.deleteRecursively(); folder.mkdirs()
        val name = if ("arm64-v8a" in Build.SUPPORTED_ABIS) "mudhalali.apk" else "mudhalali-older-phones.apk"
        try {
            ask("${RELEASES}download/v$version/$name") { link ->
                if (link.responseCode != 200) throw IOException("HTTP ${link.responseCode}")
                val size = link.contentLengthLong
                link.inputStream.use { from ->
                    apk.outputStream().use { to ->
                        val part = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = from.read(part)
                            if (n < 0) break
                            to.write(part, 0, n); done += n
                            if (size > 0) now.update { it.copy(percent = (done * 100 / size).toInt().coerceAtMost(99)) }
                        }
                    }
                }
            }
            if (!isUpdate(apk)) throw IOException("Not an update")
        } catch (e: IOException) { apk.delete(); throw e }
        return apk
    }

    /** A whole APK of this app, newer than the one running. */
    private fun isUpdate(apk: File): Boolean {
        val next = (if (apk.exists()) app.packageManager.getPackageArchiveInfo(apk.path, 0) else null) ?: return false
        return next.packageName == app.packageName && PackageInfoCompat.getLongVersionCode(next) > BuildConfig.VERSION_CODE
    }

    /**
     * Android 12 and newer replace an app that updates itself without asking, once it was allowed to install apps.
     * Otherwise Android answers with a question to show. False when it failed; saying no to the question is not a failure.
     * When it works no answer comes: Android closes the app to replace it.
     */
    private suspend fun hand(apk: File): Boolean {
        val installer = app.packageManager.packageInstaller
        val answer = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, result: Intent) {
                when (result.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    // The answer to the question comes here too.
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> IntentCompat.getParcelableExtra(result, Intent.EXTRA_INTENT, Intent::class.java)?.let { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } ?: answer.complete(false)
                    PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> answer.complete(true)
                    else -> answer.complete(false)
                }
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(RESULT), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            withContext(Dispatchers.IO) {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("mudhalali", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; session.fsync(out) }
                    // Android writes its answer into the intent.
                    val writable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    session.commit(PendingIntent.getBroadcast(app, id, Intent(RESULT).setPackage(app.packageName), PendingIntent.FLAG_UPDATE_CURRENT or writable).intentSender)
                }
            }
            return answer.await()
        } finally { app.unregisterReceiver(receiver) }
    }
}
