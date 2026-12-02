package com.example.pullhand

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.MotionEvent
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

enum class PullHandPhase { Idle, Pulling, Armed, Refreshing, Releasing, Cancelling }

@Stable
class PullHandState internal constructor() {
    var phase by mutableStateOf(PullHandPhase.Idle)
        internal set
    internal var enabled = false

    /** Requests one refresh on the UI thread. Repeated requests while busy are ignored. */
    fun refresh(): Boolean {
        if (!enabled || phase != PullHandPhase.Idle) return false
        phase = PullHandPhase.Refreshing
        return true
    }
}

@Composable
fun rememberPullHandState(): PullHandState = remember { PullHandState() }

private class PullGesture(
    val state: PullHandState,
    val scene: PullHandScene,
    val armedFeedback: () -> Unit,
) : NestedScrollConnection {
    var viewport by mutableStateOf(IntSize.Zero)
    val rest get() = scene.restPull(viewport.height)
    var frame by mutableIntStateOf(0)
    private var distance = 0f
    private var touchAction = MotionEvent.ACTION_CANCEL

    private val busy get() = state.phase in busyPhases

    private fun drag(delta: Float): Offset {
        val previous = distance
        distance = (distance + delta).coerceAtLeast(0f)
        val armed = scene.drag(distance, rest)
        if (armed && state.phase != PullHandPhase.Armed) armedFeedback()
        state.phase = when {
            armed -> PullHandPhase.Armed
            distance > 0 -> PullHandPhase.Pulling
            else -> PullHandPhase.Idle
        }
        frame++
        return Offset(0f, distance - previous)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = when {
        busy -> Offset(0f, available.y)
        state.enabled && source == NestedScrollSource.UserInput && distance > 0 && available.y < 0 -> drag(available.y)
        else -> Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (touchAction == MotionEvent.ACTION_DOWN && state.enabled && !busy &&
            source == NestedScrollSource.UserInput && available.y > 0)
            drag(available.y) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (distance == 0f && !busy) return Velocity.Zero
        if (distance > 0) {
            val commit = touchAction == MotionEvent.ACTION_UP && state.enabled && state.phase == PullHandPhase.Armed
            distance = 0f
            state.phase = if (commit) PullHandPhase.Refreshing else PullHandPhase.Cancelling
        }
        return Velocity(0f, available.y)
    }

    // A cancelled Compose drag can also dispatch a zero-velocity fling. Only
    // a real final UP may commit, including a deliberate slow release at rest.
    fun observeTouch(action: Int) {
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP -> touchAction = action
            MotionEvent.ACTION_CANCEL -> {
                touchAction = action
                cancelDrag()
            }
        }
    }

    private fun cancelDrag() {
        if (distance > 0) {
            distance = 0f
            state.phase = PullHandPhase.Cancelling
        }
    }

    fun reset() {
        distance = 0f
        scene.reset()
        frame++
        state.phase = PullHandPhase.Idle
    }
}

private val busyPhases = setOf(PullHandPhase.Refreshing, PullHandPhase.Releasing, PullHandPhase.Cancelling)

/** Readback is optional. The live page and hand can finish the release without it. */
private suspend fun GraphicsLayer.readSoftwareBitmap(): Bitmap? = try {
    val bitmap = toImageBitmap().asAndroidBitmap()
    if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (unavailable: RuntimeException) {
    null
}

private suspend fun frames(duration: Int, update: (Float) -> Unit) {
    val scale = coroutineContext[MotionDurationScale]
    var previous = withFrameNanos { it }
    var elapsed = 0f
    update(elapsed)
    while (elapsed < duration) {
        val now = withFrameNanos { it }
        val speed = scale?.scaleFactor ?: 1f
        elapsed = if (speed > 0) elapsed + (now - previous) / (1_000_000f * speed) else duration.toFloat()
        previous = now
        update(elapsed.coerceAtMost(duration.toFloat()))
    }
}

/**
 * Pull down at the top of the content to refresh. [onRefresh] runs once and the
 * release starts when it returns. Removing the component cancels the callback.
 * Put the page's opaque background inside [content] so it deforms with the text.
 */
@Composable
fun PullHandRefresh(
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    state: PullHandState = rememberPullHandState(),
    enabled: Boolean = true,
    topAnchor: Dp = 5.dp,
    contentGap: Dp = 7.dp,
    darkPaper: Boolean = isSystemInDarkTheme(),
    slotColor: Color = if (darkPaper) Color(0xff0e0b0a) else Color(0xff4d312d),
    rimColor: Color = if (darkPaper) Color(0xff513935) else Color(0xffd5bcae),
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val resources = LocalResources.current
    val scene = remember(resources, density.density) { PullHandScene(resources, density.density) }
    val haptic by rememberUpdatedState(LocalHapticFeedback.current)
    val gesture = remember(scene, state) {
        PullGesture(state, scene) { haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    }
    val refresh by rememberUpdatedState(onRefresh)
    val layer = rememberGraphicsLayer()
    var capture by remember(gesture) { mutableStateOf<CompletableDeferred<IntSize>?>(null) }
    val anchor = with(density) { topAnchor.toPx().coerceAtLeast(0f) }
    val top = with(density) { (topAnchor.coerceAtLeast(0.dp) + contentGap.coerceAtLeast(0.dp)).roundToPx() }

    SideEffect {
        state.enabled = enabled
        if (!enabled && (state.phase == PullHandPhase.Pulling || state.phase == PullHandPhase.Armed)) {
            state.phase = PullHandPhase.Cancelling
        }
    }
    DisposableEffect(gesture) {
        onDispose { state.enabled = false; gesture.reset() }
    }
    LaunchedEffect(gesture, state.phase) {
        val startPull = scene.pull
        when (state.phase) {
            PullHandPhase.Refreshing -> coroutineScope {
                val animated = ValueAnimator.areAnimatorsEnabled()
                val search = launch {
                    if (animated) frames(Int.MAX_VALUE) { scene.search(it, it, startPull, gesture.rest); gesture.frame++ }
                    else { scene.pull = 0f; gesture.frame++ }
                }
                try {
                    refresh()
                } catch (error: Throwable) {
                    gesture.reset()
                    throw error
                } finally {
                    search.cancelAndJoin()
                }
                if (animated && ValueAnimator.areAnimatorsEnabled()) state.phase = PullHandPhase.Releasing
                else gesture.reset()
            }
            PullHandPhase.Releasing -> coroutineScope {
                scene.beginRelease()
                val request = CompletableDeferred<IntSize>()
                val viewport = gesture.viewport
                capture = request
                val readback = launch {
                    val size = request.await()
                    if (size.width <= 0 || size.height <= 0) return@launch
                    val pixels = layer.readSoftwareBitmap() ?: return@launch
                    if (viewport != gesture.viewport) return@launch
                    val bounds = Rect(0, 0, size.width, size.height)
                    scene.capture(size.width, size.height, viewport.width / 2f, anchor,
                        top.toFloat(), gesture.rest) { it.drawBitmap(pixels, null, bounds, null) }
                    gesture.frame++
                }
                try {
                    frames(PullHandScene.RELEASE_MS) { scene.release(it, gesture.rest); gesture.frame++ }
                } finally {
                    readback.cancelAndJoin()
                    capture = null
                    gesture.reset()
                }
            }
            PullHandPhase.Cancelling -> {
                if (ValueAnimator.areAnimatorsEnabled()) frames(PullHandScene.CANCEL_MS) {
                    scene.cancel(it, startPull); gesture.frame++
                }
                gesture.reset()
            }
            else -> Unit
        }
    }

    val actionLabel = stringResource(R.string.pullhand_refresh_action_label)
    val blockTouches = if (state.phase in busyPhases) Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    } else Modifier

    Box(modifier.clipToBounds().onSizeChanged {
        gesture.viewport = it
        scene.discardSnapshot()
    }.semantics {
        if (enabled && state.phase == PullHandPhase.Idle)
            customActions = listOf(CustomAccessibilityAction(actionLabel, state::refresh))
    }.motionEventSpy { gesture.observeTouch(it.actionMasked) }
        .then(blockTouches).nestedScroll(gesture)
        .scrollable(rememberScrollableState { 0f }, Orientation.Vertical, enabled = enabled, overscrollEffect = null)
        .drawWithContent {
            @Suppress("UNUSED_EXPRESSION") gesture.frame // Observe the pose only in the draw phase.
            scene.colors(slotColor.toArgb(), rimColor.toArgb(), darkPaper)
            scene.draw(drawContext.canvas.nativeCanvas, size.width.roundToInt(), size.height.roundToInt(),
                0f, top.toFloat(), anchor) { drawContent() }
        }) {
        Box(Modifier.fillMaxSize().padding(top = with(density) { top.toDp() }).drawWithContent {
            val request = capture
            if (request != null && !request.isCompleted) {
                val strip = IntSize(size.width.roundToInt(), scene.captureHeight(size.height.roundToInt()))
                if (strip.width > 0 && strip.height > 0) layer.record(size = strip) {
                    this@drawWithContent.drawContent()
                }
                request.complete(strip)
            }
            drawContent()
        }) { content() }
    }
}
