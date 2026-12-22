package com.rollychop.profiles.ui.kit

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One hand-drawn set: 24 grid, 2dp stroke, square ends. */
object Icons {
    private fun draw(path: String, fill: Boolean = false): ImageVector = ImageVector.Builder("i", 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes(path), fill = if (fill) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f, strokeLineCap = StrokeCap.Square, strokeLineJoin = StrokeJoin.Miter,
    ).build()

    val home = draw("M4 11L12 4L20 11V20H14V14H10V20H4Z")
    val browse = draw("M4 5H20M4 12H20M4 19H13")
    val save = draw("M6 4H18V20L12 15.5L6 20Z")
    val saved = draw("M6 4H18V20L12 15.5L6 20Z", fill = true)
    val orders = draw("M5 3.5L7.3 5L9.7 3.5L12 5L14.3 3.5L16.7 5L19 3.5V20.5L16.7 19L14.3 20.5L12 19L9.7 20.5L7.3 19L5 20.5ZM9 10H15M9 14H15")
    val search = draw("M10.5 4A6.5 6.5 0 1 1 10.5 17A6.5 6.5 0 1 1 10.5 4ZM15.5 15.5L20 20")
    val bell = draw("M6 17V10A6 6 0 0 1 18 10V17ZM4 17H20M10.5 20.5H13.5")
    val gear = draw("M4 7H10M16 7H20M4 17H8M14 17H20M10 4.5H16V9.5H10ZM8 14.5H14V19.5H8Z")
    val back = draw("M20 12H5M11 5.5L4.5 12L11 18.5")
    val close = draw("M6 6L18 18M18 6L6 18")
    val check = draw("M5 12.5L10 17.5L19 7")
    val clock = draw("M12 4A8 8 0 1 1 12 20A8 8 0 1 1 12 4ZM12 8V12.5L15 14.5")
    val alert = draw("M12 4L21 20H3ZM12 10V14M12 17V17.1")
    val filter = draw("M4 6H20M7 12H17M10 18H14")
    val sort = draw("M8 5V19M4.5 15.5L8 19L11.5 15.5M16 19V5M12.5 8.5L16 5L19.5 8.5")
    val copy = draw("M9 9H20V20H9ZM15 9V4H4V15H9")
    val chevron = draw("M9 5.5L15.5 12L9 18.5")
    val lock = draw("M6 11H18V20H6ZM8.5 11V7.5A3.5 3.5 0 0 1 15.5 7.5V11")
    val refund = draw("M4 5V10H9M4.5 10A8 8 0 1 1 4.5 15")
    val medal = draw("M8 3L10.5 8M16 3L13.5 8M12 8.5A6 6 0 1 1 12 20.5A6 6 0 1 1 12 8.5ZM12 12V17")
    val star = draw("M12 3.5L14.6 9L20.5 9.7L16.1 13.8L17.3 19.8L12 16.8L6.7 19.8L7.9 13.8L3.5 9.7L9.4 9Z")
    val cup = draw("M7 4H17V10A5 5 0 0 1 7 10ZM7 6H3.5V7.5A3.5 3.5 0 0 0 7 11M17 6H20.5V7.5A3.5 3.5 0 0 1 17 11M12 15V20M8 20H16")
    val help = draw("M12 4A8 8 0 1 1 12 20A8 8 0 1 1 12 4ZM9.5 10A2.5 2.5 0 1 1 12 12.5V13.5M12 16.5V16.6")
}

@Composable
fun Icon(icon: ImageVector, tint: Color = Ink.text, size: Dp = 22.dp, description: String? = null, modifier: Modifier = Modifier) =
    Image(rememberVectorPainter(icon), description, modifier.size(size), colorFilter = ColorFilter.tint(tint))
