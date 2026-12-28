package com.gsampaio.bolao.ui

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.core.graphics.withSave
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min

val slide = spring<Float>(dampingRatio = .8f, stiffness = 195f)
val bounce = spring<Float>(dampingRatio = .55f, stiffness = 440f)

@Composable
fun Modifier.shake(trigger: Int): Modifier {
    if (LocalReducedMotion.current) return this
    val dx = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) dx.animateTo(0f, keyframes {
            durationMillis = 250
            -7f at 50
            7f at 100
            -4f at 150
            3f at 200
        })
    }
    return graphicsLayer { translationX = dx.value * density }
}

/** One clock for the numbers in the air and their squash as they touch the receipt. */
class Landing(val game: Game, val from: Map<Int, Offset>) {
    private val flightMillis = 760
    private val bounceMillis = 300
    var row: LayoutCoordinates? = null
    var targets = emptyList<Offset>()
    var scale = 1f
    val clock = Animatable(0f)

    fun arrival(index: Int) = flightMillis + index * 55
    val duration = arrival(game.numbers.lastIndex) + bounceMillis

    fun progress(index: Int) = 1f + (clock.value - arrival(index)) / flightMillis

    // Only hide a number while it is airborne. The spring crosses zero on rebound.
    fun squash(index: Int): Float? {
        val elapsed = clock.value - arrival(index)
        if (elapsed < 0) return null
        if (elapsed >= bounceMillis) return 0f
        val t = elapsed / 1000f
        return .3f * exp(-14 * t) * cos(22 * t)
    }
}

@Composable
fun NumberFlight(landing: Landing, done: () -> Unit) {
    val art = LocalArt.current
    val feedback = LocalFeedback.current
    val numbers = landing.game.numbers
    LaunchedEffect(landing) {
        var landed = 0
        val length = landing.duration
        landing.clock.animateTo(length.toFloat(), tween(length, easing = LinearEasing)) {
            while (landed < numbers.size && value >= landing.arrival(landed)) {
                feedback.play(Sound.TICK, false)
                feedback.play(Sound.hit(landed++ % 7))
            }
        }
        done()
    }
    Canvas(Modifier.fillMaxSize()) {
        val c = drawContext.canvas.nativeCanvas
        numbers.forEachIndexed { i, n ->
            val k = landing.progress(i)
            if (k !in 0f..<1f) return@forEachIndexed
            val start = landing.from[n] ?: return@forEachIndexed
            val end = landing.targets.getOrNull(i) ?: return@forEachIndexed
            val side = if (i % 2 == 0) -1f else 1f
            val lifted = start - Offset(0f, 16 * density)
            val middle = Offset((start.x + end.x) / 2 + side * 34 * density, min(start.y, end.y) - 46 * density)
            val lift = (k / .22f).coerceIn(0f, 1f)
            val glide = ((k - .22f) / .4f).coerceIn(0f, 1f)
            val drop = ((k - .62f) / .38f).coerceIn(0f, 1f)
            val pos = when {
                k < .22f -> lerp(start, lifted, 1 - (1 - lift) * (1 - lift))
                k < .62f -> lerp(lifted, middle, glide * glide * (2 - glide))
                else -> lerp(middle, end, drop * drop)
            }
            val scale = .7f + .8f * lift - .05f * glide
            c.withSave {
                translate(pos.x, pos.y)
                rotate(side * 13.75f * (glide - drop))
                scale(
                    (scale - .27f * drop) * landing.scale,
                    (scale - .45f * drop) * landing.scale,
                )
                art.label(this, Words.two(n), 0f, 10f, 31f, Paint.Align.CENTER,
                    art.ink.text.copy(alpha = min(1f, k / .05f)))
            }
        }
    }
}
