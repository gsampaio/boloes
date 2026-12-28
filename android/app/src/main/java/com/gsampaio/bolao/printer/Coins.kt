package com.gsampaio.bolao.printer

import android.opengl.Matrix
import com.gsampaio.bolao.Sound
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.random.Random

/** A small ballistic simulation with the real shell profile as the first collision surface. */
internal class Coins(private val sound: (Sound) -> Unit) {
    private fun range(a: Float, b: Float) = mix(a, b, Random.nextFloat())

    private inner class Coin {
        var x = range(-1.3f, 1.3f)
        var y = PrinterBody.mouth.y + .35f
        var z = .5f
        var vx = range(-1.7f, 1.7f)
        var vy = range(4.5f, 10.5f)
        var vz = range(1.2f, 3.6f)
        var a = range(0f, 6f)
        var b = range(0f, 6f)
        var wa = range(-13f, 13f)
        var wb = range(-9f, 9f)
        var resting = false
    }

    private val coins = ArrayList<Coin>(150)
    private val matrix = FloatArray(16)
    val count get() = coins.size
    val moving get() = coins.any { !it.resting }

    fun spill(amount: Int, elapsedMs: Float) {
        val released = minOf(amount, 2 + (elapsedMs / 26).toInt() * 2)
        while (coins.size < released) {
            if (coins.size % 5 < 2) sound(Sound.COIN)
            coins.add(Coin())
        }
    }

    fun step(dt: Float) {
        for (i in coins.indices) {
            val c = coins[i]
            if (c.resting) continue
            c.vy -= 16 * dt
            c.x += c.vx * dt
            c.y += c.vy * dt
            c.z += c.vz * dt
            c.a += c.wa * dt
            c.b += c.wb * dt
            if (c.z < PrinterBody.FRONT + .05f && abs(c.x) < PrinterBody.WIDTH / 2 && c.vy < 0) {
                val top = PrinterBody.top(minOf(PrinterBody.FRONT, c.z)) + .06f
                if (c.y < top && c.y > top - .5f) {
                    c.y = top
                    c.vy = maxOf(1.1f, -c.vy * .34f)
                    c.vz = maxOf(c.vz, 1.3f)
                    c.wa *= .6f
                } else if (c.y < top) c.z = PrinterBody.FRONT + .06f
            }
            val ground = .04f + i % 4 * .03f
            if (c.y < ground && c.vy < 0) {
                c.y = ground
                if (c.vy > -1.4f) {
                    c.resting = true
                    c.a = 0f
                    c.b = range(-.06f, .06f)
                } else {
                    if (Random.nextInt(4) == 0) sound(Sound.CLINK)
                    c.vx *= .55f
                    c.vy *= -.36f
                    c.vz *= .55f
                    c.wa *= .5f
                    c.wb *= .4f
                }
            }
        }
    }

    fun instances(buffer: FloatBuffer, sink: Float) {
        buffer.clear()
        for (i in coins.indices) {
            val c = coins[i]
            Matrix.setIdentityM(matrix, 0)
            Matrix.translateM(matrix, 0, c.x, c.y - sink, c.z)
            Matrix.rotateM(matrix, 0, c.a * DEGREES, 1f, 0f, 0f)
            Matrix.rotateM(matrix, 0, i * DEGREES, 0f, 1f, 0f)
            Matrix.rotateM(matrix, 0, c.b * DEGREES, 0f, 0f, 1f)
            buffer.put(matrix)
        }
    }
}
