package com.gsampaio.bolao.ui

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withSave
import com.gsampaio.bolao.model.Payout
import com.gsampaio.bolao.model.Bolao
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.PaperArt.Companion.CELL
import com.gsampaio.bolao.ui.PaperArt.Companion.LINE
import com.gsampaio.bolao.ui.PaperArt.Companion.INNER
import com.gsampaio.bolao.ui.theme.LocalType

/** Keep the 334-point design proportional in split screen and on narrow phones. */
@Composable
fun ReceiptScale(content: @Composable () -> Unit) {
    BoxWithConstraints {
        val density = LocalDensity.current.density
        val scale = ((maxWidth.value - 24) / PaperArt.WIDTH).coerceIn(.1f, 1f)
        CompositionLocalProvider(LocalDensity provides Density(density * scale, 1f), content = content)
    }
}

@Composable
fun PaperStrip(height: Int, modifier: Modifier = Modifier, draw: PaperArt.(Canvas) -> Unit) {
    val art = LocalArt.current
    Box(
        modifier.fillMaxWidth().height(height.dp).drawBehind {
            drawContext.canvas.nativeCanvas.withSave {
                scale(this@drawBehind.density, this@drawBehind.density)
                art.draw(this)
            }
        }
    )
}

private fun Modifier.paper(art: PaperArt) = drawBehind {
    val h = size.height / density
    drawContext.canvas.nativeCanvas.withSave {
        scale(size.width / PaperArt.WIDTH, this@drawBehind.density)
        art.sheet(this, 0f, h, h)
    }
}

@Composable
fun BlankReceipt(modifier: Modifier) {
    val art = LocalArt.current
    Column(modifier.height(900.dp).paper(art).padding(horizontal = 34.dp, vertical = 26.dp)) {
        PaperStrip(48) { c ->
            val w = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = type.title
                textSize = 23f
            }.measureText("NOVO BOLÃO")
            val x = (INNER - w - 30) / 2
            val plus = stroke(ink.muted, 4.5f)
            c.drawLine(x, 24f, x + 15, 24f, plus)
            c.drawLine(x + 7.5f, 16.5f, x + 7.5f, 31.5f, plus)
            label(c, "NOVO BOLÃO", x + 30, 24f, 23f, color = ink.muted, font = type.title, centerY = true)
        }
    }
}

@Composable
fun Receipt(
    pool: Bolao,
    draw: List<Int>?,
    modifier: Modifier = Modifier,
    open: Boolean = false,
    payout: Payout? = null,
    stampAlpha: () -> Float = { 1f },
    landing: Landing? = null,
    nameField: (@Composable () -> Unit)? = null,
    gameModifier: @Composable (Game) -> Modifier = { Modifier },
    addModifier: Modifier = Modifier,
) {
    val art = LocalArt.current
    val stamp = remember(pool.games, draw) { Lottery.tier(pool.bestHits(draw))?.uppercase() }
    val count = pool.receiptSummary
    val percent = pool.participation
    val day = remember(pool.created) { Words.day(pool.created) }
    val hour = remember(pool.created) { "HORA ${Words.hour(pool.created)}" }
    Column(
        modifier.paper(art).drawWithContent {
            drawContent()
            val alpha = stampAlpha().coerceIn(0f, 1f)
            if (stamp != null && alpha > 0) drawContext.canvas.nativeCanvas.withSave {
                scale(this@drawWithContent.density, this@drawWithContent.density)
                if (alpha < 1) saveLayerAlpha(0f, 0f, 334f, 150f, (alpha * 255).toInt())
                art.stamp(this, stamp, 306f, 84f, win = true, small = true)
                if (alpha < 1) restore()
            }
        }.padding(start = 34.dp, top = 26.dp, end = 34.dp, bottom = 24.dp)
    ) {
        if (nameField != null) nameField() else PrintedTitle(pool.name)
        PaperStrip(58, Modifier.semantics {
            contentDescription = "$count, $day, $hour" + (percent?.let { ", sua participação: $it" } ?: "")
        }) { c ->
            val reserved = if (stamp == null) 0f else 110f * stampAlpha().coerceIn(0f, 1f)
            label(c, count, (INNER - reserved) / 2, 16f, align = Paint.Align.CENTER, fit = INNER - reserved)
            label(c, day, 0f, 43f)
            if (percent != null) label(c, percent, INNER / 2, 43f, align = Paint.Align.CENTER)
            label(c, hour, INNER, 43f, align = Paint.Align.RIGHT)
        }
        if (open) {
            val result = remember(payout, pool) { payout?.receipt(pool) }
            if (result != null && payout != null) {
                val title = if (percent == null) "PRÊMIO DO BOLÃO" else "MEU PRÊMIO"
                val source = payout.source(pool).uppercase() + " · ESTIMATIVA"
                PaperStrip(56, Modifier.semantics { contentDescription = "$title, $result, $source" }) { c ->
                    dash(c)
                    label(c, title, 0f, 24f)
                    label(c, result, INNER, 24f, 21f, Paint.Align.RIGHT, fit = if (percent == null) 132f else 165f)
                    label(c, source, INNER / 2, 45f, 16f, Paint.Align.CENTER, ink.muted)
                }
            }
        }
        val rows = if (open) pool.games else pool.games.take(8)
        for (game in rows) {
            androidx.compose.runtime.key(game.id) {
                val flight = landing?.takeIf { it.game.id == game.id }
                PaperStrip(18 + game.rows * 33, gameModifier(game)) { c ->
                    dash(c)
                    game.numbers.forEachIndexed { index, n ->
                        val squash = if (flight == null) 0f else flight.squash(index) ?: return@forEachIndexed
                        val x = CELL * (index % 8 + .5f)
                        val y = 26.5f + LINE * (index / 8)
                        c.withSave {
                            translate(x, y)
                            if (squash != 0f) scale(1 + squash, 1 - squash)
                            number(this, n, 0f, 10f)
                            if (draw?.contains(n) == true) ring(this, 0f, 0f, n)
                        }
                    }
                }
            }
        }
        if (open) {
            PaperStrip(56, addModifier) { c ->
                dash(c)
                label(c, "+ NOVO JOGO", INNER / 2, 36f, 24f, Paint.Align.CENTER, ink.go)
            }
            if (pool.games.isNotEmpty()) Total(pool)
        }
    }
}

@Composable
private fun PrintedTitle(name: String) {
    val type = LocalType.current
    val title = name.uppercase().ifEmpty { "NOME?" }
    val size = remember(title) { type.titleSize(title) }
    val width = remember(title) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = type.title; textSize = size }.measureText(title)
    }
    PaperStrip(48) { c ->
        val x = (INNER - width - 40) / 2
        if (name.isNotEmpty()) clover(c, x + 16, 24f, 32f / 56f)
        label(c, title, if (name.isEmpty()) INNER / 2 else x + 40, 24f, size,
            if (name.isEmpty()) Paint.Align.CENTER else Paint.Align.LEFT,
            if (name.isEmpty()) ink.muted else ink.text, type.title, centerY = true)
    }
}

@Composable
private fun Total(pool: Bolao) {
    val price = remember(pool.games) { "${Words.money(Lottery.cost(pool.games))}*" }
    val simple = remember { "* APOSTA SIMPLES A ${Words.money(Lottery.simpleBet)}" }
    val note = "CONTROLE PESSOAL. GUARDE O BILHETE."
    val barcode = remember(pool.name, pool.games) {
        PaperArt.bars(pool.name + pool.games.joinToString("|") { it.numbers.joinToString(",") })
    }
    PaperStrip(144, Modifier.semantics { contentDescription = "Total $price. $simple. $note" }) { c ->
        dash(c)
        label(c, "TOTAL", 0f, 36f, 27f)
        label(c, price, INNER, 36f, 27f, Paint.Align.RIGHT, fit = 198f)
        label(c, simple, 0f, 56f, 18f)
        c.withSave {
            translate(0f, 68f)
            drawPath(barcode, fill(ink.text))
        }
        label(c, note, INNER / 2, 137f, 18f, Paint.Align.CENTER)
    }
}
