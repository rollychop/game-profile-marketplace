package com.rollychop.loadout

import androidx.compose.runtime.Composable

/** Everything the shared code needs from the phone. One class per platform implements it. */
interface Platform {
    val versionCode: Int
    val versionName: String
    /** Empty in test builds: the app then runs on dummy data and Settings can point it at a server. */
    val apiUrl: String
    fun read(key: String): String?
    fun write(key: String, value: String?)
    /** False when no app can open it. */
    fun open(url: String): Boolean
    /** Blocks screenshots and the recent-apps preview while a login is on screen. */
    fun secure(on: Boolean)
    @Composable fun Back(enabled: Boolean, onBack: () -> Unit)
}
