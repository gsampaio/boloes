package com.gsampaio.bolao.printer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.R
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Entry
import com.gsampaio.bolao.ui.PaperArt
import com.gsampaio.bolao.ui.theme.LocalInk
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import com.gsampaio.bolao.ui.theme.LocalType

private val playbackSaver = Saver<Playback, FloatArray>(
    save = { floatArrayOf(it.time, it.scroll) },
    restore = { Playback(it[0], it[1]) },
)

@Composable
fun Check(draw: List<Int>, entries: List<Entry>, finished: () -> Unit, close: () -> Unit) {
    val ink = LocalInk.current
    val type = LocalType.current
    val feedback = LocalFeedback.current
    val context = LocalContext.current
    val still = LocalReducedMotion.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val inset = WindowInsets.navigationBars.getBottom(density)
    val result by rememberUpdatedState(finished)
    val leave by rememberUpdatedState(close)
    val playback = rememberSaveable(saver = playbackSaver) { Playback() }
    var list by rememberSaveable { mutableStateOf(false) }
    if (list) {
        ResultList(draw, entries, finished, close)
        return
    }

    val sequence = remember(draw, entries) { CheckSequence(draw, entries) }
    val controls = remember(sequence, ink, still) { mutableStateOf<Controls?>(null) }
    val view = remember(sequence, ink, still) {
        PrinterView(
            context, PaperArt(ink, type), sequence, feedback, still, playback,
            controls = { controls.value = it },
            result = { result() },
            closed = { leave() },
            unavailable = { list = true },
        )
    }
    DisposableEffect(view, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.resumeDrawing()
                Lifecycle.Event.ON_PAUSE -> view.pauseDrawing()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view.dispose()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(ink.desk)) {
        key(view) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize(), update = { it.bottomInset = inset })
        }
        ControlsLayer(view, controls) { list = true }
        // Leave the top of the printed roll legible on short, landscape windows.
        val fade = (maxHeight * .15f).coerceIn(52.dp, 120.dp)
        Spacer(Modifier.fillMaxWidth().height(fade).background(
            Brush.verticalGradient(.35f to ink.desk, 1f to ink.desk.copy(alpha = 0f))
        ))
        FilledIconButton(
            onClick = { feedback.play(Sound.KEY); close() },
            modifier = Modifier.safeDrawingPadding().padding(start = 12.dp, top = 8.dp).size(48.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = ink.paper.copy(alpha = .94f), contentColor = ink.text,
            ),
        ) { Icon(painterResource(R.drawable.ic_close), "Fechar") }
    }
}

@Composable
private fun ControlsLayer(view: PrinterView, state: State<Controls?>, readList: () -> Unit) {
    val status = state.value
    val d = LocalDensity.current
    val px = d.density
    Box(
        Modifier.fillMaxSize().pointerInput(view) {
            val speed = VelocityTracker()
            detectDragGestures(
                onDragStart = { speed.resetTracking() },
                onDragEnd = {
                    val velocity = speed.calculateVelocity().y / px
                    view.input { release(velocity) }
                },
                onDragCancel = { view.input { release(0f) } },
            ) { change, amount ->
                change.consume()
                speed.addPosition(change.uptimeMillis, change.position)
                view.input { drag(amount.x / px, amount.y / px) }
            }
        }
    ) {
        if (status == null) {
            // Cover the empty SurfaceView until its first frame is ready.
            Spacer(Modifier.fillMaxSize().background(LocalInk.current.desk))
            return@Box
        }
        val rect = status.key
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp, max = with(d) { maxOf(48.dp, rect.top.toDp() - 8.dp) })
                .fillMaxHeight().semantics {
                    val text = status.display
                    contentDescription = "Impressora. ${text.caption} ${text.value}"
                    if (status.finished) {
                        liveRegion = LiveRegionMode.Polite
                        scrollBy { _, y ->
                            view.input { drag(0f, -y / px); release(0f) }
                            true
                        }
                        customActions = listOf(
                            CustomAccessibilityAction("Ler resultado e todos os jogos") { readList(); true }
                        )
                    }
                }
        )
        val width = with(d) { maxOf(48.dp, rect.width().toDp() + 16.dp) }
        val height = with(d) { maxOf(48.dp, rect.height().toDp() + 20.dp) }
        Box(
            Modifier.offset {
                IntOffset(rect.centerX() - width.roundToPx() / 2, rect.centerY() - height.roundToPx() / 2)
            }.size(width, height).semantics {
                contentDescription = if (status.finished) "Guardar" else "Pular"
            }.clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                onClick = { view.input { keyPressed() } },
            )
        )
    }
}
