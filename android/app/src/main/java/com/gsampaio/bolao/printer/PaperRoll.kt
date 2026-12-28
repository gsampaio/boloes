package com.gsampaio.bolao.printer

import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import androidx.core.graphics.withSave
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.PaperArt
import com.gsampaio.bolao.ui.PaperArt.Companion.INNER
import kotlin.math.PI
import kotlin.math.sin

/**
 * Circular texture. Only the new edge of the roll and tiles with moving ink
 * are uploaded. The mesh leaves a spare tile at the far end to avoid seams.
 */
internal class PaperRoll(
    private val art: PaperArt,
    private val sequence: CheckSequence,
    maxTexture: Int,
) {
    companion object {
        const val WINDOW = 1280
        const val TILE = 80
        private const val TILES = WINDOW / TILE
    }

    private val scale = minOf(3, maxTexture / WINDOW).coerceAtLeast(1)
    private val bitmap = createBitmap(PaperArt.WIDTH.toInt() * scale, TILE * scale)
    private val canvas = Canvas(bitmap)
    val texture = Texture().apply { allocate(bitmap.width, WINDOW * scale, roll = true) }
    private val painted = IntArray(TILES) { -1 }
    private var previous: CheckSequence.Frame? = null

    private fun dirty(top: Int, height: Int) {
        for (tile in top.coerceAtLeast(0) / TILE..(top + height) / TILE) {
            if (painted[tile % TILES] == tile) painted[tile % TILES] = -1
        }
    }

    fun update(frame: CheckSequence.Frame, end: Float) {
        val before = previous
        if (before != null && frame.time - before.time > 500) {
            painted.fill(-1) // fast-forwarded over one or more lines
        } else if (before != null) {
            before.line?.let { line ->
                if (frame.line != line || line.matches.indices.any {
                        (26 * line.ring(it, before.time)).toInt() != (26 * line.ring(it, frame.time)).toInt()
                    }) dirty(line.top, line.height)
            }
            if (frame.time >= sequence.stampAt && before.time < sequence.finishedAt) dirty(sequence.total - 240, 272)
        }
        previous = frame
        if (end <= 0f) return
        val high = end.toInt() / TILE
        for (tile in maxOf(0, high - TILES + 1)..high) {
            val slot = tile % TILES
            if (painted[slot] == tile) continue
            paint(tile * TILE, frame.time)
            texture.paint(bitmap, slot * bitmap.height)
            painted[slot] = tile
        }
    }

    private fun paint(top: Int, time: Float) {
        val bottom = top + TILE
        canvas.drawColor(0, PorterDuff.Mode.CLEAR)
        canvas.withSave {
            scale(scale.toFloat(), scale.toFloat())
            translate(0f, -top.toFloat())
            art.sheet(this, top.toFloat(), bottom.toFloat())
            withSave {
                translate(PaperArt.INSET, 0f)
                if (top < CheckSequence.HEAD_HEIGHT) header(this)
                // Seek directly to the first visible game, even on a very long roll.
                val found = sequence.lines.binarySearchBy(top) { it.top }
                var i = if (found >= 0) found else maxOf(0, -found - 2)
                while (i < sequence.lines.size && sequence.lines[i].top < bottom) {
                    val line = sequence.lines[i++]
                    if (line.top + line.height <= top) continue
                    withSave {
                        translate(0f, line.top.toFloat())
                        game(this, line, time)
                    }
                }
                if (bottom > sequence.footerTop) {
                    translate(0f, sequence.footerTop.toFloat())
                    footer(this, top - sequence.footerTop)
                }
            }
            if (bottom > sequence.total - 240 && time >= sequence.stampAt) stamp(this, time)
        }
    }

    private fun header(c: Canvas) = with(art) {
        clover(c, 48f, 53f, .62f)
        label(c, "RESULTADO", 72f, 54f, 29f, font = type.title, centerY = true)
        label(c, "DEZENAS SORTEADAS", INNER / 2, 96f, align = Paint.Align.CENTER)
        sequence.draw.forEachIndexed { i, n -> number(c, n, 22 + i * 44.4f, 141f, 41f) }
    }

    private fun game(c: Canvas, line: CheckSequence.Line, time: Float) = with(art) {
        val entry = line.entry
        dash(c)
        label(c, entry.title, 0f, 28f, fit = INNER - 86)
        if (!line.last || time >= line.end) {
            label(c, Words.hits(entry.hits).uppercase(), INNER, 28f, align = Paint.Align.RIGHT)
        }
        entry.game.numbers.forEachIndexed { j, n ->
            number(c, n, 16.6f + j % 8 * 33.25f, 60f + 33 * (j / 8))
        }
        line.matches.forEachIndexed { i, j ->
            ring(c, 16.6f + j % 8 * 33.25f, 50f + 33 * (j / 8), j, line.ring(i, time))
        }
    }

    private fun footer(c: Canvas, top: Int) = with(art) {
        val winners = sequence.winners
        dash(c)
        label(c, if (winners.isEmpty()) "MELHOR JOGO" else "PREMIADOS", 0f, 38f, 27f)
        val score = if (winners.isEmpty()) Words.hits(sequence.best).uppercase() else winners.size.toString()
        label(c, score, INNER, 38f, 27f, Paint.Align.RIGHT)
        for (i in maxOf(0, (top - 98) / 50) until minOf(winners.size, (top + TILE) / 50 + 1)) {
            val entry = winners[i]
            label(c, entry.title, 0f, 66f + i * 50)
            label(c, Words.prizes(entry.hits, entry.game.numbers.size), 0f, 88f + i * 50)
        }
        val note = if (winners.isEmpty()) "O PRÓXIMO PODE SER O NOSSO" else "VALIDADE DO PRÊMIO: 90 DIAS"
        label(c, note, INNER / 2, 72f + winners.size * 50, 18f, Paint.Align.CENTER)
    }

    private fun stamp(c: Canvas, time: Float) {
        val k = easeIn(fraction(time, sequence.stampAt, 230f))
        val bounce = fraction(time, sequence.stampAt + 230, 160f)
        val size = 3 - 2 * k - .06f * sin(bounce * PI).toFloat()
        c.withSave {
            translate(PaperArt.WIDTH / 2, sequence.total - 82f)
            scale(size, size)
            if (k < 1) saveLayerAlpha(-170f, -90f, 170f, 90f, (k * 255).toInt())
            art.stamp(this, sequence.tier?.let { "${it.uppercase()}!" } ?: "NÃO DEU",
                0f, 0f, sequence.tier != null)
            if (k < 1) restore()
        }
    }
}
