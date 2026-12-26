package com.syncora.app.ui.components

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import kotlinx.coroutines.flow.catch

enum class AdaptivePosture {
    PHONE_PORTRAIT,
    PHONE_LANDSCAPE,
    FOLDABLE_TABLETOP,
    FOLDABLE_BOOK,
    TABLET_EXPANDED,
    TV_LEANBACK
}

@Immutable
data class FoldAwareLayoutState(
    val posture: AdaptivePosture,
    val isTv: Boolean,
    val isTabletop: Boolean,
    val isBook: Boolean,
    val hingeTopRatio: Float = 0.5f,
    val hingeStartRatio: Float = 0.5f,
    val hingeGapDp: Dp = 0.dp
) {
    val isWide: Boolean
        get() = posture == AdaptivePosture.TABLET_EXPANDED ||
            posture == AdaptivePosture.TV_LEANBACK ||
            posture == AdaptivePosture.FOLDABLE_BOOK
}

private fun Context.unwrapActivity(): Activity? {
    var ctx: Context = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun rememberIsTelevision(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
}

@Composable
fun rememberFoldAwareLayoutState(
    availWidth: Dp,
    availHeight: Dp
): FoldAwareLayoutState {
    val context = LocalContext.current
    val isTv = rememberIsTelevision()
    val activity = remember(context) { context.unwrapActivity() }

    val layoutInfo by produceState<WindowLayoutInfo?>(initialValue = null, activity) {
        if (activity == null || isTv) {
            value = null
            return@produceState
        }
        WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .catch { value = null }
            .collect { info -> value = info }
    }

    val fold = remember(layoutInfo) {
        layoutInfo?.displayFeatures
            ?.filterIsInstance<FoldingFeature>()
            ?.firstOrNull {
                it.state == FoldingFeature.State.HALF_OPENED || it.isSeparating
            }
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(fold, availWidth, availHeight, isTv, density) {
        when {
            isTv -> FoldAwareLayoutState(
                posture = AdaptivePosture.TV_LEANBACK,
                isTv = true,
                isTabletop = false,
                isBook = false
            )
            fold != null && fold.orientation == FoldingFeature.Orientation.HORIZONTAL -> {
                val winHeightPx = with(density) { availHeight.toPx() }.coerceAtLeast(1f)
                val hingeGap = with(density) { fold.bounds.height().toDp() }.coerceAtLeast(12.dp)
                val ratio = (fold.bounds.top.toFloat() / winHeightPx).coerceIn(0.35f, 0.65f)
                FoldAwareLayoutState(
                    posture = AdaptivePosture.FOLDABLE_TABLETOP,
                    isTv = false,
                    isTabletop = true,
                    isBook = false,
                    hingeTopRatio = ratio,
                    hingeGapDp = hingeGap
                )
            }
            fold != null && fold.orientation == FoldingFeature.Orientation.VERTICAL -> {
                val winWidthPx = with(density) { availWidth.toPx() }.coerceAtLeast(1f)
                val hingeGap = with(density) { fold.bounds.width().toDp() }.coerceAtLeast(12.dp)
                val ratio = (fold.bounds.left.toFloat() / winWidthPx).coerceIn(0.38f, 0.65f)
                FoldAwareLayoutState(
                    posture = AdaptivePosture.FOLDABLE_BOOK,
                    isTv = false,
                    isTabletop = false,
                    isBook = true,
                    hingeStartRatio = ratio,
                    hingeGapDp = hingeGap
                )
            }
            availWidth >= 840.dp -> FoldAwareLayoutState(
                posture = AdaptivePosture.TABLET_EXPANDED,
                isTv = false,
                isTabletop = false,
                isBook = false
            )
            availWidth >= 600.dp && availHeight < 560.dp -> FoldAwareLayoutState(
                posture = AdaptivePosture.PHONE_LANDSCAPE,
                isTv = false,
                isTabletop = false,
                isBook = false
            )
            availWidth >= 640.dp -> FoldAwareLayoutState(
                posture = AdaptivePosture.TABLET_EXPANDED,
                isTv = false,
                isTabletop = false,
                isBook = false
            )
            else -> FoldAwareLayoutState(
                posture = AdaptivePosture.PHONE_PORTRAIT,
                isTv = false,
                isTabletop = false,
                isBook = false
            )
        }
    }
}

/**
 * 10-foot Android TV D-pad focus enhancement with subtle scale lift and crisp border halo.
 */
fun Modifier.tvCardFocus(
    shape: Shape = RoundedCornerShape(18.dp),
    isTv: Boolean = false,
    focusColor: Color? = null
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val ringColor = focusColor ?: MaterialTheme.colorScheme.primary
    val scale by animateFloatAsState(
        targetValue = if (focused && isTv) 1.022f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "tv_focus_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .onFocusChanged { focused = it.isFocused }
        .then(
            if (focused) {
                Modifier.border(width = if (isTv) 2.5.dp else 2.dp, color = ringColor, shape = shape)
            } else {
                Modifier
            }
        )
}
