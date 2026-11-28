// Adapted from the Backdrop Catalog (https://github.com/Kyant0/AndroidLiquidGlass, tag 1.0.0):
// components/LiquidSlider.kt. Copyright Kyant0, licensed under the Apache License 2.0. Modified for ZenGram:
// value 0..1, reports drag start/stop, plain colors from Telegram.
package org.telegram.zengram

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest

internal class ZenSliderModel {
    var progress by mutableFloatStateOf(0f)
    var accent by mutableIntStateOf(0xFF0088FF.toInt())
    var backdropColor by mutableIntStateOf(0xFFFFFFFF.toInt())
    var dark by mutableStateOf(false)
    var listener: ZenSliderView.Listener? = null
}

/** Liquid glass slider (Backdrop Catalog LiquidSlider), value 0..1. */
class ZenSliderView(context: Context) : FrameLayout(context) {

    interface Listener {
        /** [stop] is true when the finger lifts or the track is tapped. */
        fun onDrag(stop: Boolean, progress: Float)
        fun onPressed(pressed: Boolean)
    }

    private val model = ZenSliderModel()
    private val composeView = ComposeView(context)

    init {
        composeView.setContent { ZenSlider(model) }
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setListener(listener: Listener?) {
        model.listener = listener
    }

    /** Sets the value from the outside. Does not call the listener. */
    fun setProgress(progress: Float) {
        model.progress = progress.coerceIn(0f, 1f)
    }

    fun getProgress(): Float = model.progress

    fun setAccent(argb: Int) {
        model.accent = argb
    }

    fun setBackdropColor(argb: Int) {
        model.backdropColor = argb
    }

    fun setDark(dark: Boolean) {
        model.dark = dark
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onAttachedToWindow() {
        ZenViewTreeOwners.ensure(rootView)
        super.onAttachedToWindow()
    }
}

@Composable
internal fun ZenSlider(model: ZenSliderModel) {
    val accentColor = Color(model.accent)
    val trackColor =
        if (!model.dark) Color(0xFF787878).copy(0.2f)
        else Color(0xFF787880).copy(0.36f)
    val trackBackdrop = rememberLayerBackdrop()
    val rowColor = Color(model.backdropColor)
    val backdrop = rememberCanvasBackdrop { drawRect(rowColor) }

    BoxWithConstraints(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.CenterStart
    ) {
        val trackWidth = constraints.maxWidth
        val animationScope = rememberCoroutineScope()
        val anim = remember(animationScope) {
            ZenDampedDragAnimation(
                animationScope = animationScope,
                initialValue = model.progress,
                valueRange = 0f..1f,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.5f,
                onDragStarted = { model.listener?.onPressed(true) },
                onDragStopped = {
                    model.listener?.onDrag(true, targetValue)
                    model.listener?.onPressed(false)
                },
                onDrag = { _, dragAmount ->
                    val delta = dragAmount.x / trackWidth
                    val value = (targetValue + delta).coerceIn(0f, 1f)
                    model.progress = value
                    model.listener?.onDrag(false, value)
                }
            )
        }
        LaunchedEffect(anim) {
            snapshotFlow { model.progress }
                .collectLatest { value ->
                    if (anim.targetValue != value) {
                        anim.updateValue(value)
                    }
                }
        }

        Box(Modifier.layerBackdrop(trackBackdrop)) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(trackColor)
                    .pointerInput(animationScope) {
                        detectTapGestures { position ->
                            val target = (position.x / trackWidth).coerceIn(0f, 1f)
                            anim.animateToValue(target)
                            model.progress = target
                            model.listener?.onDrag(true, target)
                        }
                    }
                    .height(6f.dp)
                    .fillMaxWidth()
            )

            Box(
                Modifier
                    .clip(CircleShape)
                    .background(accentColor)
                    .height(6f.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val width = (constraints.maxWidth * anim.progress).fastRoundToInt()
                        layout(width, placeable.height) {
                            placeable.place(0, 0)
                        }
                    }
            )
        }

        Box(
            Modifier
                .graphicsLayer {
                    translationX =
                        (-size.width / 2f + trackWidth * anim.progress)
                            .fastCoerceIn(-size.width / 4f, trackWidth - size.width * 3f / 4f)
                }
                .then(anim.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberBackdrop(trackBackdrop) { drawBackdrop ->
                            val progress = anim.pressProgress
                            val scaleX = lerp(2f / 3f, 1f, progress)
                            val scaleY = lerp(0f, 1f, progress)
                            scale(scaleX, scaleY) {
                                drawBackdrop()
                            }
                        }
                    ),
                    shape = { CircleShape },
                    effects = {
                        val progress = anim.pressProgress
                        blur(8f.dp.toPx() * (1f - progress))
                        lens(
                            10f.dp.toPx() * progress,
                            14f.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = anim.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 4f.dp,
                            color = Color.Black.copy(alpha = 0.05f)
                        )
                    },
                    innerShadow = {
                        val progress = anim.pressProgress
                        InnerShadow(
                            radius = 4f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = anim.scaleX
                        scaleY = anim.scaleY
                        val velocity = anim.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = anim.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress))
                    }
                )
                .size(40f.dp, 24f.dp)
        )
    }
}
