package com.gsampaio.bolao.printer

import android.graphics.Rect
import android.opengl.Matrix
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.printer.CheckSequence.Companion.ARRIVE
import com.gsampaio.bolao.printer.CheckSequence.Companion.HEADER
import com.gsampaio.bolao.printer.CheckSequence.Companion.INTAKE
import com.gsampaio.bolao.printer.CheckSequence.Companion.LOWER
import com.gsampaio.bolao.printer.PaperMesh.LEAN
import com.gsampaio.bolao.printer.PaperMesh.UNIT
import java.nio.FloatBuffer
import kotlin.math.*
import kotlin.random.Random

/** Small snapshot for Activity recreation. Only the renderer writes these values. */
internal class Playback(@Volatile var time: Float = 0f, @Volatile var scroll: Float = 0f)

/** All mutable scene state lives on the GL thread, including gestures queued by Compose. */
internal class PrinterScene(
    val sequence: CheckSequence,
    val still: Boolean,
    private val playback: Playback,
    private val play: (Sound, Boolean) -> Unit,
    private val result: () -> Unit,
    private val closed: () -> Unit,
) {
    companion object {
        private const val ELEVATION = .47f
        private const val FOV = 28f
    }

    private val coinsEnabled = !still && playback.time < sequence.finishedAt
    private var reported = false
    private var tearing = false
    private var left = false
    private var skip = false
    private var time = if (still) sequence.finishedAt else playback.time.coerceIn(0f, sequence.finishedAt)
    private var seconds = 0f
    private var sinceWin = 0f
    private var tear = 0f
    private var press = 1f
    private var turn = 0f
    private var turnSpeed = 0f
    private var held = false
    private var sway = 0f
    private var swaySpeed = 0f
    private var shake = 0f
    private var pulse = 0f
    private var scroll = playback.scroll
    private var goal = scroll
    private var slotStep = -1
    private var lastTick = sequence.frame(time).fed

    private val projection = identity()
    private val view = identity()
    private val keyView = identity()
    val camera = identity()
    val body = identity()
    val key = identity()
    val paper = identity()
    val slip = identity()
    val contact = identity()
    val coins = Coins { play(it, true) }
    val finished get() = time >= sequence.finishedAt
    val idle get() = finished && !tearing && !held && !coins.moving && abs(goal - scroll) < .2f &&
        abs(turn) < .001f && abs(sway) < .002f && press >= 1f && sinceWin > 1f
    val slipVisible get() = time in ARRIVE..<HEADER
    val end get() = frame.fed - slack
    private val slack get() = max(0f, scroll - 400)
    private val maxScroll get() = max(0f, frame.fed - 430)
    var frame = sequence.frame(time)
        private set
    var eye = V()
        private set
    var bodyY = 8f
        private set
    var spread = 1f
        private set
    var slotGlow = 0f
        private set
    var sink = 0f
        private set

    fun drag(x: Float, y: Float) {
        held = true
        turn = (turn - x * .005f).coerceIn(-.75f, .75f)
        turnSpeed = 0f
        if (finished && !tearing) goal = (goal + y * 1.15f).coerceIn(0f, maxScroll)
    }

    fun release(velocity: Float) {
        held = false
        if (still) turn = 0f
        if (finished && !tearing && !still) goal = (goal + velocity * .22f).coerceIn(0f, maxScroll)
    }

    fun keyPressed() {
        if (tearing) return
        play(Sound.PRESS, true)
        press = 0f
        if (finished) {
            tearing = true
            goal = 0f
        } else if (time < sequence.resultAt + 800) skip = true
    }

    fun update(delta: Float, width: Int, height: Int, bottomInset: Int) {
        seconds += delta
        press = min(1f, press + delta / .17f)
        if (!finished) {
            val previous = frame
            time = if (skip) sequence.resultAt + 800 else min(sequence.finishedAt, time + delta * 1000)
            frame = sequence.frame(time)
            if (!skip) events(previous)
            skip = false
        }
        if (!reported && time >= sequence.resultAt) {
            reported = true
            result()
            // Reduced motion jumps straight to the verdict. Don't replay it on rotation.
            if (still && playback.time < sequence.finishedAt) {
                play(if (sequence.tier == null) Sound.THUD else Sound.WIN, true)
            }
        }
        if (tearing) {
            val previous = tear
            tear = if (still) 940f else tear + delta * 1000
            if (previous < 260 && tear >= 260) {
                play(Sound.RIP, !still)
                if (!still) shake = .06f
            }
            if (!left && tear >= 940f) {
                left = true
                closed()
            }
        } else if (finished) {
            if (coinsEnabled && sequence.coins > 0) coins.spill(sequence.coins, sinceWin * 1000)
            sinceWin += delta
        }

        // Fixed, bounded substeps keep springs and bounces stable during slow frames.
        val steps = ceil(delta * 120).toInt().coerceAtLeast(1)
        repeat(steps) { physics(delta / steps) }
        playback.time = time
        playback.scroll = scroll
        pose()
        aim(width, height, bottomInset)
    }

    private fun events(previous: CheckSequence.Frame) {
        fun passed(at: Float) = previous.time < at && time >= at
        if (passed(495f)) {
            play(Sound.THUD, true)
            shake = .09f
        }
        if (passed(INTAKE)) play(Sound.FEED, true)
        if (passed(HEADER)) play(Sound.KEY, true)
        if (frame.fed != previous.fed) {
            if (frame.fed - lastTick >= 20) {
                lastTick = frame.fed
                play(Sound.TICK, true)
            }
            swaySpeed += Random.nextFloat() * .28f - .12f
            pulse = 1f
        }
        // A slow frame can finish one game and already be feeding the next one.
        if (previous.time < sequence.resultAt && time >= CheckSequence.GAMES) {
            val first = previous.line?.index ?: 0
            val last = frame.line?.index ?: sequence.lines.lastIndex
            for (index in first..last) {
                val line = sequence.lines[index]
                if (line.last) {
                    for (j in line.matches.indices) if (passed(line.countAt(j))) {
                        play(Sound.PEN, false)
                        play(Sound.hit(j + 1), true)
                    }
                } else if (passed(line.feedEnd)) {
                    for (j in line.matches.indices) play(Sound.hit(j), false)
                }
            }
        }
        if (passed(sequence.stampAt + 230)) {
            play(Sound.THUD, true)
            shake = .16f
            pulse = 1f
            swaySpeed += 2.4f
        }
        if (passed(sequence.finishedAt) && sequence.coins > 0) play(Sound.WIN, true)
    }

    private fun physics(dt: Float) {
        if (!held) {
            turnSpeed += (-turn * 70 - turnSpeed * 9) * dt
            turn += turnSpeed * dt
        }
        swaySpeed += (-sway * 90 - swaySpeed * 7) * dt
        sway += swaySpeed * dt * .4f
        scroll = if (still || abs(goal - scroll) < .05f) goal else mix(scroll, goal, min(1f, dt * 14))
        pulse *= exp(-dt * 22)
        shake *= exp(-dt * 11)
        coins.step(dt)
    }

    private fun pose() {
        val k = fraction(time, 0f, 900f)
        val squash = if (k in .55f..<1f) exp(-(k - .55f) * 9) * sin((k - .55f) * 34) * .05f else 0f
        val drop = when {
            k < .55f -> 1 - easeIn(k / .55f)
            k < .82f -> .05f * sin((k - .55f) / .27f * PI.toFloat())
            else -> 0f
        }
        val gone = easeIn(fraction(tear, 520f, 420f))
        bodyY = drop * 8 - gone * 5.5f
        sink = gone * 1.65f
        Matrix.setIdentityM(body, 0)
        body.translate(sin(seconds * 130) * .012f * pulse, bodyY, 0f)
        Matrix.scaleM(body, 0, 1 + squash * .5f, 1 - squash, 1f)
        spread = 1 / (1 + max(0f, bodyY) * .25f)
        Matrix.setIdentityM(contact, 0)
        Matrix.scaleM(contact, 0, spread, 1f, spread)
        body.copyInto(key)
        val p = PrinterBody.key
        key.translate(p.x, p.y, p.z - .03f * sin(press * PI.toFloat()))
        body.copyInto(paper)
        val mouth = PrinterBody.mouth
        val rip = easeIn(fraction(tear, 260f, 620f))
        paper.translate(mouth.x + rip * 1.2f, mouth.y + rip * 9, mouth.z + rip * 1.6f)
        paper.rotateX(-rip * .4f)
        paper.rotateZ(-rip * .5f)
        slotGlow = 0f
        if (slipVisible) poseSlip()
    }

    private fun poseSlip() {
        val front = PrinterBody.FRONT
        Matrix.setIdentityM(slip, 0)
        when {
            time < LOWER -> {
                val k = easeOut(fraction(time, ARRIVE, 620f))
                slip.translate(0f, mix(11.5f, 3.1f, k), 3.7f)
                slip.rotateX(mix(.5f, -.4f, k))
                slip.rotateZ((1 - k) * .3f)
            }
            time < INTAKE -> {
                val k = easeBoth(fraction(time, LOWER, 520f))
                slip.translate(0f, mix(3.1f, .12f, k), mix(3.7f, front + 1.93f, k))
                slip.rotateX(mix(-.4f, -1.52f, k))
            }
            else -> {
                val step = (fraction(time, INTAKE, 820f) * 24).toInt()
                if (step != slotStep) {
                    slotStep = step
                    pulse = 1f
                }
                val k = step / 24f
                slip.translate(0f, mix(.12f, .24f, k), mix(front + 1.93f, front - 1.95f, k))
                slip.rotateX(-1.52f)
                slotGlow = .4f + .6f * Random.nextFloat()
            }
        }
    }

    private fun aim(width: Int, height: Int, bottomInset: Int) {
        val aspect = width.toFloat() / height
        val h = max(4.3f / aspect, 7.4f)
        val intro = 1 - easeBoth(fraction(time, 950f, 1100f))
        val distance = h / 2 / tan(FOV / 2 / DEGREES) * (1 + intro * .3f)
        val idle = if (still) 0f else sin(seconds / 2.1f) * .075f
        val a = turn + .62f * intro + idle
        val e = ELEVATION + .13f * intro
        val margin = max(.46f, h * bottomInset / height + .16f)
        val target = V(
            0f,
            (h / 2 - margin - PrinterBody.FRONT * sin(ELEVATION)) / cos(ELEVATION) +
                scroll * UNIT * cos(LEAN) + sin(seconds * 90) * shake,
            -scroll * UNIT * sin(LEAN),
        )
        eye = target + V(sin(a) * cos(e), sin(e), cos(a) * cos(e)) * distance
        view.look(eye, target)
        Matrix.perspectiveM(projection, 0, FOV, aspect, 1f, max(60f, distance + 20f))
        camera.product(projection, view)
    }

    /** Project all four corners so the Android button follows the physical key. */
    fun keyBounds(width: Int, height: Int): Rect {
        keyView.product(camera, key)
        val rect = Rect(Int.MAX_VALUE, Int.MAX_VALUE, Int.MIN_VALUE, Int.MIN_VALUE)
        for (i in 0..3) {
            val x = if (i % 2 == 0) -.78f else .78f
            val y = if (i < 2) -.24f else .24f
            fun component(j: Int) = keyView[j] * x + keyView[j + 4] * y + keyView[j + 8] * .03f + keyView[j + 12]
            val w = component(3)
            val px = ((component(0) / w + 1) * width / 2).roundToInt()
            val py = ((1 - component(1) / w) * height / 2).roundToInt()
            rect.left = min(rect.left, px)
            rect.top = min(rect.top, py)
            rect.right = max(rect.right, px)
            rect.bottom = max(rect.bottom, py)
        }
        return rect
    }

    fun paperVertices(out: FloatBuffer) = PaperMesh.write(out, frame.fed, slack, sway)
}
