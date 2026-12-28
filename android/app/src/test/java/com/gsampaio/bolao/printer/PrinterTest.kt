package com.gsampaio.bolao.printer

import com.gsampaio.bolao.model.Entry
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.sampleGames
import org.junit.Assert.*
import org.junit.Test
import java.nio.FloatBuffer
import kotlin.math.sqrt

class PrinterTest {
    private val draw = listOf(5, 19, 34, 42, 55, 60)
    private fun demo() = CheckSequence(draw, Lottery.entries(sampleGames().boloes, draw))

    @Test fun allGamesPrintBeforeSavingAndTheBestRevealsOneHitAtATime() {
        val story = demo()
        assertEquals(21, story.lines.size)
        assertEquals("Quina", story.tier)
        assertEquals(70, story.coins)
        assertTrue(story.total > PaperRoll.WINDOW)
        assertEquals(1, story.winners.size)
        assertEquals(0f, story.frame(CheckSequence.HEADER).fed, 0f)
        var fed = 0f
        for (ms in 0..story.finishedAt.toInt() + 50 step 7) {
            val now = story.frame(ms.toFloat())
            assertTrue(now.fed >= fed)
            assertTrue(now.fed <= story.total + CheckSequence.LEAD)
            assertTrue(now.lamps in 0..6)
            fed = now.fed
        }
        val final = story.lines.last()
        assertEquals(final.end, story.resultAt, 0f)
        assertEquals(1100f, final.feedAt - final.start, .01f)
        for (hit in 0..4) {
            val time = final.countAt(hit)
            assertEquals(hit, story.frame(time + 299).lamps)
            assertEquals(hit + 1, story.frame(time + 300).lamps)
            assertEquals(.5f, final.ring(hit, time + 150), .001f)
        }
        val fastForward = story.frame(story.resultAt + 800)
        assertEquals(story.total + CheckSequence.LEAD.toFloat(), fastForward.fed, 0f)
        assertEquals(story.verdict, story.frame(story.finishedAt).display)
        assertEquals("5 acertos", story.verdict.caption)
    }

    @Test fun zeroHitsAndEveryPrizeHaveAValidEndingWithOneGame() {
        for (hits in 0..6) {
            val game = Game((draw.take(hits) + listOf(1, 2, 3, 4, 6, 7).drop(hits)).sorted())
            val sequence = CheckSequence(draw, listOf(Entry("SÓ EU, JOGO 1", game, game.hits(draw))))
            val line = sequence.lines.single()
            assertEquals(line.start, line.feedAt, 0f)
            assertEquals(hits, sequence.frame(sequence.finishedAt).lamps)
            assertEquals(hits >= 4, sequence.coins > 0)
            assertEquals(Lottery.tier(hits) ?: "Sem prêmio", sequence.verdict.value)
            assertEquals(if (hits >= 4) 266 else 216, sequence.footerHeight)
        }
    }

    @Test fun thePaperClearsTheSlotAtEveryFeedLength() {
        val data = FloatBuffer.allocate((PaperMesh.SEGMENTS + 1) * 2 * STRIDE)
        for (fed in 1..1500 step 3) for (sway in listOf(-.18f, 0f, .18f)) {
            PaperMesh.write(data, fed.toFloat(), 0f, sway)
            assertEquals(data.capacity(), data.position())
            for (i in 0..PaperMesh.SEGMENTS) {
                val offset = i * 2 * STRIDE
                val y = data[offset + 1] + PrinterBody.mouth.y
                val z = data[offset + 2] + PrinterBody.mouth.z
                if (z < .15f) assertTrue("Roll intersects casing at $fed, $y, $z", y > PrinterBody.top(z))
                assertEquals(2.9f, data[offset + STRIDE] - data[offset], .0001f)
                assertTrue(data[offset + 3] in 0f..1f)
                if (i > 0) assertTrue(data[offset + 8] <= data[offset + 8 - 2 * STRIDE])
            }
        }
    }

    @Test fun casingAndCoinMeshesAreFiniteAndUseUnitNormals() {
        for (mesh in listOf(PrinterBody.shell, PrinterBody.cutter, PrinterBody.gaps, PrinterBody.lamp,
            PrinterBody.keycap, PrinterBody.coin)) {
            assertTrue(mesh.isNotEmpty())
            assertEquals(0, mesh.size % (STRIDE * 3))
            assertTrue(mesh.all { it.isFinite() })
            for (i in mesh.indices step STRIDE) {
                val (x, y, z) = V(mesh[i + 4], mesh[i + 5], mesh[i + 6])
                assertEquals(1f, sqrt(x * x + y * y + z * z), .001f)
            }
        }
    }
}
