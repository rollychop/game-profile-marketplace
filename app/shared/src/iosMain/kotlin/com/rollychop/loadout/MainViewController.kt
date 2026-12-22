package com.rollychop.loadout

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplication

/** First version for iOS. Before release: keep "token" in the Keychain and hide the login page in the app switcher. */
class IosPlatform : Platform {
    private val store = NSUserDefaults.standardUserDefaults
    private fun info(key: String) = NSBundle.mainBundle.objectForInfoDictionaryKey(key) as? String
    override val versionCode = info("CFBundleVersion")?.toIntOrNull() ?: 1
    override val versionName = info("CFBundleShortVersionString") ?: "0.1.0"
    override val apiUrl = info("LoadoutApiUrl").orEmpty()
    override fun read(key: String): String? = store.stringForKey(key)
    override fun write(key: String, value: String?) = if (value == null) store.removeObjectForKey(key) else store.setObject(value, key)
    override fun open(url: String): Boolean {
        val u = NSURL.URLWithString(url) ?: return false
        if (!UIApplication.sharedApplication.canOpenURL(u)) return false
        UIApplication.sharedApplication.openURL(u, emptyMap<Any?, Any>(), null)
        return true
    }
    override fun secure(on: Boolean) = Unit
    /** Screens have their own back button. */
    @Composable override fun Back(enabled: Boolean, onBack: () -> Unit) = Unit
}

private val graph by lazy { AppGraph(IosPlatform()) }
fun openLink(path: String) = graph.openPath(path)
fun MainViewController() = ComposeUIViewController { App(graph) }
