package io.github.nitrean.stitchyaid.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A newer build, published as a GitHub Release, that is downloaded and ready to install. */
data class ReadyUpdate(val versionCode: Long, val versionName: String, val apk: File)

/** What the updater is doing, shown on the Home screen. */
sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class Downloading(val build: Long, val percent: Int) : UpdateStatus
    data class UpToDate(val build: Long) : UpdateStatus
    data class Ready(val build: Long) : UpdateStatus
    data object Failed : UpdateStatus
}

/**
 * Keeps the app up to date from the repo's GitHub Releases.
 *
 * Each CI release is tagged build-N, where N is the APK's versionCode. When a
 * higher N is published, the APK is downloaded in the background and the
 * person is asked once to install it. Android always shows its own install
 * prompt for sideloaded apps, so that last tap can't be skipped.
 */
class AppUpdater(private val context: Context) {
    var ready by mutableStateOf<ReadyUpdate?>(null)
        private set
    var status by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        private set

    private var lastCheck = 0L
    private var dismissedVersion = 0L
    private val running = AtomicBoolean(false)

    val installedVersion: Long
        get() = PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0),
        )

    private val updateDir get() = File(context.cacheDir, "updates")

    /**
     * Checks every time the app comes back to the screen, at most every few minutes.
     * Only a check that worked counts, so being offline once doesn't delay the next try.
     */
    suspend fun checkIfDue() {
        if (System.currentTimeMillis() - lastCheck < CHECK_INTERVAL_MS) return
        checkNow(manual = false)
    }

    /** The "Check for updates" button: checks right away and asks again even after "Later". */
    suspend fun checkNow(manual: Boolean = true) {
        if (!running.compareAndSet(false, true)) return
        if (manual) dismissedVersion = 0L
        try {
            withContext(Dispatchers.Main) { if (ready == null) status = UpdateStatus.Checking }
            check()
            lastCheck = System.currentTimeMillis()
        } catch (e: Exception) {
            withContext(Dispatchers.Main) { if (ready == null) status = UpdateStatus.Failed }
        } finally {
            running.set(false)
        }
    }

    private suspend fun check() = withContext(Dispatchers.IO) {
        val installed = installedVersion
        // Clear out an APK that has already been installed.
        updateDir.listFiles()?.forEach { if (versionOf(it) <= installed) it.delete() }

        val release = JSONObject(httpGet(LATEST_RELEASE_URL))
        val latest = release.optString("tag_name").removePrefix("build-").toLongOrNull() ?: return@withContext
        if (latest <= installed) {
            withContext(Dispatchers.Main) { status = UpdateStatus.UpToDate(installed) }
            return@withContext
        }
        val already = ready
        if (already != null && already.versionCode == latest) {
            withContext(Dispatchers.Main) { status = UpdateStatus.Ready(latest) }
            return@withContext
        }

        val assets = release.getJSONArray("assets")
        val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") } ?: error("No APK in the release")

        updateDir.mkdirs()
        val apk = File(updateDir, apkName(latest))
        if (!apk.exists() || apk.length() != asset.optLong("size", -1)) {
            val part = File(updateDir, "${apk.name}.part")
            val total = asset.optLong("size", -1)
            download(asset.getString("browser_download_url"), part) { done ->
                val pct = if (total > 0) (done * 100 / total).toInt() else 0
                if (status !is UpdateStatus.Downloading || (status as UpdateStatus.Downloading).percent != pct) {
                    status = UpdateStatus.Downloading(latest, pct)
                }
            }
            apk.delete()
            if (!part.renameTo(apk)) error("Couldn't save the update")
        }
        val name = release.optString("name").ifBlank { "build $latest" }
        withContext(Dispatchers.Main) {
            status = UpdateStatus.Ready(latest)
            if (latest != dismissedVersion) ready = ReadyUpdate(latest, name, apk)
        }
    }

    fun later() {
        dismissedVersion = ready?.versionCode ?: 0L
        ready = null
    }

    /** Shows the install question again for an update that's already downloaded. */
    fun askAgain() {
        val build = (status as? UpdateStatus.Ready)?.build ?: return
        val apk = File(updateDir, apkName(build))
        if (apk.exists()) ready = ReadyUpdate(build, "Needlework build $build", apk)
    }

    /** Opens Android's install prompt, or the "allow installs" setting the first time. */
    fun install() {
        val update = ready ?: return
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            // Android asks once to allow Needlework to install updates; afterwards the
            // person comes back to the app and the dialog is still waiting.
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", update.apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun apkName(version: Long) = "stitchy-aid-$version.apk"
    private fun versionOf(f: File) = f.name.removePrefix("stitchy-aid-").substringBefore(".apk").toLongOrNull() ?: 0L

    private fun open(url: String): HttpURLConnection {
        var current = URL(url)
        repeat(5) {
            val c = current.openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "StitchyAid-updater")
            c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
            when (c.responseCode) {
                in 200..299 -> return c
                301, 302, 303, 307, 308 -> {
                    current = URL(current, c.getHeaderField("Location"))
                    c.disconnect()
                }
                else -> { c.disconnect(); error("HTTP ${c.responseCode}") }
            }
        }
        error("Too many redirects")
    }

    private fun httpGet(url: String): String = open(url).let { c ->
        try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }

    private fun download(url: String, to: File, progress: (Long) -> Unit) {
        val c = open(url)
        try {
            c.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        progress(done)
                    }
                }
            }
        } finally { c.disconnect() }
    }

    companion object {
        private const val LATEST_RELEASE_URL = "https://api.github.com/repos/Nitrean/Stitchy_aid/releases/latest"
        private const val CHECK_INTERVAL_MS = 10 * 60 * 1000L
    }
}
