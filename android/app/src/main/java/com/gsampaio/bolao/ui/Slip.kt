package com.gsampaio.bolao.ui

import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Latest
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.printer.PrinterBody
import com.gsampaio.bolao.ui.theme.LocalInk
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import com.gsampaio.bolao.ui.theme.LocalType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private fun status(count: Int, draw: Boolean): String = when {
    count == 0 -> " "
    count == 5 -> "Falta 1"
    count < 6 -> "Faltam ${6 - count}"
    draw -> "Tudo pronto"
    else -> "$count números, chance de 1 em ${Words.integer(Lottery.odds(count))}"
}

@Stable
private class Ripple {
    val time = Animatable(700f)
    var column = 0
    fun height(row: Int, column: Int): Float {
        val delay = (5 - row) * 38 + abs(column - this.column) * 22
        val t = ((time.value - delay) / 280).coerceIn(0f, 1f)
        return -8f * sin(t * PI).toFloat()
    }
}

@Composable
fun Slip(
    draw: Boolean,
    name: String,
    start: List<Int>,
    taken: List<List<Int>>,
    latest: Latest,
    fetch: () -> Unit,
    /** Goes up each time the toolbar asks for a blank result. */
    clears: Int,
    onMarked: (Boolean) -> Unit,
    save: (List<Int>, Map<Int, Offset>) -> Unit,
) {
    val ink = LocalInk.current
    val feedback = LocalFeedback.current
    val still = LocalReducedMotion.current
    val limit = if (draw) Lottery.drawSize else Lottery.sizes.last
    val scope = rememberCoroutineScope()
    var picked by rememberSaveable { mutableStateOf(start.toIntArray()) }
    var quickSize by rememberSaveable { mutableIntStateOf(0) }
    var pending by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }
    var refusals by remember { mutableIntStateOf(0) }
    var refused by remember { mutableIntStateOf(0) }
    val cells = remember { mutableMapOf<Int, LayoutCoordinates>() }
    val wave = remember { Ripple() }
    val message = refusal ?: remember(picked.size, draw) { status(picked.size, draw) }
    LaunchedEffect(draw) {
        if (!draw) return@LaunchedEffect
        fetch()
        withContext(Dispatchers.Default) { PrinterBody.prepare() }
    }
    LaunchedEffect(picked.isEmpty()) { onMarked(picked.isNotEmpty()) }
    // Preserve the exact random selection across rotation, including half-inked slips.
    LaunchedEffect(pending) {
        val numbers = pending ?: return@LaunchedEffect
        if (still) picked = numbers
        else {
            if (picked.isEmpty()) delay(260)
            for (index in picked.size until numbers.size) {
                if (pending !== numbers) return@LaunchedEffect
                picked += numbers[index]
                feedback.play(Sound.PEN, false)
                feedback.play(Sound.hit(index % 7))
                delay(if (numbers.size > 9) 85 else 120)
            }
        }
        pending = null
    }
    LaunchedEffect(clearing) {
        if (!clearing) return@LaunchedEffect
        if (!still) delay(420)
        if (!clearing) return@LaunchedEffect
        picked = intArrayOf()
        quickSize = 0
        if (!still) delay(220)
        clearing = false
    }

    fun interrupt() {
        pending = null
        clearing = false
        refusal = null
    }
    fun refuse(reason: String, n: Int = 0) {
        refusal = reason
        refused = n
        refusals++
        feedback.play(Sound.NO)
    }
    fun tap(n: Int) {
        interrupt()
        when {
            n in picked -> {
                picked = picked.filterNot { it == n }.toIntArray()
                feedback.play(Sound.KEY)
            }
            picked.size >= limit -> refuse("No máximo $limit números", n)
            else -> {
                picked += n
                feedback.play(Sound.PEN)
            }
        }
    }
    fun fill(numbers: List<Int>, column: Int) {
        interrupt()
        feedback.play(Sound.PEN)
        picked = intArrayOf()
        pending = numbers.toIntArray()
        if (still) return
        wave.column = column
        scope.launch {
            wave.time.snapTo(0f)
            wave.time.animateTo(700f, tween(700, easing = LinearEasing))
        }
    }
    fun surprise(size: Int) {
        quickSize = size
        fill(Lottery.randomGame(size), (size - 6) % 10)
    }
    LaunchedEffect(clears) {
        if (clears == 0) return@LaunchedEffect
        interrupt()
        picked = intArrayOf()
    }
    fun clear() {
        interrupt()
        feedback.play(Sound.PEN)
        clearing = true
    }
    fun finish() {
        interrupt()
        val sorted = picked.sorted()
        if (sorted.size < 6) return
        if (sorted in taken) return refuse("Esse jogo já está no bolão")
        feedback.play(Sound.KEY)
        val centers = cells.filterValues { it.isAttached }.mapValues { (_, cell) ->
            cell.localToRoot(Offset(cell.size.width / 2f, cell.size.height / 2f))
        }
        save(sorted, centers)
    }

    SlipLayout(
        draw, name, picked,
        grid = {
            repeat(6) { row ->
                Row(Modifier.weight(1f).fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReadMark()
                    repeat(10) { col ->
                        val n = row * 10 + col + 1
                        Mark(
                            "[${Words.two(n)}]", n, n in picked, ink.number,
                            Modifier.weight(1f).fillMaxHeight()
                                .onGloballyPositioned { cells[n] = it }
                                .shake(if (refused == n) refusals else 0)
                                .graphicsLayer { translationY = wave.height(row, col) * density }
                                .semantics { contentDescription = n.toString() }
                                .clickable(role = Role.Button) { tap(n) },
                        )
                    }
                }
            }
        },
        options = {
            if (draw) {
                Prompt("Último resultado")
                when (latest) {
                    Latest.Loading -> Option("Buscando na Caixa…", null, enabled = false) {}
                    Latest.Failed -> Option("Não foi possível buscar. Tentar de novo", null) {
                        feedback.play(Sound.KEY)
                        fetch()
                    }
                    is Latest.Ready -> {
                        val (contest, date, numbers) = latest.draw
                        val marked = (pending ?: picked).sorted() == numbers
                        Option("Concurso $contest, $date", marked, "Usar o resultado do concurso $contest, $date") {
                            if (!marked) fill(numbers, 9)
                        }
                    }
                }
            } else {
                Prompt("Surpresinha: quantos números?")
                repeat(2) { row ->
                    Row(Modifier.height(44.dp).fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ReadMark()
                        repeat(10) { col ->
                            val n = row * 10 + col + 6
                            val cell = Modifier.weight(1f).fillMaxHeight()
                            if (n > 20) Spacer(cell) else Mark(
                                "[$n]", n, quickSize == n, ink.text,
                                cell.semantics { contentDescription = "Surpresinha com $n números" }
                                    .clickable(role = Role.Button) { surprise(n) },
                            )
                        }
                    }
                }
                Option("Para anular este jogo, marque ao lado", clearing, "Anular jogo", picked.isNotEmpty()) { clear() }
            }
        },
        controls = {
            Column(Modifier.widthIn(max = 420.dp).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedContent(
                    message,
                    Modifier.heightIn(min = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    contentAlignment = Alignment.Center,
                    label = "Seleção",
                ) {
                    Text(it, color = if (it == refusal) ink.ring else ink.muted,
                        textAlign = TextAlign.Center, style = TextStyle(fontSize = 14.sp, fontFeatureSettings = "tnum"))
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { finish() }, enabled = picked.size >= 6,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).shake(if (refused == 0) refusals else 0),
                    colors = ButtonDefaults.buttonColors(disabledContentColor = ink.muted),
                ) { Text(if (draw) "Conferir" else "Guardar", fontSize = 16.sp) }
            }
        },
    )
}

/** A printed line with a box to mark at the end, unless there is nothing to mark yet. */
@Composable
private fun Option(text: String, on: Boolean?, label: String = text, enabled: Boolean = true, action: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.height(46.dp).fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = action)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (on != null) selected = on
                if (!enabled) disabled()
                onClick { if (enabled) action(); enabled }
            }.padding(start = 26.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), color = if (on == null && !enabled) ink.muted else ink.text,
            fontFamily = LocalType.current.slipFamily.getValue(500), fontSize = 15.sp, lineHeight = 18.sp)
        if (on != null) Mark("[    ]", 1, on, ink.number, Modifier.width(44.dp).fillMaxHeight())
    }
}

@Composable
private fun ReadMark() {
    Box(Modifier.padding(start = 5.dp, end = 4.dp).size(13.dp, 8.dp).background(LocalInk.current.text))
}

private val strokes = arrayOf(
    intArrayOf(1, 4, 36, 2, 2, 9, 37, 7, 1, 14, 36, 12, 3, 18, 35, 17),
    intArrayOf(2, 3, 37, 5, 1, 8, 36, 11, 2, 13, 37, 16, 4, 18),
    intArrayOf(1, 6, 35, 2, 3, 11, 37, 6, 2, 16, 36, 11, 8, 18, 34, 16),
)

@Composable
private fun Mark(text: String, variant: Int, on: Boolean, color: Color, modifier: Modifier) {
    val art = LocalArt.current
    val still = LocalReducedMotion.current
    val scale = remember { Animatable(1f) }
    val ink = remember { Animatable(if (on) 1f else 0f) }
    var previous by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (previous == on) return@LaunchedEffect
        previous = on
        if (!still) launch {
            scale.snapTo(if (on) 1.32f else .78f)
            scale.animateTo(1f, bounce)
        }
        if (!on || still) ink.snapTo(if (on) 1f else 0f)
        else ink.animateTo(1f, tween(280, easing = LinearEasing))
    }
    Box(modifier.semantics { selected = on }.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .drawWithCache {
            val path = Path()
            val segment = Path()
            val points = strokes[variant % strokes.size]
            val w = size.width - 8 * density
            for (i in points.indices step 2) {
                val x = 4 * density + points[i] * w / 38
                val y = size.height / 2 + (points[i + 1] - 10) * density * 1.05f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val measure = PathMeasure().apply { setPath(path, false) }
            val style = Stroke(4.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                art.label(drawContext.canvas.nativeCanvas, text, center.x, center.y, 16f * density,
                    Paint.Align.CENTER, color, art.type.slip(), fit = size.width * .93f, centerY = true)
                if (ink.value > 0) {
                    segment.rewind()
                    measure.getSegment(0f, measure.length * ink.value, segment)
                    drawPath(segment, art.ink.pen, style = style, alpha = ink.value)
                }
            }
        })
}
