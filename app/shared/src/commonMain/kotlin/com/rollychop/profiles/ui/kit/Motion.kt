package com.rollychop.profiles.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Lets a listing picture fly from its card to the detail page. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalShared = compositionLocalOf<Pair<SharedTransitionScope, AnimatedVisibilityScope>?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.shared(key: String?): Modifier {
    val (transition, visibility) = LocalShared.current ?: return this
    if (key == null) return this
    return with(transition) { this@shared.sharedBounds(rememberSharedContentState(key), visibility) }
}

/** Shows sheets and short messages above every screen. */
class Overlay {
    var sheet by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
        private set
    var title by mutableStateOf("")
        private set
    var open by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    fun show(title: String, content: @Composable ColumnScope.() -> Unit) { this.title = title; sheet = content; open = true }
    fun close() { open = false }
    fun gone() { if (!open) sheet = null }
    fun say(text: String) { message = text }
}
val LocalOverlay = staticCompositionLocalOf<Overlay> { error("No overlay") }

@Composable
fun BoxScope.OverlayHost(o: Overlay, bottom: Dp) {
    if (o.sheet != null) Sheet(o)
    var last by remember { mutableStateOf("") }
    o.message?.let { last = it }
    LaunchedEffect(o.message) { if (o.message != null) { delay(3500); o.message = null } }
    AnimatedVisibility(o.message != null, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(bottom = bottom + 12.dp, start = 16.dp, end = 16.dp), enter = fadeIn(tween(150)) + slideInVertically { it / 2 }, exit = fadeOut(tween(150))) {
        Text(last, type.small, Ink.bg, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }.background(Ink.text, Corner).padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

/** Follows the finger and closes on a flick down, a tap outside or Back. */
@Composable
private fun BoxScope.Sheet(o: Overlay) {
    val top = Ink.look.cornerDp.coerceAtLeast(8.dp).let { RoundedCornerShape(topStart = it, topEnd = it) }
    val scope = rememberCoroutineScope()
    var height by remember { mutableFloatStateOf(0f) }
    val y = remember { Animatable(1f) } // 0 is open, 1 is hidden
    LaunchedEffect(o.open, height > 0f) {
        if (height == 0f) return@LaunchedEffect
        if (o.open) y.animateTo(0f, spring(0.86f, 420f)) else { y.animateTo(1f, tween(180)); o.gone() }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - y.value.coerceIn(0f, 1f) }.background(Ink.scrim).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { o.close() })
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight * 0.9f).onSizeChanged { height = it.height.toFloat() }
                .graphicsLayer { translationY = y.value.coerceAtLeast(0f) * size.height; alpha = if (height == 0f) 0f else 1f }
                .semantics { paneTitle = o.title }
                .background(Ink.surface, top).border(1.dp, Ink.line, top)
                .clickable(remember { MutableInteractionSource() }, null, enabled = false) {}
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            Column(
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { d -> scope.launch { y.snapTo((y.value + d / height).coerceIn(0f, 1f)) } }, Orientation.Vertical,
                    onDragStopped = { v -> if (v > 900f || y.value > 0.35f) o.close() else y.animateTo(0f, spring(0.86f, 420f)) },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(36.dp).height(4.dp).background(Ink.outline, Corner))
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Title(o.title, Modifier.weight(1f)); IconBtn(Icons.close, "Close", onClick = o::close)
                }
            }
            o.sheet?.invoke(this)
        }
    }
}

/** Pull to refresh: the list follows the finger and a ticket edge fills up. */
@Composable
fun Pull(onRefresh: () -> kotlinx.coroutines.Job?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    var asked by remember { mutableStateOf(false) }
    val refresh by androidx.compose.runtime.rememberUpdatedState(onRefresh)
    val link = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pull.value <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                val used = available.y.coerceAtLeast(-pull.value)
                scope.launch { pull.snapTo((pull.value + used).coerceAtLeast(0f)) }
                return Offset(0f, used)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                scope.launch { pull.snapTo(pull.value + available.y * 0.45f) }
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull.value == 0f) return Velocity.Zero
                if (pull.value > 150f && !asked) { asked = true; val job = refresh(); scope.launch { try { pull.animateTo(110f, spring(0.8f, 500f)); job?.join() } finally { asked = false }; pull.animateTo(0f, spring(1f, 500f)) } } else if (!asked) pull.animateTo(0f, spring(1f, 500f))
                return available
            }
        }
    }
    Box(modifier.nestedScroll(link)) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 10.dp).graphicsLayer { alpha = (pull.value / 110f).coerceIn(0f, 1f); translationY = pull.value * 0.2f }.semantics { if (asked) contentDescription = "Refreshing" }) {
            Row {
                repeat(5) { i ->
                    Box(Modifier.padding(2.dp).size(8.dp, 4.dp).graphicsLayer { alpha = if (pull.value > 28f * (i + 1)) 1f else 0.25f }.background(Ink.accent))
                }
            }
        }
        Box(Modifier.graphicsLayer { translationY = pull.value }, content = content)
    }
}
