package com.rollychop.loadout

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

class AndroidPlatform(context: Context, override val apiUrl: String, override val versionCode: Int, override val versionName: String) : Platform {
    private val prefs = context.getSharedPreferences("loadout", Context.MODE_PRIVATE)
    var activity: Activity? = null

    override fun read(key: String): String? = prefs.getString(key, null)
    override fun write(key: String, value: String?) = prefs.edit().putString(key, value).apply()
    override fun open(url: String): Boolean = try {
        activity?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) != null
    } catch (e: ActivityNotFoundException) {
        false
    }
    override fun secure(on: Boolean) {
        activity?.window?.run { if (on) addFlags(WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    @Composable override fun Back(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)
}
