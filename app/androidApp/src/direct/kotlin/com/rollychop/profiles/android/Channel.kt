package com.rollychop.profiles.android

import android.content.Context
import com.rollychop.profiles.AndroidPlatform

/** The copy shared as a file. It fetches its own updates, which Google Play forbids, so none of this is in the Play copy. */
fun AndroidPlatform.connect(context: Context) {
    channel = "direct"
    updater = FileUpdater(context, versionCode) { activity }
}
