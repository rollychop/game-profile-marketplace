package com.rollychop.profiles.android

import android.content.Context
import com.rollychop.profiles.AndroidPlatform

/** The copy for Google Play: Play Billing, and updates only through Google Play, as its rules demand. */
fun AndroidPlatform.connect(context: Context) {
    channel = "play"
    store = PlayStore(context) { activity }
    updater = PlayUpdater(context) { activity }
}
