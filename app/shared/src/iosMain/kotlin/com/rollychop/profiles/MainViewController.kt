package com.rollychop.profiles

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ComposeUIViewController
import com.rollychop.profiles.data.Disk
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import platform.Foundation.*
import platform.Network.*
import platform.UIKit.*
import platform.darwin.dispatch_get_main_queue

/** First version for iOS. Before release: keep "token" in the Keychain and hide the login page in the app switcher. */
class IosPlatform : Platform {
    private val defaults = NSUserDefaults.standardUserDefaults
    private fun info(key: String) = NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String
    override val versionCode = info("CFBundleVersion")?.toIntOrNull() ?: 1
    override val versionName = info("CFBundleShortVersionString") ?: "0.1.0"
    override val channel = "ios"
    override val apiUrl = info("ApiUrl").orEmpty()
    override fun read(key: String): String? = defaults.stringForKey(key)
    override fun write(key: String, value: String?) = if (value == null) defaults.removeObjectForKey(key) else defaults.setObject(value, key)
    override fun open(url: String): Boolean {
        val u = NSURL.URLWithString(url) ?: return false
        if (!UIApplication.sharedApplication.canOpenURL(u)) return false
        UIApplication.sharedApplication.openURL(u, emptyMap<Any?, Any>(), null)
        return true
    }
    override val disk = FolderDisk()
    override val online = MutableStateFlow(true)
    override val visible = MutableStateFlow(true)
    private val monitor = nw_path_monitor_create()
    init {
        nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
        nw_path_monitor_set_update_handler(monitor) { online.value = nw_path_get_status(it) == nw_path_status_satisfied }
        nw_path_monitor_start(monitor)
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, null) { visible.value = true }
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, null) { visible.value = false }
    }
    override fun secure(on: Boolean) = Unit
    /** Stays on this phone and is cleared after two minutes. */
    override fun copySecret(text: String) = UIPasteboard.generalPasteboard.setItems(
        listOf(mapOf<Any?, Any?>("public.utf8-plain-text" to text)),
        mapOf<Any?, Any?>(UIPasteboardOptionLocalOnly to true, UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(120.0)),
    )
    /** The status bar style is set in Swift for now. */
    override fun bars(darkIcons: Boolean) = Unit
    /** Screens have their own back button. */
    @Composable override fun Back(enabled: Boolean, onBack: () -> Unit) = Unit
}

@OptIn(ExperimentalForeignApi::class)
class FolderDisk : Disk {
    private val files = NSFileManager.defaultManager
    private val dir = (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String) + "/screens"
    override fun read(name: String): String? = NSString.stringWithContentsOfFile("$dir/$name", NSUTF8StringEncoding, null)
    override fun write(name: String, text: String?) {
        if (text == null) { files.removeItemAtPath("$dir/$name", null); return }
        files.createDirectoryAtPath(dir, true, null, null)
        (text as NSString).writeToFile("$dir/$name", true, NSUTF8StringEncoding, null)
    }
    override fun list(): List<Pair<String, Int>> = files.contentsOfDirectoryAtPath(dir, null).orEmpty().map { it as String }.map { name ->
        val a = files.attributesOfItemAtPath("$dir/$name", null)
        Triple(name, (a?.get(NSFileSize) as? NSNumber)?.intValue ?: 0, (a?.get(NSFileModificationDate) as? NSDate)?.timeIntervalSince1970 ?: 0.0)
    }.sortedBy { it.third }.map { it.first to it.second }
}

private val graph by lazy { AppGraph(IosPlatform()) }
fun openLink(path: String) = graph.openPath(path)
fun MainViewController() = ComposeUIViewController { App(graph) }
