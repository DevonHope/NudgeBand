package io.github.devonhope.nudgeband.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.devonhope.nudgeband.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * In-app updates from this project's GitHub releases. No Google services and no account: it reads
 * the public releases list, downloads the release's APK over HTTPS, checks its SHA-256 against the
 * digest GitHub lists for it, and hands it to Android's PackageInstaller. Android itself refuses an
 * update signed with a different key than the installed app.
 *
 * Only api.github.com and GitHub's download hosts are contacted; nothing about the user is sent.
 */
class AppUpdater(private val context: Context) {

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val current: String) : State
        data class Available(val release: ReleaseInfo) : State
        data class Downloading(val release: ReleaseInfo, val percent: Int) : State
        data class ReadyToInstall(val release: ReleaseInfo, val apk: File) : State
        data class Failed(val message: String) : State
    }

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    var includePreReleases: Boolean
        get() = prefs.getBoolean(KEY_PRE, true)
        set(value) = prefs.edit().putBoolean(KEY_PRE, value).apply()

    /** Check on app start, at most every few hours; quiet when nothing is found or offline. */
    suspend fun autoCheck() {
        val last = prefs.getLong(KEY_LAST_CHECK, 0)
        if (System.currentTimeMillis() - last < AUTO_CHECK_EVERY_MS) return
        check(quiet = true)
    }

    suspend fun check(quiet: Boolean = false) {
        if (_state.value is State.Downloading) return
        // A test build has its own app id: a release APK can't update it in place.
        if (BuildConfig.DEBUG) {
            if (!quiet) _state.value = State.Failed("Updates are off in test builds. Install the release from GitHub.")
            return
        }
        _state.value = State.Checking
        _state.value = try {
            val releases = withContext(Dispatchers.IO) { fetchReleases() }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            val update = pickUpdate(currentVersion, releases, includePreReleases)
            if (update != null) State.Available(update) else State.UpToDate(currentVersion)
        } catch (e: Exception) {
            if (quiet) State.Idle else State.Failed("Couldn't check for updates: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    suspend fun download(release: ReleaseInfo) {
        val url = release.apkUrl ?: return
        _state.value = State.Downloading(release, 0)
        _state.value = try {
            val apk = withContext(Dispatchers.IO) { downloadApk(release, url) }
            State.ReadyToInstall(release, apk)
        } catch (e: Exception) {
            State.Failed("Download failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Hands the verified APK to Android's PackageInstaller (no file is shared with other apps).
     * Android shows its own confirmation, and refuses an APK that isn't this app signed with the
     * same key. If installing apps is off for NudgeBand, opens that setting first.
     */
    fun install(apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settings) }
            return false
        }
        return try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName) // only this app can be updated
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("nudgeband.apk", 0, apk.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val callback = PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
            true
        } catch (e: Exception) {
            _state.value = State.Failed("Install failed: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    fun dismiss() {
        _state.value = State.Idle
    }

    private fun open(url: String, accept: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("User-Agent", "NudgeBand-Android/${currentVersion}")
        if (c.responseCode !in 200..299) {
            val code = c.responseCode
            c.disconnect()
            throw IOException("HTTP $code")
        }
        return c
    }

    /** The project's releases (newest first), for the band firmware check. */
    suspend fun releases(): List<ReleaseInfo> = withContext(Dispatchers.IO) { fetchReleases() }

    /**
     * Downloads a release's band firmware into memory and checks it against GitHub's SHA-256.
     * The band checks the signature itself before it boots it.
     */
    suspend fun downloadFirmware(release: ReleaseInfo): ByteArray = withContext(Dispatchers.IO) {
        val url = release.firmwareUrl ?: throw IOException("this release has no band firmware")
        val c = open(url, "application/octet-stream")
        val bytes = try {
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_FIRMWARE_BYTES) throw IOException("file too large")
                }
                out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
        val got = "sha256:" + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val want = release.firmwareDigest
        if (want != null && !want.equals(got, ignoreCase = true)) throw IOException("checksum doesn't match the release")
        bytes
    }

    private fun fetchReleases(): List<ReleaseInfo> {
        val c = open("https://api.github.com/repos/$REPO/releases?per_page=20", "application/vnd.github+json")
        val body = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
        val arr = JSONArray(body)
        return (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            val assets = r.optJSONArray("assets") ?: JSONArray()
            val files = (0 until assets.length()).map { assets.getJSONObject(it) }
            val apk = files.firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            val fw = files.firstOrNull { FirmwareVersion.fromAssetName(it.optString("name")) != null }
            ReleaseInfo(
                tag = r.optString("tag_name"),
                name = r.optString("name").ifBlank { r.optString("tag_name") },
                preRelease = r.optBoolean("prerelease"),
                draft = r.optBoolean("draft"),
                pageUrl = r.optString("html_url"),
                apkName = apk?.optString("name"),
                apkUrl = apk?.optString("browser_download_url")?.takeIf { it.startsWith("https://github.com/$REPO/") },
                apkDigest = apk?.optString("digest")?.takeIf { it.startsWith("sha256:") },
                firmwareName = fw?.optString("name"),
                firmwareUrl = fw?.optString("browser_download_url")?.takeIf { it.startsWith("https://github.com/$REPO/") },
                firmwareDigest = fw?.optString("digest")?.takeIf { it.startsWith("sha256:") },
            )
        }
    }

    private fun downloadApk(release: ReleaseInfo, url: String): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // keep only the newest download
        val out = File(dir, "nudgeband-update.apk")
        val sha = MessageDigest.getInstance("SHA-256")
        val c = open(url, "application/octet-stream")
        try {
            val total = c.contentLengthLong
            var done = 0L
            var lastPct = -1
            c.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        sha.update(buf, 0, n)
                        done += n
                        if (done > MAX_APK_BYTES) throw IOException("file too large")
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != lastPct) {
                            lastPct = pct
                            _state.value = State.Downloading(release, pct)
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val got = "sha256:" + sha.digest().joinToString("") { "%02x".format(it) }
        val want = release.apkDigest
        if (want != null && !want.equals(got, ignoreCase = true)) {
            out.delete()
            throw IOException("checksum doesn't match the release")
        }
        return out
    }

    companion object {
        const val REPO = "DevonHope/NudgeBand"
        const val RELEASES_PAGE = "https://github.com/$REPO/releases"
        private const val KEY_LAST_CHECK = "last_check_ms"
        private const val KEY_PRE = "include_prereleases"
        private const val AUTO_CHECK_EVERY_MS = 6L * 60 * 60 * 1000
        private const val MAX_APK_BYTES = 200L * 1024 * 1024
        /** The band's update slot is 456 KiB. */
        const val MAX_FIRMWARE_BYTES = 456 * 1024
    }
}
