package com.rollychop.profiles.ui.kit

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rollychop.profiles.model.ThemeSpec
import com.rollychop.profiles.shared.Res
import com.rollychop.profiles.shared.big_shoulders_bold
import com.rollychop.profiles.shared.manrope_bold
import com.rollychop.profiles.shared.manrope_medium
import org.jetbrains.compose.resources.Font

/** One complete look. The defaults are the built-in one. */
@Immutable
class Palette(spec: ThemeSpec = ThemeSpec()) {
    private val given = spec.colors
    private fun pick(name: String, own: Long): Color = given[name]?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: Color(own)
    val bg = pick("bg", 0xFF111412)
    val surface = pick("surface", 0xFF1D231F)
    val raised = pick("raised", 0xFF2B332D)
    val line = pick("line", 0xFF3A443D)
    val outline = pick("outline", 0xFF849186)
    val text = pick("text", 0xFFF2EFE6)
    val muted = pick("muted", 0xFFA9B2A8)
    val accent = pick("accent", 0xFFFFB43D)
    val onAccent = pick("onAccent", 0xFF161100)
    val checked = pick("checked", 0xFF5FD3B0)
    val pending = pick("pending", 0xFFFFD66B)
    val danger = pick("danger", 0xFFFF7A66)
    val scrim = Color(0xB3060807)
    val light = bg.luminance() > 0.4f
    val cornerDp = spec.corner.coerceIn(0, 24).dp
    val corner = RoundedCornerShape(cornerDp)
    val buttonDp = spec.buttonCorner.coerceIn(0, 28).dp
    val button = RoundedCornerShape(buttonDp)
    val textScale = spec.textScale.coerceIn(0.9f, 1.2f)
    val spacing = spec.spacing.coerceIn(0.75f, 1.4f)
    val ticket = spec.ticket
}

/** The colours in use now. Reading one inside a screen redraws that part when the look changes. */
object Ink {
    var look by mutableStateOf(Palette())
        private set
    fun use(spec: ThemeSpec) { look = Palette(spec) }
    val bg get() = look.bg
    val surface get() = look.surface
    val raised get() = look.raised
    val line get() = look.line
    val outline get() = look.outline
    val text get() = look.text
    val muted get() = look.muted
    val accent get() = look.accent
    val onAccent get() = look.onAccent
    val checked get() = look.checked
    val pending get() = look.pending
    val danger get() = look.danger
    val scrim get() = look.scrim
    /** On top of [scrim], which is dark in every look. */
    val onScrim = Color(0xFFF2EFE6)
}
val Corner: Shape get() = Ink.look.corner
val ButtonCorner: Shape get() = Ink.look.button
val Gutter: Dp get() = 16.dp * Ink.look.spacing
/** A gap that follows the spacing set in the CMS. */
fun room(dp: Int): Dp = dp.dp * Ink.look.spacing

@Immutable
class Type(display: FontFamily, body: FontFamily, k: Float) {
    val hero = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (40 * k).sp, lineHeight = (46 * k).sp)
    val title = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (26 * k).sp, lineHeight = (30 * k).sp)
    val price = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (24 * k).sp, lineHeight = (26 * k).sp)
    val stat = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = (18 * k).sp, lineHeight = (20 * k).sp)
    val strong = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = (15 * k).sp, lineHeight = (20 * k).sp)
    val body = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = (15 * k).sp, lineHeight = (22 * k).sp)
    val small = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = (13 * k).sp, lineHeight = (18 * k).sp)
    val label = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = (12 * k).sp, lineHeight = (16 * k).sp)
}

val LocalType = staticCompositionLocalOf<Type> { error("No theme") }
val type: Type @Composable get() = LocalType.current

@Composable
fun Theme(content: @Composable () -> Unit) {
    val display = FontFamily(Font(Res.font.big_shoulders_bold, FontWeight.Bold))
    val body = FontFamily(Font(Res.font.manrope_medium, FontWeight.Medium), Font(Res.font.manrope_bold, FontWeight.Bold))
    CompositionLocalProvider(LocalType provides remember(display, body, Ink.look.textScale) { Type(display, body, Ink.look.textScale) }, content = content)
}
