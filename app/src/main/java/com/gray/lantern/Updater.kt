package com.gray.lantern

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

// A newer version on the releases page.
class Release(val name: String, val url: String, val sha256: String, val size: Long, val notes: String)

sealed interface UpdateState {
    data object None : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    class Available(val release: Release) : UpdateState
    class Downloading(val fraction: Float) : UpdateState
    class Failed(val message: String) : UpdateState
}

private const val LATEST = "https://api.github.com/repos/Gray010/Lantern/releases/latest"
private const val DOWNLOADS = "https://github.com/Gray010/Lantern/releases/download/"

// The release in GitHub's answer, if it is newer than build [current] and its APK can be checked. Throws on an answer that is not JSON.
fun newer(json: String, current: Long): Release? {
    val o = JSONObject(json)
    val tag = o.optString("tag_name")
    val number = if (tag.startsWith("build-")) tag.removePrefix("build-").toLongOrNull() else null
    if (number == null || number <= current) return null
    val assets = o.optJSONArray("assets") ?: return null
    val apk = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }.firstOrNull { it.optString("name") == "lantern.apk" } ?: return null
    val digest = apk.optString("digest")
    val url = apk.optString("browser_download_url")
    if (!digest.startsWith("sha256:") || !url.startsWith(DOWNLOADS)) return null
    val notes = if (o.isNull("body")) "" else o.optString("body")
    return Release(o.optString("name").ifBlank { tag }, url, digest.removePrefix("sha256:"), apk.optLong("size"), notes)
}

// Looks for a newer release on GitHub, downloads it and hands it to Android's installer. The only use of the internet.
class Updater(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE) // not part of a backup
    private val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val version: String get() = info.versionName.orEmpty()
    var state by mutableStateOf<UpdateState>(UpdateState.None); private set

    private fun busy() = state is UpdateState.Checking || state is UpdateState.Downloading

    // At start: once a day, and silent unless there is something.
    fun checkDaily() {
        if (System.currentTimeMillis() - prefs.getLong("checked", 0) > 24 * 60 * 60_000L) check(quiet = true)
    }

    fun check(quiet: Boolean = false) {
        if (busy()) return
        if (!quiet) state = UpdateState.Checking
        scope.launch {
            val found = runCatching { withContext(Dispatchers.IO) { newer(http(LATEST) { it.inputStream.use { s -> String(s.readBytes()) } }, info.longVersionCode) } }
            val release = found.getOrNull()
            // not noted while an update waits, so the offer is back the next time the app opens
            if (found.isSuccess && release == null) prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
            if (release != null) state = UpdateState.Available(release)
            else if (!quiet) state = found.exceptionOrNull()?.let { UpdateState.Failed("Couldn't check: ${it.message}") } ?: UpdateState.UpToDate
        }
    }

    fun install(release: Release) {
        if (busy()) return
        state = UpdateState.Downloading(0f)
        scope.launch {
            val done = runCatching { withContext(Dispatchers.IO) { commit(download(release)) } }
            state = done.exceptionOrNull()?.let { UpdateState.Failed("Couldn't update: ${it.message}") }
                ?: UpdateState.Available(release) // stays on offer in case the install is cancelled
        }
    }

    fun failed(message: String) { state = UpdateState.Failed("Couldn't update: $message") }

    private fun <R> http(url: String, body: (HttpURLConnection) -> R): R {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 15_000
        try {
            check(c.responseCode == 200) { "GitHub answered ${c.responseCode}" }
            return body(c)
        } finally { c.disconnect() }
    }

    private fun download(release: Release): File {
        val file = File(context.cacheDir, "update.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        var done = 0L
        try {
            http(release.url) { c ->
                c.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            hash.update(buffer, 0, n)
                            done += n
                            check(done <= release.size) { "the download is damaged" }
                            state = UpdateState.Downloading(done.toFloat() / release.size)
                        }
                    }
                }
            }
            val got = hash.digest().joinToString("") { "%02x".format(it) }
            check(done == release.size && got.equals(release.sha256, ignoreCase = true)) { "the download is damaged" }
        } catch (e: Exception) { file.delete(); throw e }
        return file
    }

    // Android installs without asking when it allows that (an app updating itself); otherwise UpdateReceiver shows its dialog.
    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        var id = -1
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("lantern.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; session.fsync(out) }
                // mutable: the installer fills in the result; explicit, so only our receiver gets it
                val result = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            if (id >= 0) runCatching { installer.abandonSession(id) }
            throw e
        } finally { apk.delete() } // the session has its own copy
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as LanternApp).updater
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val ask = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                if (ask != null) context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            else -> updater.failed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "install failed")
        }
    }
}
