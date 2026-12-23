package com.rollychop.profiles

import androidx.compose.runtime.Composable
import com.rollychop.profiles.data.AdSource
import com.rollychop.profiles.data.Disk
import com.rollychop.profiles.data.Store
import com.rollychop.profiles.data.Updater
import kotlinx.coroutines.flow.StateFlow

/** Everything the shared code needs from the phone. One class per platform implements it. */
interface Platform {
    val versionCode: Int
    val versionName: String
    /** Empty in test builds: the app then runs on dummy data and Settings can point it at a server. */
    val apiUrl: String
    /** How this copy got here: play, direct or ios. It decides which payments and updates are allowed. */
    val channel: String get() = "direct"
    val store: Store? get() = null
    val updater: Updater? get() = null
    val ads: AdSource? get() = null
    /** Small settings that must survive. Cached screens go to [disk], which may be emptied. */
    fun read(key: String): String?
    fun write(key: String, value: String?)
    val disk: Disk
    /** False when the phone knows it has no network. True does not promise that the server can be reached. */
    val online: StateFlow<Boolean>
    /** False while the app is in the background. */
    val visible: StateFlow<Boolean>
    /** False when no app can open it. */
    fun open(url: String): Boolean
    /** Blocks screenshots and the recent-apps preview while a login is on screen. */
    fun secure(on: Boolean)
    /** Copies without showing the text in the clipboard preview. */
    fun copySecret(text: String)
    /** Picks dark or light icons for the status bar. */
    fun bars(darkIcons: Boolean)
    @Composable fun Back(enabled: Boolean, onBack: () -> Unit)
}
