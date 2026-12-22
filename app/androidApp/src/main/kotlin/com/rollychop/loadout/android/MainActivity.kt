package com.rollychop.loadout.android

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.rollychop.loadout.AndroidPlatform
import com.rollychop.loadout.App
import com.rollychop.loadout.AppGraph

class LoadoutApp : Application() {
    val platform by lazy { AndroidPlatform(this, BuildConfig.API_URL, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) }
    val graph by lazy { AppGraph(platform) }
}

class MainActivity : ComponentActivity() {
    private val app get() = application as LoadoutApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        app.platform.activity = this
        if (savedInstanceState == null) follow(intent)
        setContent { App(app.graph) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); follow(intent) }

    /** loadout://order/ID from the payment page. A push notification will use the same path in its "link" extra. */
    private fun follow(intent: Intent?) {
        val path = intent?.data?.takeIf { it.scheme == "loadout" }?.let { "${it.host}${it.path.orEmpty()}" } ?: intent?.getStringExtra("link") ?: return
        app.graph.openPath(path.trimEnd('/'))
    }

    override fun onDestroy() { if (app.platform.activity === this) app.platform.activity = null; super.onDestroy() }
}
