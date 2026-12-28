package com.gsampaio.bolao.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalInk
import com.gsampaio.bolao.ui.theme.LocalType

/** On short, wide windows the options sit beside the grid, within reach while marking. */
@Composable
internal fun SlipLayout(
    draw: Boolean,
    name: String,
    picked: IntArray,
    grid: @Composable ColumnScope.() -> Unit,
    options: @Composable () -> Unit,
    controls: @Composable () -> Unit,
) {
    val ink = LocalInk.current
    val density = LocalDensity.current
    val printed = remember(density) { Density(density.density, 1f) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val split = maxWidth >= 680.dp && maxHeight < 540.dp
        val ticket: @Composable (Modifier) -> Unit = { modifier ->
            // Printed sizes stay fixed. The status and save button follow Android's text scale.
            CompositionLocalProvider(LocalDensity provides printed) {
                BoxWithConstraints(modifier) {
                    val height = when {
                        split -> maxHeight.coerceAtLeast(278.dp)
                        draw -> maxHeight.coerceIn(425.dp, 540.dp)
                        else -> maxHeight.coerceIn(513.dp, 650.dp)
                    }
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Column(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(4.dp)).background(ink.paper)) {
                            SlipTitle(name, split)
                            Column(Modifier.padding(horizontal = 7.dp).padding(bottom = 7.dp).background(ink.field)) {
                                Prompt(if (draw) "Marque as 6 dezenas sorteadas" else "Marque de 6 a 20 números", split)
                                grid()
                                if (!split) options()
                            }
                        }
                    }
                }
            }
        }
        if (split) {
            Row(
                Modifier.widthIn(max = 896.dp).fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ticket(Modifier.weight(1.1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CompositionLocalProvider(LocalDensity provides printed) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(ink.paper)
                                    .padding(7.dp).background(ink.field)
                            ) {
                                if (draw) DrawSelection(picked)
                                options()
                            }
                        }
                    }
                    controls()
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 8.dp).padding(top = 12.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ticket(Modifier.weight(1f).widthIn(max = 410.dp).fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                controls()
            }
        }
    }
}

@Composable
private fun SlipTitle(name: String, compact: Boolean) {
    val type = LocalType.current
    val art = LocalArt.current
    Row(
        Modifier.height(if (compact) 42.dp else 60.dp).padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(if (compact) 22.dp else 28.dp)) {
            art.clover(drawContext.canvas.nativeCanvas, center.x, center.y, size.width / 56f)
        }
        Spacer(Modifier.width(9.dp))
        BoxWithConstraints {
            val available = maxWidth.value
            val size = remember(name, type, available, compact) {
                val nominal = minOf(if (compact) 28f else 38f, 430f / maxOf(8, name.length))
                val measure = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = type.slip(800); textSize = nominal }
                nominal * minOf(1f, available / measure.measureText(name).coerceAtLeast(1f))
            }
            Text(name, fontFamily = type.slipFamily.getValue(800), fontSize = size.sp, letterSpacing = (-1).sp,
                color = art.ink.text, maxLines = 1)
        }
    }
}

@Composable
internal fun Prompt(value: String, compact: Boolean = false) {
    Text(
        value, Modifier.height(if (compact) 27.dp else 36.dp).padding(start = 26.dp, top = if (compact) 3.dp else 9.dp),
        color = LocalInk.current.text, fontFamily = LocalType.current.slipFamily.getValue(600),
        fontSize = 16.sp, lineHeight = 21.sp,
    )
}

@Composable
private fun DrawSelection(picked: IntArray) {
    val sorted = picked.sorted()
    Prompt("Dezenas sorteadas")
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly) {
        repeat(6) { i ->
            val n = sorted.getOrNull(i)
            Text(n?.let(Words::two) ?: "–", fontSize = 22.sp, fontFamily = LocalType.current.slipFamily.getValue(600),
                color = if (n == null) LocalInk.current.muted else LocalInk.current.pen)
        }
    }
}
