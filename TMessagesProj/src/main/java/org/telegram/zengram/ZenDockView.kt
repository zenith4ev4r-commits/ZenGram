package org.telegram.zengram

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

private const val TABS = 4

/** State shared between the Android (Java) side and the Compose dock. */
internal class ZenDockModel {
    val iconRes = mutableStateListOf(0, 0, 0, 0)
    val labels = mutableStateListOf("", "", "", "")
    val badges = mutableStateListOf<String?>(null, null, null, null)
    val badgeError = mutableStateListOf(false, false, false, false)

    var selected by mutableIntStateOf(0)
    var dark by mutableStateOf(false)
    var accent by mutableIntStateOf(0xFF0088FF.toInt())
    var unselected by mutableIntStateOf(0xFF8E8E93.toInt())
    var insetLeft by mutableIntStateOf(0)
    var insetRight by mutableIntStateOf(0)
    var insetBottom by mutableIntStateOf(0)
    var visibleFactor by mutableFloatStateOf(1f)

    /** Not state: written from composition, read while the page is captured. */
    var backdropLayer: GraphicsLayer? = null
    var backgroundColor: Int = 0
    var listener: ZenDockView.Listener? = null
}

/**
 * Liquid glass dock (Backdrop Catalog LiquidBottomTabs) hosted in a full size ComposeView laid over
 * the pages. Touches outside the dock fall through to the views below.
 * The pages are drawn into a GraphicsLayer by [captureBackdrop] and used as the backdrop.
 */
class ZenDockView(context: Context) : FrameLayout(context) {

    interface Listener {
        fun onTabSelected(index: Int)
        fun onTabReselected(index: Int)
        fun onTabLongClick(index: Int): Boolean
    }

    private val model = ZenDockModel()
    private val composeView = ComposeView(context)

    /** The view whose pixels sit under the dock (the pager with the pages). Never the dock's parent. */
    var backdropSource: View? = null

    init {
        composeView.setContent { ZenDockRoot(model) }
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setListener(listener: Listener?) {
        model.listener = listener
    }

    fun setTab(index: Int, iconRes: Int, label: String) {
        if (index !in 0 until TABS) return
        model.iconRes[index] = iconRes
        model.labels[index] = label
    }

    fun setSelectedIndex(index: Int) {
        model.selected = index.coerceIn(0, TABS - 1)
    }

    fun setBadge(index: Int, text: String?, error: Boolean) {
        if (index !in 0 until TABS) return
        model.badges[index] = text
        model.badgeError[index] = error
    }

    fun setVisibleFactor(factor: Float) {
        model.visibleFactor = factor.coerceIn(0f, 1f)
        visibility = if (factor > 0f) VISIBLE else GONE
    }

    fun setInsets(left: Int, right: Int, bottom: Int) {
        model.insetLeft = left
        model.insetRight = right
        model.insetBottom = bottom
    }

    fun setColors(accent: Int, unselected: Int, dark: Boolean, background: Int) {
        model.accent = accent
        model.unselected = unselected
        model.dark = dark
        model.backgroundColor = background
    }

    /** Call after the parent drew the pages (each frame the pages may have changed). */
    fun captureBackdrop() {
        val source = backdropSource ?: return
        val layer = model.backdropLayer ?: return
        if (visibility != VISIBLE || width <= 0 || height <= 0 || source.width <= 0 || source.height <= 0) {
            return
        }
        val here = IntArray(2)
        val there = IntArray(2)
        getLocationInWindow(here)
        source.getLocationInWindow(there)
        val dx = (there[0] - here[0]).toFloat()
        val dy = (there[1] - here[1]).toFloat()
        val density = Density(resources.displayMetrics.density, resources.configuration.fontScale)
        val background = model.backgroundColor
        layer.record(density, LayoutDirection.Ltr, IntSize(width, height)) {
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.drawColor(background)
                nc.save()
                nc.translate(dx, dy)
                nc.clipRect(0f, 0f, source.width.toFloat(), source.height.toFloat())
                source.draw(nc)
                nc.restore()
            }
        }
    }

    override fun onAttachedToWindow() {
        // A Telegram activity is not a ComponentActivity: Compose needs the tree owners on the root.
        ZenViewTreeOwners.ensure(rootView)
        super.onAttachedToWindow()
    }
}

internal class ZenOwners : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)

    init {
        controller.performAttach()
        controller.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
}

internal object ZenViewTreeOwners {
    fun ensure(root: View) {
        if (root.findViewTreeLifecycleOwner() != null && root.findViewTreeSavedStateRegistryOwner() != null) {
            return
        }
        val owners = ZenOwners()
        root.setViewTreeLifecycleOwner(owners)
        root.setViewTreeSavedStateRegistryOwner(owners)
    }
}

@Composable
internal fun ZenDockRoot(model: ZenDockModel) {
    val graphicsLayer = rememberGraphicsLayer()
    val backdrop = rememberLayerBackdrop(graphicsLayer)
    DisposableEffect(graphicsLayer) {
        model.backdropLayer = graphicsLayer
        onDispose { model.backdropLayer = null }
    }
    val density = LocalDensity.current

    Box(Modifier.fillMaxSize()) {
        // Marks where the captured pages sit. Draws nothing itself.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop))

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = with(density) { model.insetLeft.toDp() },
                    end = with(density) { model.insetRight.toDp() },
                    bottom = with(density) { model.insetBottom.toDp() } + 8.dp
                )
                .padding(horizontal = 12.dp)
                .widthIn(max = 352.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val f = model.visibleFactor
                    alpha = f
                    translationY = (1f - f) * 40.dp.toPx()
                }
        ) {
            ZenDockBar(model, backdrop)
        }
    }
}

@Composable
private fun ZenDockBar(model: ZenDockModel, backdrop: Backdrop) {
    val unselected = Color(model.unselected)
    val accent = Color(model.accent)

    ZenBottomTabs(
        selectedTabIndex = { model.selected },
        onTabSelected = { index ->
            // Changes that came from the outside (pager swipe) already updated model.selected.
            if (index != model.selected) model.listener?.onTabSelected(index)
        },
        backdrop = backdrop,
        tabsCount = TABS,
        modifier = Modifier.fillMaxWidth(),
        isLightTheme = !model.dark,
        accentColor = accent,
        onSelectedLongPress = { model.listener?.onTabLongClick(model.selected) },
        onSelectedTap = { model.listener?.onTabReselected(model.selected) },
        overlay = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(4.dp)
            ) {
                for (i in 0 until TABS) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                        val text = model.badges[i]
                        if (text != null) {
                            ZenBadge(
                                text = text,
                                color = if (model.badgeError[i]) Color(0xFFFF3B30) else accent,
                                modifier = Modifier.padding(top = 5.dp).offset(x = 14.dp)
                            )
                        }
                    }
                }
            }
        }
    ) {
        for (i in 0 until TABS) {
            ZenBottomTab(
                onClick = {
                    if (i != model.selected) model.listener?.onTabSelected(i)
                    else model.listener?.onTabReselected(i)
                },
                onLongClick = { model.listener?.onTabLongClick(i) }
            ) {
                ZenTabContent(model, i, unselected)
            }
        }
    }
}

@Composable
private fun ColumnScope.ZenTabContent(model: ZenDockModel, index: Int, color: Color) {
    val res = model.iconRes[index]
    if (res != 0) {
        Image(
            painter = painterResource(res),
            contentDescription = null,
            colorFilter = ColorFilter.tint(color),
            modifier = Modifier.size(24.dp)
        )
    }
    BasicText(
        text = model.labels[index],
        style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
        overflow = TextOverflow.Clip
    )
}

@Composable
private fun ZenBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
            .background(color, CircleShape)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold),
            maxLines = 1
        )
    }
}
