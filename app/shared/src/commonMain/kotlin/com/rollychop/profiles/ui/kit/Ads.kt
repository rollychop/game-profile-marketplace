package com.rollychop.profiles.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rollychop.profiles.AppGraph

/** Sizes the ad platform's own view must follow, so the empty place and the ad are equally tall. */
object AdSize {
    val pad = 12.dp
    val gap = 8.dp
    /** Video ads must be at least this wide and tall. */
    val media = 120.dp
    val button = 48.dp
    /** One line of label, two of title and two of text, above the button. They grow with the person's text size. */
    val height: Dp @Composable get() = with(LocalDensity.current) { type.label.lineHeight.toDp() + type.strong.lineHeight.toDp() * 2 + type.small.lineHeight.toDp() * 2 } + pad * 2 + gap + button
}

/** A place for one ad. It has the same height before, during and after loading. */
@Composable
fun AdCard(g: AppGraph, name: String, modifier: Modifier = Modifier) {
    val slot = g.ads.slot(name) ?: return
    DisposableEffect(slot) { g.ads.enter(slot); onDispose { g.ads.leave(slot) } }
    Box(modifier.fillMaxWidth().height(AdSize.height).background(Ink.surface, Corner).border(1.dp, Ink.line, Corner)) {
        val ad = slot.ad
        if (ad != null) key(ad) { ad.Draw(Modifier.fillMaxSize()) } else Text("Ad", type.label, Ink.muted, Modifier.padding(AdSize.pad))
    }
}
