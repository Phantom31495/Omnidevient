package com.zachery.omnidevient.viewpoint

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Compose host base (crash fix 2026-12-16): MainActivity is a plain
 * Activity, so no ViewTree owners exist above these views; each
 * Compose surface carries its own owners, same mechanism as
 * SenseRadialView. Without this, launch crashes with
 * "ViewTreeLifecycleOwner not found".
 */
abstract class OmniComposeView(context: Context) : AbstractComposeView(context),
    LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()
    init {
        savedStateController.performRestore(null)
        setViewTreeLifecycleOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        setViewTreeViewModelStoreOwner(this)
    }
    override fun onAttachedToWindow() {
        // Fix 2026-12-23: WindowRecomposer searches owners from the
        // window root (parent LinearLayout), not from this view, so
        // owners set only on self still crash launch in a plain
        // Activity. Stamp owners up the parent chain to rootView
        // BEFORE super attaches composition.
        var v: android.view.View? = this
        while (v != null) {
            v.setViewTreeLifecycleOwner(this)
            v.setViewTreeSavedStateRegistryOwner(this)
            v.setViewTreeViewModelStoreOwner(this)
            v = v.parent as? android.view.View
        }
        rootView?.let { r ->
            r.setViewTreeLifecycleOwner(this)
            r.setViewTreeSavedStateRegistryOwner(this)
            r.setViewTreeViewModelStoreOwner(this)
        }
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        super.onAttachedToWindow()
    }
    override fun onDetachedFromWindow() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDetachedFromWindow()
    }
}

/**
 * Compose surfaces (2026-12-16, "build it in Rust and Compose"):
 * bottom navigation with icon+label per level and the viewpoint
 * header/monitor strip. Compose 1.13.1 from libs/compose (house
 * staging, MANIFEST.json provenance), hosted via
 * AbstractComposeView like SenseRadialView. Selected state is
 * visible; every destination is a real layer; big targets.
 */
class ComposeBottomNav(
    context: Context,
    private val destinations: List<Triple<String, String, Int>>, // icon, label, layer
    private val onPick: (Int) -> Unit
) : OmniComposeView(context) {

    var selectedLayer by mutableIntStateOf(0)

    @Composable
    override fun Content() {
        MaterialTheme {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xE61A1D29), RoundedCornerShape(20.dp))
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for ((icon, label, layer) in destinations) {
                    val selected = layer == selectedLayer ||
                        (label == "Options" && selectedLayer in listOf(1, 2, 4, 8, 9))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 60.dp)
                            .background(
                                if (selected) Color(0xFF7C5CFF) else Color.Transparent,
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { selectedLayer = layer; onPick(layer) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(icon, fontSize = 20.sp, color = Color.White)
                        Text(
                            label, fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

/** Compose live-state strip for the open home screen. */
class ComposeLiveStrip(
    context: Context,
    private val lines: () -> List<String>
) : OmniComposeView(context) {

    var refreshTick by mutableIntStateOf(0)

    @Composable
    override fun Content() {
        val tick = refreshTick
        MaterialTheme {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                for (line in lines()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF3DDC84), RoundedCornerShape(50))
                                .padding(4.dp)
                        )
                        Text(
                            "  $line", fontSize = 14.sp, color = Color(0xFFE8EAF2),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
                if (tick < 0) Text("", fontSize = 1.sp)
            }
        }
    }
}

/**
 * 3D folding level strip (2026-12-16): cards fold/roll with
 * rotationY + cameraDistance + scale/alpha by scroll position,
 * spring-scrolled. Reduce-motion pref disables transforms.
 */
class ComposeFoldStrip(
    context: Context,
    private val levels: List<Pair<String, Int>>,
    private val onPick: (Int) -> Unit
) : OmniComposeView(context) {

    @Composable
    override fun Content() {
        val reduceMotion = context.getSharedPreferences("omni_ui", Context.MODE_PRIVATE)
            .getBoolean("reduce_motion", false)
        val scroll = androidx.compose.foundation.rememberScrollState()
        MaterialTheme {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .then(
                        Modifier
                    ),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Scrollable row via horizontalScroll in a Box wrapper below.
                FoldRow(scroll.value, reduceMotion)
            }
        }
    }

    @Composable
    private fun FoldRow(scrollPx: Int, reduceMotion: Boolean) {
        val state = androidx.compose.foundation.rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .androidxComposeHorizontalScroll(state)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            levels.forEachIndexed { index, (label, layer) ->
                val centerOffset = (index * 150 - state.value) / 150f
                val rot = if (reduceMotion) 0f else (centerOffset * -18f).coerceIn(-38f, 38f)
                val scale = if (reduceMotion) 1f else (1f - kotlin.math.abs(centerOffset) * 0.06f).coerceIn(0.86f, 1f)
                Box(
                    modifier = Modifier
                        .heightIn(min = 72.dp)
                        .background(Color(0xFF232741), RoundedCornerShape(18.dp))
                        .clickable { onPick(layer) }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .foldTransform(rot, scale),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        if (scrollPx < 0) Text("", fontSize = 1.sp)
    }
}

private fun Modifier.androidxComposeHorizontalScroll(
    state: androidx.compose.foundation.ScrollState
): Modifier = this.then(
    horizontalScroll(state)
)

private fun Modifier.foldTransform(rotationYDeg: Float, scale: Float): Modifier =
    this.then(
        Modifier.graphicsLayerFold(rotationYDeg, scale)
    )

private fun Modifier.graphicsLayerFold(rotationYDeg: Float, scale: Float): Modifier =
    this.graphicsLayer {
        rotationY = rotationYDeg
        cameraDistance = 14f * density
        scaleX = scale
        scaleY = scale
        alpha = (0.72f + 0.28f * scale).coerceIn(0f, 1f)
    }
