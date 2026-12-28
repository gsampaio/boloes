package com.gsampaio.bolao.printer

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Original counter printer, in the same world units as the Metal scene. */
internal object PrinterBody {
    const val WIDTH = 3.86f
    const val FRONT = 1.5f
    private const val BACK = -2.1f
    private const val MOUTH_HALF = 1.53f
    private const val BEVEL = .09f
    val mouth = V(0f, 1.96f, .36f)
    val key = V(.71f, .6f, FRONT + .004f)
    private val profile = listOf(1.5f to 2.02f, .45f to 2.26f, .15f to 2.31f, -.55f to 2.5f, -2.1f to 2.5f)

    fun top(z: Float): Float {
        for (i in 1..profile.lastIndex) {
            val (bz, by) = profile[i]
            if (z >= bz) {
                val (az, ay) = profile[i - 1]
                return mix(by, ay, (z - bz) / (az - bz))
            }
        }
        return 2.5f
    }

    private fun rounding(z: Float, f: Float, b: Float): Float {
        val front = z - (FRONT - f)
        val back = BACK + b - z
        if (front > 0) return f - sqrt(maxOf(0f, f * f - front * front))
        return if (back > 0) b - sqrt(maxOf(0f, b * b - back * back)) else 0f
    }

    private fun arc(c: V, from: Float, to: Float) = (0..6).map {
        val a = mix(from, to, it / 6f)
        c + V(cos(a) * BEVEL, sin(a) * BEVEL)
    }

    private fun section(z: Float): List<V> {
        val w = WIDTH / 2 - rounding(z, .44f, .3f)
        val h = top(z) - rounding(z, .13f, .13f)
        return listOf(V(-w, .05f, z), V(-w, h - BEVEL, z)) +
            arc(V(-w + BEVEL, h - BEVEL, z), 2 * HALF_PI, HALF_PI) +
            arc(V(w - BEVEL, h - BEVEL, z), HALF_PI, 0f) +
            listOf(V(w, h - BEVEL, z), V(w, .05f, z))
    }

    private fun Shape.lever(angle: Float = 0f) {
        offset = V(WIDTH / 2 - .02f, 1.98f, .06f)
        rotation = { p ->
            V(p.z, p.x * sin(angle) + p.y * cos(angle), p.y * sin(angle) - p.x * cos(angle))
        }
    }

    val shell by lazy {
        Shape().apply {
            val nose = (0..14).map { FRONT - .44f + .44f * sin((14 - it) / 14f * HALF_PI) }
            val tail = (0..14).map { BACK + .3f - .3f * sin(it / 14f * HALF_PI) }
            loft(nose + listOf(.8f, .475f), ::section)
            loft(listOf(.15f, -.2f, -.5f, -.6f, -1.2f) + tail, ::section)
            for (side in listOf(-1f, 1f)) {
                loft(listOf(.445f, .3f, .15f)) { z ->
                    val h = top(z)
                    val w = WIDTH / 2
                    val rim = listOf(V(MOUTH_HALF, .05f, z), V(MOUTH_HALF, h, z)) +
                        arc(V(w - BEVEL, h - BEVEL, z), HALF_PI, 0f) + V(w, .05f, z)
                    rim.map { it.copy(x = it.x * side) }
                }
            }
            lever(.16f)
            plate(.58f, .17f, .075f, .13f, .035f, V(.06f, .02f, .02f))
        }.vertices
    }

    val gaps by lazy {
        Shape().apply {
            box(V(WIDTH - .05f, 2.1f, .05f), V(0f, 1.08f, .46f))
            box(V(MOUTH_HALF * 2, 1.7f, .34f), V(0f, .95f, .3f))
            box(V(WIDTH - .3f, .08f, 3.2f), V(0f, .04f, -.3f))
            for (side in listOf(-1f, 1f)) box(V(.012f, .022f, 1.9f), V(side * WIDTH / 2, 1.66f, -.84f))
            plate(2.98f, .1f, .045f, .01f, center = V(0f, .2f, FRONT - .004f))
            plate(3.04f, .74f, .09f, .012f, .006f, V(0f, 1.2f, FRONT - .004f))
            plate(1.56f, .44f, .07f, .006f, center = V(key.x, key.y, FRONT + .001f))
            lever()
            plate(.74f, .34f, .13f, .03f, .01f, V(.1f, -.06f, 0f))
        }.vertices
    }

    val cutter by lazy {
        Shape().apply {
            val w = MOUTH_HALF * 2 / 56f
            val y = 2.215f
            val z = .449f
            repeat(56) {
                val x = -MOUTH_HALF + it * w
                triangle(V(x, y + .05f, z), V(x + w, y + .05f, z), V(x + w / 2, y + .085f, z))
            }
            box(V(MOUTH_HALF * 2, .05f, .012f), V(0f, y + .025f, z - .006f))
        }.vertices
    }

    val keycap by lazy { Shape().apply { plate(1.52f, .4f, .055f, .02f, .008f) }.vertices }
    val lamp by lazy { Shape().apply { plate(.042f, .12f, .02f, .006f) }.vertices }
    val coin by lazy { Shape().apply { coin() }.vertices }

    fun prepare() {
        // Warm immutable geometry while the user is choosing the draw.
        shell
        gaps
        cutter
        keycap
        lamp
        coin
    }
}
