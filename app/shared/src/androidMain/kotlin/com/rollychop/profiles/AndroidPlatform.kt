package com.rollychop.profiles

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.PersistableBundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import com.rollychop.profiles.data.AdSource
import com.rollychop.profiles.data.Disk
import com.rollychop.profiles.data.Store
import com.rollychop.profiles.data.Updater
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class AndroidPlatform(private val context: Context, override val apiUrl: String, override val versionCode: Int, override val versionName: String) : Platform {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    var activity: Activity? = null
    /** Set at start by the build for Google Play or the one shared as a file. */
    override var channel = "direct"
    override var store: Store? = null
    override var updater: Updater? = null
    override var ads: AdSource? = null

    override fun read(key: String): String? = prefs.getString(key, null)
    override fun write(key: String, value: String?) = prefs.edit().putString(key, value).apply()
    override val disk = FolderDisk(File(context.noBackupFilesDir, "cache"))

    private val manager = context.getSystemService(ConnectivityManager::class.java)
    override val online = MutableStateFlow(manager.activeNetwork != null)
    override val visible = MutableStateFlow(true)
    init {
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online.value = true }
            override fun onLost(network: Network) { online.value = false }
        })
    }

    override fun open(url: String): Boolean = try {
        activity?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) != null
    } catch (e: ActivityNotFoundException) {
        false
    }
    override fun secure(on: Boolean) {
        activity?.window?.run { if (on) addFlags(WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    override fun copySecret(text: String) {
        val clip = ClipData.newPlainText("", text)
        // Android 13 and later hide the text in the preview. Older versions ignore this.
        clip.description.extras = PersistableBundle().apply { putBoolean(if (android.os.Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }
    override fun bars(darkIcons: Boolean) {
        val style = if (darkIcons) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        (activity as? ComponentActivity)?.enableEdgeToEdge(style, style)
    }
    @Composable override fun Back(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)
}

class FolderDisk(private val dir: File) : Disk {
    override fun read(name: String): String? = File(dir, name).takeIf { it.exists() }?.readText()
    override fun write(name: String, text: String?) {
        if (text == null) { File(dir, name).delete(); return }
        dir.mkdirs()
        // Written aside and then swapped in, so a crash cannot leave half a file.
        val next = File(dir, "$name.tmp")
        next.writeText(text)
        next.renameTo(File(dir, name))
    }
    override fun list(): List<Pair<String, Int>> = dir.listFiles().orEmpty().filter { !it.name.endsWith(".tmp") }.sortedBy { it.lastModified() }.map { it.name to it.length().toInt() }
}
