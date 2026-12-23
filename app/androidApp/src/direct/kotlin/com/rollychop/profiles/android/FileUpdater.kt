package com.rollychop.profiles.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.rollychop.profiles.data.UpdateStep
import com.rollychop.profiles.data.Updater
import com.rollychop.profiles.model.AppUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads the new APK, checks it, and hands it to Android's installer. Android itself refuses a file signed with another key. */
class FileUpdater(private val context: Context, private val version: Int, private val activity: () -> Activity?) : Updater {
    override val step = MutableStateFlow<UpdateStep>(UpdateStep.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.cacheDir, "updates")
    private var file: File? = null

    init { scope.launch { dir.listFiles()?.forEach { f -> if ((f.name.substringBefore('.').toIntOrNull() ?: 0) <= version) f.delete() } } }

    override fun start(u: AppUpdate, required: Boolean) {
        if (step.value is UpdateStep.Loading) return
        step.value = UpdateStep.Loading(0f)
        scope.launch {
            step.value = try {
                file = fetch(u)
                if (allowed()) UpdateStep.Ready else UpdateStep.Allow
            } catch (e: Bad) {
                UpdateStep.Failed(e.message!!)
            } catch (e: IOException) {
                UpdateStep.Failed(if (dir.usableSpace < u.size * 2) "Not enough free space on this phone." else "The download stopped. Check your internet.")
            }
        }
    }

    private class Bad(message: String) : Exception(message)

    private fun fetch(u: AppUpdate): File {
        dir.mkdirs()
        val done = File(dir, "${u.version}.apk")
        // Android may close the app when the person allows installs, so a finished download is used again.
        if (done.exists()) { if (sha(done).equals(u.sha256, true)) return done; done.delete() }
        val part = File(dir, "${u.version}.part")
        val http = URL(u.url).openConnection() as HttpURLConnection
        http.connectTimeout = 20_000; http.readTimeout = 20_000
        try {
            if (http.responseCode != 200) throw Bad("The update is not there right now. Try again later.")
            http.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var got = 0L
                    var shown = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        got += n
                        if (got > u.size) throw Bad(DAMAGED)
                        out.write(buffer, 0, n)
                        val percent = (got * 100 / u.size).toInt()
                        if (percent != shown) { shown = percent; step.value = UpdateStep.Loading(percent / 100f) }
                    }
                }
            }
            if (!sha(part).equals(u.sha256, true)) throw Bad(DAMAGED)
            val info = context.packageManager.getPackageArchiveInfo(part.path, 0)
            if (info == null || info.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= version) throw Bad("This file is not a newer version of the app.")
            if (!part.renameTo(done)) throw IOException()
            return done
        } finally {
            http.disconnect()
            part.delete()
        }
    }

    private fun sha(f: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input -> val b = ByteArray(64 * 1024); while (true) { val n = input.read(b); if (n < 0) break; digest.update(b, 0, n) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Before Android 8 this was one switch for the whole phone, and the installer asks for it by itself. */
    private fun allowed() = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    override fun install() {
        val screen = activity() ?: return
        val apk = file?.takeIf { it.exists() } ?: run { step.value = UpdateStep.Idle; return }
        try {
            if (!allowed()) {
                step.value = UpdateStep.Allow
                screen.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                return
            }
            step.value = UpdateStep.Ready
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
            // In a task of its own: Android closes ours while it installs, and would take its "Open" page along.
            screen.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            step.value = UpdateStep.Failed("This phone can't open the installer.")
        }
    }

    override fun resumed() { if (step.value == UpdateStep.Allow && allowed()) install() }

    private companion object { const val DAMAGED = "The download is damaged. Try again." }
}
