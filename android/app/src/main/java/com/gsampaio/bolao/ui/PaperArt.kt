package com.gsampaio.bolao.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withSave
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.Ink
import com.gsampaio.bolao.ui.theme.Lettering
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalArt = staticCompositionLocalOf<PaperArt> { error("Missing paper") }

/**
 * Art is measured in paper points. Compose scales it to density and the GL
 * thread paints the same paths into the moving roll with its own instance.
 */
class PaperArt(val ink: Ink, val type: Lettering) {
    companion object {
        const val WIDTH = 334f
        const val INSET = 34f
        const val INNER = WIDTH - 2 * INSET
        const val CELL = INNER / 8
        const val LINE = 33f

        fun bars(key: String): Path {
            var h = 7L
            key.codePoints().forEach { h = (h * 31 + it) % 2147483647L }
            var x = 0f
            return Path().apply {
                while (x < INNER - 2) {
                    h = h * 16807 % 2147483647L
                    val w = 1 + h % 4
                    addRect(x, 0f, minOf(INNER, x + w), 46f, Path.Direction.CW)
                    x += w + 1 + (h shr 4) % 3
                }
            }
        }
    }

    private val sprig = Path().apply {
        moveTo(0f, -2f)
        cubicTo(-3f, -7f, -13f, -9f, -13f, -17f)
        cubicTo(-13f, -23f, -5f, -26f, 0f, -19f)
        cubicTo(5f, -26f, 13f, -23f, 13f, -17f)
        cubicTo(13f, -9f, 3f, -7f, 0f, -2f)
        close()
    }
    private val edgeFont = Typeface.create("sans-serif", Typeface.BOLD)
    private val lineDash = DashPathEffect(floatArrayOf(6f, 4f), 0f)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
    private val path = Path()

    fun fill(color: Color): Paint = brush.apply {
        this.color = color.toArgb()
        style = Paint.Style.FILL
        pathEffect = null
    }

    fun stroke(color: Color, width: Float): Paint = fill(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun clover(c: Canvas, x: Float, y: Float, scale: Float, color: Color = ink.text, angle: Float = 45f) {
        c.withSave {
            translate(x, y)
            scale(scale, scale)
            rotate(angle)
            val leaf = fill(color)
            repeat(4) {
                drawPath(sprig, leaf)
                rotate(90f)
            }
        }
    }

    fun label(
        c: Canvas, value: String, x: Float, y: Float, size: Float = 21f,
        align: Paint.Align = Paint.Align.LEFT, color: Color = ink.text, font: Typeface = type.thermal,
        fit: Float = INNER, stretch: Float = 1f, centerY: Boolean = false,
    ) {
        text.typeface = font
        text.textSize = size
        text.textAlign = align
        text.color = color.toArgb()
        text.textScaleX = 1f
        text.textScaleX = minOf(stretch, fit / text.measureText(value).coerceAtLeast(1f))
        val baseline = if (centerY) y - (text.ascent() + text.descent()) / 2 else y
        c.drawText(value, x, baseline, text)
    }

    fun number(c: Canvas, n: Int, x: Float, y: Float, size: Float = 31f) {
        label(c, Words.two(n), x, y, size, Paint.Align.CENTER, stretch = 1.18f)
    }

    fun ring(c: Canvas, x: Float, y: Float, variant: Int, progress: Float = 1f) {
        if (progress <= 0) return
        path.rewind()
        for (j in 0..maxOf(1, (26 * progress).toInt())) {
            val a = -2.4f + j / 26f * 6.7f + (variant % 2) * .4f
            val q = 1 + j * .004f
            val px = x + cos(a) * 17 * q
            val py = y + sin(a) * 15 * q
            if (j == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        c.drawPath(path, stroke(ink.ring, 2.8f))
    }

    fun dash(c: Canvas, y: Float = 1f) {
        val p = stroke(ink.text.copy(alpha = .42f), 2f)
        p.strokeCap = Paint.Cap.BUTT
        p.pathEffect = lineDash
        c.drawLine(0f, y, INNER, y, p)
    }

    fun stamp(c: Canvas, title: String, x: Float, y: Float, win: Boolean, small: Boolean = false) {
        val color = if (win) ink.go else ink.number
        val size = when {
            small -> 16f
            title.length < 6 -> 48f
            win -> 38f
            else -> 30f
        }
        text.typeface = type.title
        text.textSize = size
        text.textScaleX = 1f
        val w = text.measureText(title) / 2 + if (small) 7 else 16
        val h = if (small) 12f else if (title.length < 6) 34f else 28f
        c.withSave {
            translate(if (small) x - w else x, y)
            rotate(if (small) -6f else -10.89f)
            drawRoundRect(-w, -h, w, h, 10f, 10f, fill(ink.paper.copy(alpha = .75f)))
            drawRoundRect(-w, -h, w, h, 10f, 10f, stroke(color, if (small) 2.5f else 5f))
            label(this, title, 0f, 0f, size, Paint.Align.CENTER, color, type.title, centerY = true)
        }
    }

    /** Only the visible interval is sent to the texture when more paper feeds. */
    fun sheet(c: Canvas, top: Float, bottom: Float, height: Float = Float.POSITIVE_INFINITY) {
        c.withSave {
            if (top < 7 || bottom > height - 7) {
                path.rewind()
                val count = (WIDTH / 12).roundToInt()
                val step = WIDTH / count
                path.moveTo(0f, 6f)
                repeat(count) { i ->
                    path.lineTo((i + .5f) * step, 0f)
                    path.lineTo((i + 1) * step, 6f)
                }
                if (height.isFinite()) {
                    path.lineTo(WIDTH, height - 6)
                    for (i in count - 1 downTo 0) {
                        path.lineTo((i + .5f) * step, height)
                        path.lineTo(i * step, height - 6)
                    }
                } else {
                    path.lineTo(WIDTH, bottom + 8)
                    path.lineTo(0f, bottom + 8)
                }
                path.close()
                clipPath(path)
            }
            drawRect(0f, top, WIDTH, bottom, fill(ink.paper))
            var wave = 40f + maxOf(0, ((top - 40) / 280).toInt()) * 280
            val print = stroke(ink.wave, 1.2f)
            while (wave < bottom) {
                withSave {
                    translate(WIDTH / 2, wave + 140f)
                    repeat(12) {
                        val radius = 30f + 2 * it
                        drawOval(-126f, -radius, 126f, radius, print)
                        rotate(15f)
                    }
                }
                wave += 280
            }
            val roll = !height.isFinite()
            edge(this, 5f, if (roll) 8f else 0f, top, bottom)
            edge(this, WIDTH - 25f, if (roll) 103f else 90f, top, bottom)
        }
    }

    private fun edge(c: Canvas, x: Float, start: Float, top: Float, bottom: Float) {
        var y = start + maxOf(0, ((top - start) / 190).toInt()) * 190
        while (y < bottom) {
            c.withSave {
                translate(x + 15, y + 182)
                rotate(-90f)
                label(this, "boa sorte", 0f, 0f, 14f, color = ink.blue, font = edgeFont)
                label(this, "bolão", 90f, 0f, 14f, color = ink.blue, font = edgeFont)
            }
            clover(c, x + 10, y + 109, .3f, ink.blue, 0f)
            clover(c, x + 10, y + 25, .3f, ink.blue, 0f)
            y += 190f
        }
    }
}
