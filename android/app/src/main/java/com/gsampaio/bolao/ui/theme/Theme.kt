package com.gsampaio.bolao.ui.theme

import android.animation.ValueAnimator
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun BolaoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val assets = LocalContext.current.assets
    val type = remember(assets) { Lettering(assets) }
    val ink = remember(dark) { Ink(dark) }
    var reducedMotion by remember { mutableStateOf(!ValueAnimator.areAnimatorsEnabled()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        reducedMotion = !ValueAnimator.areAnimatorsEnabled()
    }
    val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = ink.go,
        onPrimary = ink.onGo,
        background = ink.desk,
        onBackground = ink.text,
        surface = ink.paper,
        onSurface = ink.text,
        onSurfaceVariant = ink.muted,
        error = ink.ring,
    )
    CompositionLocalProvider(
        LocalInk provides ink,
        LocalType provides type,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
