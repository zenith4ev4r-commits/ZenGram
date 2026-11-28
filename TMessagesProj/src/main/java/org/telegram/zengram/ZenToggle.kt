// Adapted from the Backdrop Catalog (https://github.com/Kyant0/AndroidLiquidGlass, tag 1.0.0):
// components/LiquidToggle.kt. Copyright Kyant0, licensed under the Apache License 2.0. Modified for ZenGram:
// driven from outside (the list row owns the touch), sized for a settings row, plain colors from Telegram.
package org.telegram.zengram

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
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

private const val TRACK_W = 52f
private const val TRACK_H = 28f
private const val THUMB_W = 34f
private const val THUMB_H = 24f
private const val PAD = 2f

internal class ZenToggleModel {
    var checked by mutableStateOf(false)
    var pressed by mutableStateOf(false)
    var accent by mutableIntStateOf(0xFF34C759.toInt())
    var backdropColor by mutableIntStateOf(0xFFFFFFFF.toInt())
    var dark by mutableStateOf(false)

    /** Not state: tells the collector how to apply the change that is being made right now. */
    @Volatile
    var animate: Boolean = false
}

/**
 * Liquid glass switch (Backdrop Catalog LiquidToggle) for a list row. It draws only; the row keeps
 * the touch and the logic, and tells it the state through [setChecked] and [setPressedLook].
 */
class ZenToggleView(context: Context) : FrameLayout(context) {

    private val model = ZenToggleModel()
    private val composeView = ComposeView(context)

    init {
        composeView.setContent { ZenToggle(model) }
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setChecked(checked: Boolean, animated: Boolean) {
        model.animate = animated
        model.checked = checked
    }

    fun setPressedLook(pressed: Boolean) {
        model.pressed = pressed
    }

    fun setAccent(argb: Int) {
        model.accent = argb
    }

    fun setBackdropColor(argb: Int) {
        model.backdropColor = argb
    }

    fun setDark(dark: Boolean) {
        model.dark = dark
    }

    override fun onAttachedToWindow() {
        ZenViewTreeOwners.ensure(rootView)
        super.onAttachedToWindow()
    }
}

@Composable
internal fun ZenToggle(model: ZenToggleModel) {
    val animationScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragWidth = with(density) { (TRACK_W - THUMB_W - PAD * 2f).dp.toPx() }

    val anim = remember(animationScope) {
        ZenDampedDragAnimation(
            animationScope = animationScope,
            initialValue = if (model.checked) 1f else 0f,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.35f,
            onDragStarted = {},
            onDragStopped = {},
            onDrag = { _, _ -> }
        )
    }
    LaunchedEffect(anim) {
        snapshotFlow { model.checked }
            .collectLatest { checked ->
                val target = if (checked) 1f else 0f
                if (target != anim.targetValue) {
                    if (model.animate) anim.animateToValue(target) else anim.snapToValue(target)
                }
            }
    }
    LaunchedEffect(anim) {
        snapshotFlow { model.pressed }
            .collectLatest { pressed -> if (pressed) anim.press() else anim.release() }
    }

    val accentColor = Color(model.accent)
    val trackColor =
        if (!model.dark) Color(0xFF787878).copy(0.2f)
        else Color(0xFF787880).copy(0.36f)
    val trackBackdrop = rememberLayerBackdrop()
    val rowColor = Color(model.backdropColor)
    val pageBackdrop = rememberCanvasBackdrop { drawRect(rowColor) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(TRACK_W.dp, TRACK_H.dp), contentAlignment = Alignment.CenterStart) {
            Box(
                Modifier
                    .layerBackdrop(trackBackdrop)
                    .clip(CircleShape)
                    .drawBehind { drawRect(lerp(trackColor, accentColor, anim.value)) }
                    .size(TRACK_W.dp, TRACK_H.dp)
            )

            Box(
                Modifier
                    .graphicsLayer {
                        val padding = PAD.dp.toPx()
                        translationX = lerp(padding, padding + dragWidth, anim.value)
                    }
                    .drawBackdrop(
                        backdrop = rememberCombinedBackdrop(
                            pageBackdrop,
                            rememberBackdrop(trackBackdrop) { drawBackdrop ->
                                val progress = anim.pressProgress
                                val scaleX = lerp(2f / 3f, 0.75f, progress)
                                val scaleY = lerp(0f, 0.75f, progress)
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
                                5f.dp.toPx() * progress,
                                10f.dp.toPx() * progress,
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
                            val velocity = anim.velocity / 50f
                            scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                            scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                        },
                        onDrawSurface = {
                            val progress = anim.pressProgress
                            drawRect(Color.White.copy(alpha = 1f - progress))
                        }
                    )
                    .size(THUMB_W.dp, THUMB_H.dp)
            )
        }
    }
}
