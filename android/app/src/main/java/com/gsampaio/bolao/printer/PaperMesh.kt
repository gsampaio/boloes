package com.gsampaio.bolao.printer

import com.gsampaio.bolao.ui.PaperArt
import java.nio.FloatBuffer
import kotlin.math.*

internal object PaperMesh {
    const val SEGMENTS = 100
    const val UNIT = 2.9f / PaperArt.WIDTH
    const val LEAN = .3f

    /** A continuously bending triangle strip. Texture coordinates trail the feed motor. */
    fun write(out: FloatBuffer, fed: Float, start: Float, sway: Float) {
        val end = fed - start
        val length = end.coerceIn(.01f, (PaperRoll.WINDOW - PaperRoll.TILE - 1f))
        val ds = length / SEGMENTS
        val curl = 1.05f * min(1f, fed / 90)
        var y = start * UNIT * cos(LEAN)
        var z = -start * UNIT * sin(LEAN)
        out.clear()
        for (i in 0..SEGMENTS) {
            val s = start + i * ds
            // The slot guides the first 44 paper points. Without that guide the
            // leading curl intersects the rear casing while the roll is short.
            val free = easeBoth(fraction(s, 44f, 48f))
            val angle = LEAN + free * (curl * exp(-(fed - s) / 95) + sway * min(1f, s / 500))
            val shade = (1 - .5f * max(0f, sin(angle - LEAN))) * (if (s < 34) .72f + .28f * s / 34 else 1f)
            val dy = cos(angle)
            val dz = sin(angle)
            for (side in 0..1) {
                out.put(if (side == 0) -1.45f else 1.45f).put(y).put(z).put(shade)
                out.put(0f).put(dz).put(dy)
                out.put(side.toFloat()).put((fed - s) / PaperRoll.WINDOW)
            }
            y += dy * ds * UNIT
            z -= dz * ds * UNIT
        }
    }
}
