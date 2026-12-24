package com.syncora.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** A short, single-pass entrance. Graphics-layer updates leave layout untouched. */
@Composable
fun Modifier.screenEntrance(): Modifier {
    val progress = remember { Animatable(0f) }
    val travel = with(LocalDensity.current) { 10.dp.toPx() }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * travel
    }
}
