package com.gsampaio.bolao

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class SynthTest {
    @Test fun allEffectsContainAudibleMonoPcmForTheOriginalCueLength() {
        for (sound in Sound.entries) {
            val durationMs = when (sound) {
                Sound.KEY -> 50
                Sound.PRESS -> 70
                Sound.PEN -> 250
                Sound.TICK -> 45
                Sound.FEED -> 500
                Sound.THUD -> 280
                Sound.NO -> 350
                Sound.COIN -> 420
                Sound.CLINK -> 100
                Sound.RIP -> 450
                Sound.WIN -> 800
                else -> 160
            }
            val wav = Synth.wav(sound)
            val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("RIFF", wav.decodeToString(0, 4))
            assertEquals("WAVEfmt ", wav.decodeToString(8, 16))
            assertEquals(1, header.getShort(20).toInt())
            assertEquals(1, header.getShort(22).toInt())
            assertEquals(44100, header.getInt(24))
            assertEquals(16, header.getShort(34).toInt())
            assertEquals("data", wav.decodeToString(36, 40))
            assertEquals(wav.size - 44, header.getInt(40))
            header.position(44)
            val pcm = header.asShortBuffer()
            assertTrue(sound.name, abs(pcm.remaining() - durationMs * 44100 / 1000) <= 1)
            var energy = 0.0
            while (pcm.hasRemaining()) {
                val value = pcm.get() / 32768.0
                energy += value * value
            }
            assertTrue("Silent effect: $sound", energy / pcm.capacity() > .00001)
        }
    }
}
