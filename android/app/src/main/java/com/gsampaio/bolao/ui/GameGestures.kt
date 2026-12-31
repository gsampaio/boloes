package com.gsampaio.bolao.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Payout
import com.gsampaio.bolao.model.Bolao
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalInk
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun Modifier.gameInteractions(
    game: Game, draw: List<Int>?, landing: Landing?, restored: Boolean,
    edit: (Game, Float) -> Unit, strike: (Game) -> Unit,
): Modifier {
    val feedback = LocalFeedback.current
    val pen = LocalInk.current.pen
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    var clearing by remember { mutableStateOf<Job?>(null) }
    var committed by remember { mutableStateOf(false) }
    var start by remember { mutableFloatStateOf(0f) }
    var distance by remember { mutableFloatStateOf(0f) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val remove by rememberUpdatedState(strike)
    val reveal = remember { Animatable(if (restored && !still) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (reveal.value < 1f) reveal.animateTo(1f, slide)
    }

    fun finish(width: Float, cancelled: Boolean) {
        if (committed) return
        val a = min(start, start + distance).coerceIn(0f, width)
        val b = maxOf(start, start + distance).coerceIn(0f, width)
        committed = !cancelled && abs(distance) > width * .38f
        if (committed) feedback.play(Sound.PEN)
        clearing = scope.launch {
            val end = if (committed) width else a
            val begin = if (committed) 0f else a
            if (!still) Animatable(0f).animateTo(1f, tween(if (committed) 160 else 180)) {
                start = a + (begin - a) * value
                distance = b + (end - b) * value - start
            }
            if (committed) {
                if (!still) {
                    delay(170)
                    reveal.animateTo(0f, tween(210))
                }
                remove(game)
            } else distance = 0f
        }
    }

    val description = game.numbers.joinToString(", ") + (draw?.let { ", ${Words.hits(game.hits(it))}" } ?: "")
    // Keep the ink at its original scale while the rest of the receipt closes up.
    return clipToBounds().layout { measurable, constraints ->
        val row = measurable.measure(constraints)
        val height = (row.height * reveal.value.coerceIn(0f, 1f)).roundToInt()
        layout(row.width, height) {
            row.placeWithLayer(0, (height - row.height) / 2) { alpha = reveal.value.coerceIn(0f, 1f) }
        }
    }.onGloballyPositioned {
        coords = it
        if (landing?.game?.id == game.id) landing.row = it
    }.semantics {
        contentDescription = description
        customActions = listOf(CustomAccessibilityAction("Riscar jogo") { remove(game); true })
    }.clickable(enabled = !committed, role = Role.Button, onClickLabel = "Editar jogo") {
        feedback.play(Sound.KEY)
        edit(game, coords?.positionInRoot()?.y ?: 0f)
    }.pointerInput(game) {
        detectHorizontalDragGestures(
            onDragStart = { point ->
                if (!committed) {
                    clearing?.cancel()
                    feedback.play(Sound.PEN)
                    start = point.x
                    distance = 0f
                }
            },
            onHorizontalDrag = { change, amount ->
                change.consume()
                if (!committed) distance += amount
            },
            onDragEnd = { finish(size.width.toFloat(), false) },
            onDragCancel = { finish(size.width.toFloat(), true) },
        )
    }.drawWithContent {
        drawContent()
        if (distance != 0f) {
            fun location(x: Float): Offset {
                val clamped = x.coerceIn(0f, size.width)
                return Offset(clamped, size.height / 2 + density - .021f * (clamped - size.width / 2))
            }
            drawLine(pen, location(start), location(start + distance), 4.2f * density, StrokeCap.Round)
        }
    }
}

@Composable
fun TornReceipt(pool: Bolao, draw: List<Int>?, payout: Payout?, onTorn: () -> Unit) {
    val still = LocalReducedMotion.current
    val feedback = LocalFeedback.current
    val elapsed = remember { Animatable(0f) }
    val finish by rememberUpdatedState(onTorn)
    LaunchedEffect(Unit) {
        feedback.play(Sound.KEY)
        if (!still) delay(260)
        feedback.play(Sound.RIP)
        if (!still) elapsed.animateTo(1f, tween(790, easing = LinearEasing))
        finish()
    }
    Box(Modifier.shake(1)) {
        for (top in listOf(true, false)) {
            Receipt(
                pool, draw, payout = payout, open = true, stampAlpha = { 0f },
                modifier = Modifier.graphicsLayer {
                    val t = elapsed.value * 790
                    val gap = (t / 200).coerceIn(0f, 1f)
                    val split = gap * (2 - gap)
                    val float = ((t - 200) / 500).coerceIn(0f, 1f)
                    val fall = float * float
                    rotationZ = if (top) -5 * split - 21 * fall else 3 * split + 15 * fall
                    translationX = (if (top) -20 * split - 40 * fall else 14 * split + 26 * fall) * density
                    translationY = (if (top) -40 * split - 960 * fall else 20 * split + 1080 * fall) * density
                }.drawWithCache {
                    val edge = if (top) 0f else size.height
                    val cut = min(size.height * .55f, 330 * density)
                    val path = Path().apply {
                        moveTo(0f, edge)
                        for (i in 0..16) {
                            val tooth = if (i % 2 == 0) -9 else 9
                            lineTo(size.width * i / 16, cut + (tooth + 2 * i) * density)
                        }
                        lineTo(size.width, edge)
                        close()
                    }
                    onDrawWithContent { clipPath(path) { this@onDrawWithContent.drawContent() } }
                },
            )
        }
    }
}
