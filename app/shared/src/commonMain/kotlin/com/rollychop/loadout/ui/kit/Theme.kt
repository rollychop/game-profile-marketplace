package com.rollychop.loadout.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rollychop.loadout.shared.Res
import com.rollychop.loadout.shared.big_shoulders_bold
import com.rollychop.loadout.shared.manrope_bold
import com.rollychop.loadout.shared.manrope_medium
import org.jetbrains.compose.resources.Font

object Ink {
    val bg = Color(0xFF111412)
    val surface = Color(0xFF1D231F)
    val raised = Color(0xFF2B332D)
    val line = Color(0xFF3A443D)
    val outline = Color(0xFF849186)
    val text = Color(0xFFF2EFE6)
    val muted = Color(0xFFA9B2A8)
    val accent = Color(0xFFFFB43D)
    val onAccent = Color(0xFF161100)
    val checked = Color(0xFF5FD3B0)
    val pending = Color(0xFFFFD66B)
    val danger = Color(0xFFFF7A66)
    val scrim = Color(0xB3060807)
}

@Immutable
class Type(display: FontFamily, body: FontFamily) {
    val hero = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 40.sp)
    val title = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp)
    val price = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 26.sp)
    val stat = TextStyle(fontFamily = display, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp)
    val strong = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp)
    val small = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
    val label = TextStyle(fontFamily = body, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp)
}

val LocalType = staticCompositionLocalOf<Type> { error("No theme") }
val type: Type @Composable get() = LocalType.current

@Composable
fun Theme(content: @Composable () -> Unit) {
    val display = FontFamily(Font(Res.font.big_shoulders_bold, FontWeight.Bold))
    val body = FontFamily(Font(Res.font.manrope_medium, FontWeight.Medium), Font(Res.font.manrope_bold, FontWeight.Bold))
    CompositionLocalProvider(LocalType provides remember(display, body) { Type(display, body) }, content = content)
}
