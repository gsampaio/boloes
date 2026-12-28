package com.gsampaio.bolao

import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.SparseArray
import android.view.HapticFeedbackConstants as Haptic
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

val LocalFeedback = staticCompositionLocalOf<Feedback> { error("Missing feedback") }

enum class Sound(val touch: Int? = null) {
    KEY(Haptic.KEYBOARD_TAP), PEN(Haptic.TEXT_HANDLE_MOVE), TICK(Haptic.CLOCK_TICK),
    PRESS(Haptic.VIRTUAL_KEY), FEED(Haptic.CLOCK_TICK), THUD(Haptic.LONG_PRESS),
    NO(Haptic.REJECT), COIN(Haptic.CLOCK_TICK), CLINK, RIP(Haptic.LONG_PRESS), WIN(Haptic.CONFIRM),
    HIT0(Haptic.KEYBOARD_TAP), HIT1(Haptic.KEYBOARD_TAP), HIT2(Haptic.KEYBOARD_TAP),
    HIT3(Haptic.KEYBOARD_TAP), HIT4(Haptic.KEYBOARD_TAP), HIT5(Haptic.KEYBOARD_TAP),
    HIT6(Haptic.KEYBOARD_TAP), HIT7(Haptic.KEYBOARD_TAP);

    companion object {
        fun hit(index: Int) = entries[HIT0.ordinal + index.coerceIn(0, 7)]
    }
}

/** Short overlapping, synthesized effects. Haptics use the system's touch feedback settings. */
class Feedback(private val view: View) {
    private var released = false
    private fun active() = !released && view.isAttachedToWindow && view.hasWindowFocus()
    private val sounds = Effects(view.context.cacheDir, ::active)

    fun play(sound: Sound, haptic: Boolean = true) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            view.post { play(sound, haptic) }
            return
        }
        if (!active()) return
        if (haptic) sound.touch?.let { view.performHapticFeedback(it) }
        sounds.play(sound)
    }

    fun release() {
        released = true
        sounds.release()
    }
}

/** Like the iOS synth, allow overlapping notes. Android's media slider controls the mix. */
internal class Effects(cacheDir: File, private val active: () -> Boolean) {
    private val pool = SoundPool.Builder().setMaxStreams(14).setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    ).build()

    private val loading = SparseArray<Sound>()
    private val ready = IntArray(Sound.entries.size)
    private val pendingUntil = LongArray(Sound.entries.size)
    private val prepare: Job

    init {
        // load() only allocates a sample ID. Playback is safe after the decoder calls back.
        pool.setOnLoadCompleteListener { _, id, status ->
            val sound = loading[id] ?: return@setOnLoadCompleteListener
            loading.remove(id)
            if (status != 0) {
                Log.w("Bolões", "Could not decode $sound ($status)")
                return@setOnLoadCompleteListener
            }
            ready[sound.ordinal] = id
            if (pendingUntil[sound.ordinal] > SystemClock.uptimeMillis() && active()) play(sound)
        }
        prepare = CoroutineScope(Dispatchers.IO).launch {
            for (sound in Sound.entries) {
                ensureActive()
                try {
                    load(sound, cacheDir)
                } catch (error: IOException) {
                    Log.w("Bolões", "Could not prepare $sound", error)
                }
            }
        }
    }

    private suspend fun load(sound: Sound, cacheDir: File) {
        val wav = Synth.wav(sound)
        val file = File.createTempFile("boloes", ".wav", cacheDir)
        try {
            file.writeBytes(wav)
            file.inputStream().use { stream ->
                // SoundPool duplicates the descriptor. Keep its state and callbacks on the main thread.
                withContext(Dispatchers.Main.immediate) {
                    val id = pool.load(stream.fd, 0, wav.size.toLong(), 1)
                    if (id != 0) loading.put(id, sound) else Log.w("Bolões", "Could not load $sound")
                }
            }
        } finally {
            file.delete()
        }
    }

    fun play(sound: Sound): Int {
        val id = ready[sound.ordinal]
        if (id == 0) {
            // During cold start, keep one recent tap per effect and discard stale inputs.
            pendingUntil[sound.ordinal] = SystemClock.uptimeMillis() + 150
            return 0
        }
        // A burst of coins should never cut off the winner's chime or paper tear.
        val priority = when (sound) {
            Sound.WIN, Sound.RIP -> 2
            Sound.COIN, Sound.CLINK -> 0
            else -> 1
        }
        return pool.play(id, 1f, 1f, priority, 0, 1f)
    }

    fun release() {
        prepare.cancel()
        pool.setOnLoadCompleteListener(null)
        loading.clear()
        pool.release()
    }
}

internal object Synth {
    private const val rate = 44100
    private enum class Wave { SINE, SQUARE, SAW, TRIANGLE }

    fun wav(sound: Sound): ByteArray {
        val samples = FloatArray(rate)
        var end = 0

        fun tone(
            from: Int, to: Int, ms: Int, volume: Double, wave: Wave = Wave.SINE, at: Int = 0,
        ) {
            val start = at * rate / 1000
            val n = ms * rate / 1000
            var phase = 0.0
            var pitch = from.toDouble() / rate
            val bend = (to.toDouble() / from).pow(1.0 / n)
            val decay = (.0008 / volume).pow(1.0 / n)
            var amplitude = volume
            repeat(n) { i ->
                phase += pitch
                phase -= floor(phase)
                val s = when (wave) {
                    Wave.SINE -> sin(2 * PI * phase)
                    Wave.SQUARE -> if (phase < .5) 1.0 else -1.0
                    Wave.SAW -> phase * 2 - 1
                    Wave.TRIANGLE -> 1 - 4 * abs(phase - .5)
                }
                samples[start + i] += (s * amplitude).toFloat()
                amplitude *= decay
                pitch *= bend
            }
            end = maxOf(end, start + n)
        }

        fun noise(ms: Int, volume: Double, cutoff: Int, band: Boolean = false, at: Int = 0) {
            val n = ms * rate / 1000
            val start = at * rate / 1000
            val w = 2 * PI * cutoff / rate
            val a = sin(w) / 2
            val a0 = 1 + a
            val b0 = (if (band) a else (1 - cos(w)) / 2) / a0
            val b1 = if (band) 0.0 else (1 - cos(w)) / a0
            val b2 = if (band) -b0 else b0
            val a1 = -2 * cos(w) / a0
            val a2 = (1 - a) / a0
            var x1 = 0.0
            var x2 = 0.0
            var y1 = 0.0
            var y2 = 0.0
            repeat(n) { i ->
                val x = Random.nextDouble(-1.0, 1.0) * (1.0 - i.toDouble() / n)
                val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1
                x1 = x
                y2 = y1
                y1 = y
                samples[start + i] += (y * volume).toFloat()
            }
            end = maxOf(end, start + n)
        }

        when (sound) {
            Sound.KEY -> {
                noise(30, .3, 2600)
                tone(190, 120, 50, .08)
            }
            Sound.PRESS -> {
                noise(30, .3, 2600)
                tone(210, 120, 70, .14)
            }
            Sound.PEN -> repeat(4) { noise(55, .14, 4200, true, it * 65) }
            Sound.TICK -> {
                tone(118, 96, 45, .07, Wave.SQUARE)
                noise(40, .1, 3200, true)
            }
            Sound.FEED -> repeat(9) { tone(82 + 4 * it, 76 + 4 * it, 60, .06, Wave.SAW, it * 55) }
            Sound.THUD -> {
                tone(130, 42, 280, .5)
                noise(90, .5, 700)
            }
            Sound.NO -> {
                tone(150, 140, 120, .1, Wave.SQUARE)
                tone(120, 110, 200, .1, Wave.SQUARE, 150)
            }
            Sound.COIN -> {
                tone(1976, 1970, 80, .05, Wave.SQUARE)
                tone(2637, 2630, 350, .05, Wave.SQUARE, 70)
            }
            Sound.CLINK -> tone(2300, 2290, 100, .025, Wave.SQUARE)
            Sound.RIP -> noise(450, .6, 2400, true)
            Sound.WIN -> listOf(523, 659, 784, 1047, 1319).forEachIndexed { i, hz ->
                tone(hz, hz, 400, .1, Wave.TRIANGLE, i * 100)
            }
            else -> {
                val note = 520 + 110 * (sound.ordinal - Sound.HIT0.ordinal)
                tone(note, note + 4, 160, .1, Wave.TRIANGLE)
            }
        }

        return ByteBuffer.allocate(44 + end * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".encodeToByteArray())
            putInt(36 + end * 2)
            put("WAVEfmt ".encodeToByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(rate)
            putInt(rate * 2)
            putShort(2)
            putShort(16)
            put("data".encodeToByteArray())
            putInt(end * 2)
            repeat(end) { putShort((samples[it].coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        }.array()
    }
}
