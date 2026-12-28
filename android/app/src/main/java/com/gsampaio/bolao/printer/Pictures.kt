package com.gsampaio.bolao.printer

import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.PaperArt
import kotlin.math.abs

/** Canvas labels map to physical planes on the model. Only the display changes each frame. */
internal class Pictures(private val art: PaperArt, draw: List<Int>) {
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold = Typeface.create(Typeface.DEFAULT, 600, false)

    private fun picture(w: Int, h: Int, paint: Canvas.() -> Unit): Texture {
        val image = createBitmap(w, h)
        Canvas(image).paint()
        val texture = Texture().apply {
            allocate(w, h)
            paint(image)
        }
        image.recycle()
        return texture
    }

    val word = picture(320, 96) {
        art.label(this, "bolão", 2f, 48f, 62f, color = Color(0xff8b8f93), font = art.type.slip(800), centerY = true)
    }
    val digits = picture(440, 52) {
        repeat(6) { i ->
            art.label(this, (i + 1).toString(), 50f + i * 68, 26f, 36f, Paint.Align.CENTER,
                Color(0xff85898d), medium, centerY = true)
        }
    }
    val coin = picture(128, 128) {
        val bronze = Color(0xffa86d12)
        drawColor(0xffffd267.toInt())
        drawCircle(64f, 64f, 48f, art.stroke(bronze, 6f))
        art.clover(this, 64f, 64f, 1.25f, bronze)
    }
    val slip = picture(748, 1000) {
        drawColor(art.ink.paper.toArgb())
        drawRect(16f, 150f, 732f, 984f, art.fill(art.ink.field))
        art.clover(this, 70f, 76f, 1.1f)
        art.label(this, "resultado", 118f, 76f, 74f, font = art.type.slip(800), fit = 600f, centerY = true)
        repeat(60) { i ->
            val x = 96f + i % 10 * 66
            val y = 290f + i / 10 * 112
            art.label(this, "[${Words.two(i + 1)}]", x, y, 32f, Paint.Align.CENTER,
                art.ink.number, art.type.slip(), centerY = true)
            if (i % 10 == 0) drawRect(28f, y - 8, 54f, y + 8, art.fill(art.ink.text))
            if (i + 1 in draw) repeat(6) { j ->
                val side = if (j % 2 == 0) -26f else 26f
                drawLine(x + side, y - 15 + j * 5, x - side, y - 10 + j * 5, art.stroke(art.ink.pen, 9f))
            }
        }
    }
    private fun key(title: String) = picture(608, 160) {
        art.label(this, title, 304f, 80f, 64f, Paint.Align.CENTER, Color(0xfff1f2f3), bold, 568f, centerY = true)
    }
    val skip = key("Pular")
    val save = key("Guardar")

    private val screen = createBitmap(1168, 252)
    private val canvas = Canvas(screen)
    val display = Texture().apply { allocate(screen.width, screen.height) }
    private var last: CheckSequence.Display? = null
    private var fade = 0f
    private var progress = 0f

    fun update(state: CheckSequence.Display, dt: Float, still: Boolean) {
        val target = state.progress ?: 0f
        val previous = last
        if (previous == state && fade == 1f && progress == target) return
        if (previous != state) {
            if (previous?.caption != state.caption ||
                previous.value.filterNot(Char::isDigit) != state.value.filterNot(Char::isDigit)) fade = 0f
            if (previous?.progress == null || state.progress == null) progress = target
        }
        fade = if (still) 1f else minOf(1f, fade + dt / .18f)
        progress += (target - progress) * minOf(dt * 12, 1f)
        if (abs(target - progress) < .001f || still) progress = target
        last = state
        canvas.drawColor(0xff060708.toInt())
        art.label(canvas, state.caption, 40f, 51f, 48f, color = Color(0xff969ba1).copy(alpha = fade),
            font = medium, fit = 1088f, centerY = true)
        art.label(canvas, state.value, 36f, 134f, 102f, color = Color(0xfff4f5f6).copy(alpha = fade),
            font = bold, fit = 1088f, centerY = true)
        if (state.progress != null) {
            canvas.drawRect(40f, 218f, 1128f, 224f, art.fill(Color(0xff2a2d31)))
            canvas.drawRect(40f, 218f, 40 + 1088 * progress, 224f, art.fill(Color(0xfff4f5f6)))
        }
        display.paint(screen)
    }
}
