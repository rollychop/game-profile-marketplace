package com.rollychop.profiles.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.libraries.ads.mobile.sdk.nativead.MediaView
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAd
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdView
import com.rollychop.profiles.data.LoadedAd
import com.rollychop.profiles.ui.kit.AdSize
import com.rollychop.profiles.ui.kit.Ink
import com.rollychop.profiles.ui.kit.Palette
import com.rollychop.profiles.ui.kit.Type
import com.rollychop.profiles.ui.kit.type

class AdMobAd(private val ad: NativeAd) : LoadedAd {
    @Composable override fun Draw(modifier: Modifier) {
        val (look, fonts, density) = Triple(Ink.look, type, LocalDensity.current)
        AndroidView({ AdCardView(it).apply { style(look, fonts, density); runCatching { show(ad) } } }, modifier, onRelease = { it.release() }) { it.style(look, fonts, density) }
    }
    override fun close() = ad.destroy()
}

/** The network counts views and taps on its own view, so this card is made of plain views that copy the app's look. */
@SuppressLint("ViewConstructor", "SetTextI18n")
private class AdCardView(context: Context) : FrameLayout(context) {
    private val media = MediaView(context).apply { imageScaleType = ImageView.ScaleType.CENTER_CROP }
    private val badge = line(1).apply { text = "Ad" }
    private val title = line(2)
    private val body = line(2)
    private val button = line(1).apply { gravity = Gravity.CENTER }
    private val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val row = LinearLayout(context)
    private val root = NativeAdView(context)
    private var styled: Any? = null

    init {
        // The words take what is left, so tall letters can never push the button out.
        text.addView(badge); text.addView(title); text.addView(body)
        words.addView(text, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        words.addView(button)
        row.addView(media); row.addView(words)
        root.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** Lets go of this view only. The ad itself lives on for when its place scrolls back. */
    fun release() = root.destroy()

    fun show(ad: NativeAd) {
        title.text = ad.headline
        body.text = ad.body
        // The advertiser stands beside the label when the network names one.
        badge.text = listOfNotNull("Ad", (ad.advertiser ?: ad.store)?.takeIf { it.isNotBlank() }).joinToString("  ")
        button.text = ad.callToAction
        button.visibility = if (ad.callToAction.isNullOrBlank()) View.INVISIBLE else View.VISIBLE
        root.headlineView = title
        root.bodyView = body
        root.callToActionView = button
        root.registerNativeAd(ad, media)
    }

    fun style(look: Palette, fonts: Type, d: Density) {
        val now = Triple(look, fonts, d)
        if (styled == now) return
        styled = now
        fun px(v: Dp) = with(d) { v.roundToPx() }
        val pad = px(AdSize.pad)
        row.setPadding(pad, pad, pad, pad)
        media.layoutParams = LinearLayout.LayoutParams(px(AdSize.media), LinearLayout.LayoutParams.MATCH_PARENT).apply { marginEnd = pad }
        words.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        button.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(AdSize.button))
        // Room for the network's own "why this ad" mark in the corner.
        badge.setPadding(0, 0, px(24.dp), 0)
        set(badge, fonts.label, look.muted, true, d)
        set(title, fonts.strong, look.text, true, d)
        set(body, fonts.small, look.muted, false, d)
        set(button, fonts.strong, look.onAccent, true, d)
        button.setPadding(pad, 0, pad, 0)
        button.background = GradientDrawable().apply { setColor(look.accent.toArgb()); cornerRadius = px(look.buttonDp).toFloat() }
    }

    private fun line(max: Int) = TextView(context).apply { maxLines = max; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false; if (Build.VERSION.SDK_INT >= 28) isFallbackLineSpacing = false }
    private fun set(v: TextView, s: TextStyle, color: Color, bold: Boolean, d: Density) = with(d) {
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, s.fontSize.toPx())
        v.setTextColor(color.toArgb())
        v.typeface = font(v.context, bold)
        val tall = s.lineHeight.toPx()
        v.setLineSpacing(tall - v.paint.getFontMetrics(null), 1f)
    }

    private companion object {
        private val fonts = mutableMapOf<Boolean, Typeface>()
        /** The same files the shared screens use. */
        fun font(c: Context, bold: Boolean) = fonts.getOrPut(bold) {
            runCatching { Typeface.createFromAsset(c.assets, "composeResources/com.rollychop.profiles.shared/font/${if (bold) "manrope_bold" else "manrope_medium"}.ttf") }.getOrDefault(if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT)
        }
    }
}
