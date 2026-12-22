package com.rollychop.profiles.ui.kit

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

@Composable
fun Text(text: String, style: TextStyle = type.body, color: Color = Ink.text, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, align: TextAlign? = null, strike: Boolean = false) =
    BasicText(text, modifier, style.merge(TextStyle(color = color, textAlign = align ?: TextAlign.Unspecified, textDecoration = if (strike) TextDecoration.LineThrough else null)), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable fun Title(text: String, modifier: Modifier = Modifier) = Text(text, type.title, modifier = modifier.semantics { heading() })

/** Our touch feedback: a small springy press and no ripple. Shows a ring for keyboard focus. */
fun Modifier.tap(label: String? = null, role: Role? = Role.Button, enabled: Boolean = true, depth: Float = 0.97f, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val scale = animateFloatAsState(if (pressed) depth else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
    graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .drawWithContent {
            drawContent()
            if (focused) drawRoundRect(Ink.text, cornerRadius = CornerRadius(Ink.look.cornerDp.toPx()), style = Stroke(2.dp.toPx()))
        }
        .clickable(source, null, enabled, label, role, onClick)
}

enum class Look { Main, Plain, Quiet, Danger }

@Composable
fun Btn(text: String, modifier: Modifier = Modifier, look: Look = Look.Main, icon: ImageVector? = null, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    val on = enabled && !busy
    val fg = when { !enabled -> Ink.muted; look == Look.Main -> Ink.onAccent; look == Look.Danger -> Ink.danger; else -> Ink.text }
    val shape = when { !enabled && look == Look.Main -> Modifier.background(Ink.raised, ButtonCorner); look == Look.Main -> Modifier.background(Ink.accent, ButtonCorner); look == Look.Quiet -> Modifier; else -> Modifier.border(1.dp, if (enabled) Ink.outline else Ink.line, ButtonCorner) }
    Row(
        modifier.tap(enabled = on, onClick = onClick).then(shape).heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icon != null && !busy) { Icon(icon, fg, 20.dp); Spacer(Modifier.width(8.dp)) }
        Text(if (busy) "One moment…" else text, type.strong, fg, align = TextAlign.Center)
    }
}

@Composable
fun IconBtn(icon: ImageVector, description: String, modifier: Modifier = Modifier, tint: Color = Ink.text, onClick: () -> Unit) =
    Box(modifier.size(48.dp).tap(depth = 0.88f, onClick = onClick).semantics { contentDescription = description }, Alignment.Center) { Icon(icon, tint) }

@Composable
fun Chip(text: String, on: Boolean = false, modifier: Modifier = Modifier, trailing: ImageVector? = null, trailingLabel: String? = null, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = 48.dp).then(modifier).tap(trailingLabel, role = if (trailing == null) Role.Checkbox else Role.Button, onClick = onClick).semantics { selected = on }, Alignment.Center) {
        Row(Modifier.background(if (on) Ink.text else Ink.surface, ButtonCorner).border(1.dp, if (on) Ink.text else Ink.line, ButtonCorner).heightIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, type.small, if (on) Ink.bg else Ink.text, lines = 1)
            if (trailing != null) { Spacer(Modifier.width(6.dp)); Icon(trailing, if (on) Ink.bg else Ink.muted, 14.dp) }
        }
    }

/** A fact with an icon and a word, never colour alone. */
@Composable
fun Mark(text: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    Row(modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Icon(icon, color, 15.dp); Text(text, type.label, color, lines = lines) }

/** True when the reader uses large text. Side-by-side parts then stack, so prices and names are never cut. */
val roomy: Boolean @Composable get() = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String = "", error: String? = null, big: Boolean = false, lines: Int = 1,
    options: KeyboardOptions = KeyboardOptions.Default, onDone: (() -> Unit)? = null, leading: ImageVector? = null, trailing: (@Composable () -> Unit)? = null, showLabel: Boolean = true, focus: Boolean = false,
) {
    val ask = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { ask.requestFocus() }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        if (showLabel) Text(label, type.label, Ink.muted)
        val style = (if (big) type.title else type.body).merge(TextStyle(color = Ink.text))
        BasicTextField(
            value, onChange, Modifier.fillMaxWidth().focusRequester(ask).semantics { contentDescription = label; if (error != null) error(error) },
            textStyle = style, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else lines + 4,
            keyboardOptions = options, keyboardActions = KeyboardActions(onAny = { onDone?.invoke() ?: defaultKeyboardAction(options.imeAction) }), interactionSource = source, cursorBrush = SolidColor(Ink.accent),
            decorationBox = { inner ->
                Row(
                    Modifier.background(Ink.surface, Corner).border(if (focused) 2.dp else 1.dp, if (error != null) Ink.danger else if (focused) Ink.text else Ink.outline, Corner)
                        .heightIn(min = 52.dp).padding(start = 14.dp, end = if (trailing == null) 14.dp else 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leading != null) { Icon(leading, Ink.muted, 20.dp); Spacer(Modifier.width(10.dp)) }
                    Box(Modifier.weight(1f).padding(vertical = if (lines > 1) 12.dp else 4.dp), if (lines > 1) Alignment.TopStart else Alignment.CenterStart) {
                        if (value.isEmpty() && hint.isNotEmpty()) Text(hint, type.body, Ink.muted, lines = 1)
                        inner()
                    }
                    trailing?.invoke()
                }
            },
        )
        if (error != null) Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp)) { Icon(Icons.alert, Ink.danger, 16.dp); Text(error, type.small, Ink.danger) }
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().background(Ink.bg).statusBarsPadding().heightIn(min = 60.dp).padding(start = if (onBack == null) Gutter else 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconBtn(Icons.back, "Back", onClick = onBack)
        Title(title, Modifier.weight(1f).padding(start = if (onBack == null) 0.dp else 4.dp))
        actions()
    }

/** Ticket outline, plus a bite on each side where the price stub begins. The CMS can turn the bites off. */
class TicketShape(private val stub: Dp, private val fromTop: Boolean, private val look: Palette) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): androidx.compose.ui.graphics.Outline = with(density) {
        if (!look.ticket) return look.corner.createOutline(size, layoutDirection, density)
        val r = 6.dp.toPx()
        val y = if (fromTop) stub.toPx() else size.height - stub.toPx()
        val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(look.cornerDp.toPx()))) }
        val bites = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(Offset(0f, y), r))
            addOval(androidx.compose.ui.geometry.Rect(Offset(size.width, y), r))
        }
        androidx.compose.ui.graphics.Outline.Generic(Path.combine(PathOperation.Difference, body, bites))
    }
}
@Composable fun ticket(stub: Dp, fromTop: Boolean = false): Shape { val look = Ink.look; return remember(look, stub, fromTop) { TicketShape(stub, fromTop, look) } }

/** Perforated line where the stub tears off. */
fun Modifier.perforation() = drawBehind {
    val dash = 5.dp.toPx()
    val side = if (Ink.look.ticket) 12.dp.toPx() else 0f
    drawLine(if (Ink.look.ticket) Ink.outline else Ink.line, Offset(side, 0f), Offset(size.width - side, 0f), 1.dp.toPx(), pathEffect = if (Ink.look.ticket) PathEffect.dashPathEffect(floatArrayOf(dash, dash)) else null)
}

/** Card background and border in any shape. The path is built once per size, not once per frame. */
fun Modifier.sheet(shape: Shape, fill: Color = Ink.surface, edge: Color = Ink.line) = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    onDrawBehind { drawOutline(outline, fill); drawOutline(outline, edge, style = Stroke(1.dp.toPx())) }
}

@Composable
fun Panel(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(Gutter), gap: Dp = room(12), content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(Ink.surface, Corner).border(1.dp, Ink.line, Corner).padding(padding), Arrangement.spacedBy(gap), content = content)

/** Static on purpose: a moving shimmer costs frames on cheap phones. */
@Composable fun Bone(modifier: Modifier) = Box(modifier.background(Ink.surface, Corner))

@Composable
fun Empty(icon: ImageVector, title: String, body: String, action: String? = null, modifier: Modifier = Modifier, onAction: () -> Unit = {}) =
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Icon(icon, Ink.muted, 40.dp)
        Text(title, type.title, align = TextAlign.Center)
        Text(body, type.body, Ink.muted, align = TextAlign.Center)
        if (action != null) { Spacer(Modifier.size(6.dp)); Btn(action, onClick = onAction) }
    }
