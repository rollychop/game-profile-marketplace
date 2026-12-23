package com.rollychop.profiles

import androidx.compose.runtime.Composable
import com.rollychop.profiles.data.AdSource
import com.rollychop.profiles.data.Disk
import com.rollychop.profiles.data.Store
import com.rollychop.profiles.data.Updater
import kotlinx.coroutines.flow.MutableStateFlow

class TestDisk : Disk {
    val files = linkedMapOf<String, String>()
    override fun read(name: String) = files[name]
    override fun write(name: String, text: String?) { files.remove(name); if (text != null) files[name] = text }
    override fun list() = files.map { it.key to it.value.length }
}

class TestPlatform(override val disk: TestDisk = TestDisk(), private val map: MutableMap<String, String> = mutableMapOf()) : Platform {
    /** The same phone after the app was closed. */
    fun again() = TestPlatform(disk, map)
    override val versionCode = 1
    override val versionName = "test"
    override val apiUrl = ""
    override var channel = "direct"
    override var store: Store? = null
    override var updater: Updater? = null
    override var ads: AdSource? = null
    override fun read(key: String) = map[key]
    override fun write(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    override val online = MutableStateFlow(true)
    override val visible = MutableStateFlow(true)
    override fun open(url: String) = true
    override fun secure(on: Boolean) = Unit
    override fun copySecret(text: String) = Unit
    override fun bars(darkIcons: Boolean) = Unit
    @Composable override fun Back(enabled: Boolean, onBack: () -> Unit) = Unit
}
