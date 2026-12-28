package com.gsampaio.bolao.printer

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Entry
import com.gsampaio.bolao.model.Game
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrinterAudioTest {
    private val draw = (1..6).toList()
    private val win = Entry("SORTE, JOGO 1", Game(draw), 6)
    private val sounds = mutableListOf<Sound>()

    private fun scene(entries: List<Entry>, still: Boolean, playback: Playback = Playback()) =
        PrinterScene(CheckSequence(draw, entries), still, playback,
            play = { sound, _ -> sounds.add(sound) }, result = {}, closed = {})

    @Test fun slowFramesPlayEveryMatchExactlyOnce() {
        val games = List(80) { Entry("GRUPO $it", Game(listOf(1, 7, 8, 9, 10, 11)), 1) }
        val printer = scene(games + win, still = false)
        // At 150 ms per frame, a frame can cross multiple game boundaries.
        repeat(200) { printer.update(.15f, 1080, 2400, 0) }
        assertTrue(printer.finished)
        assertEquals(games.size, sounds.count { it == Sound.HIT0 })
        assertEquals((1..6).map(Sound::hit), sounds.filter { it in Sound.HIT1..Sound.HIT7 })
        assertEquals(1, sounds.count { it == Sound.WIN })
    }

    @Test fun skippingTheRollDoesNotPlayTheSkippedMatches() {
        val printer = scene(listOf(win), still = false)
        printer.keyPressed()
        repeat(10) { printer.update(.1f, 1080, 2400, 0) }
        assertTrue(printer.finished)
        assertEquals(listOf(Sound.PRESS, Sound.THUD, Sound.WIN), sounds.take(3))
        assertFalse(sounds.any { it == Sound.TICK || it == Sound.PEN || it in Sound.HIT0..Sound.HIT7 })
    }

    @Test fun reducedMotionPlaysTheResultOnceAndStillTearsTheReceipt() {
        val playback = Playback()
        val printer = scene(listOf(win), still = true, playback)
        printer.update(.016f, 1080, 2400, 0)
        assertEquals(listOf(Sound.WIN), sounds)
        val restored = scene(listOf(win), still = true, playback)
        restored.update(.016f, 2400, 1080, 0)
        assertEquals(listOf(Sound.WIN), sounds)
        restored.keyPressed()
        restored.update(.016f, 2400, 1080, 0)
        assertEquals(listOf(Sound.WIN, Sound.PRESS, Sound.RIP), sounds)
    }
}
