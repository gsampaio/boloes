package com.gsampaio.bolao.printer

import com.gsampaio.bolao.model.Entry
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.Words
import kotlin.math.floor

internal fun fraction(t: Float, start: Float, length: Float) = ((t - start) / length).coerceIn(0f, 1f)
internal fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
internal fun easeIn(k: Float) = k * k
internal fun easeOut(k: Float) = 1 - (1 - k) * (1 - k) * (1 - k)
internal fun easeBoth(k: Float) = if (k < .5f) 2 * k * k else 1 - 2 * (1 - k) * (1 - k)

/**
 * Positions in paper points, times in milliseconds. The timeline is seekable:
 * Pular and a GL context rebuild can reach the same frame without replaying
 * sound, haptics or every intervening texture upload.
 */
internal class CheckSequence(val draw: List<Int>, val entries: List<Entry>) {
    companion object {
        const val READ = 900f
        const val ARRIVE = 1250f
        const val LOWER = 1870f
        const val INTAKE = 2390f
        const val HEADER = 3210f
        const val GAMES = HEADER + 900f
        const val LEAD = 32
        const val HEAD_HEIGHT = 172
    }

    data class Display(val caption: String = "", val value: String = "", val progress: Float? = null)
    data class Frame(
        val time: Float,
        val fed: Float,
        val display: Display,
        val lamps: Int = 0,
        val line: Line? = null,
    )

    inner class Line(val index: Int, val top: Int, val start: Float) {
        val entry = entries[index]
        val last = index == entries.lastIndex
        val height = 45 + 33 * entry.game.rows
        val matches = entry.game.numbers.indices.filter { entry.game.numbers[it] in draw }
        private val late = entries.lastIndex - index < 3
        val feedAt = start + if (last && index != 0) 1100 else 0
        val feedEnd = feedAt + if (late) 380f else (3800f / entries.size).coerceIn(90f, 200f)
        val end = when {
            last -> countAt(matches.size)
            late -> feedEnd + 620
            else -> feedEnd + minOf(150f, 2600f / entries.size)
        }
        private val title = if (last && index > 0) "Último jogo" else "Conferindo"
        private val screen = Display(title, "${index + 1} de ${entries.size}", (index + 1f) / entries.size)

        fun countAt(hit: Int) = feedEnd + hit * 720 + 55 * hit * (hit - 1)

        fun ring(index: Int, time: Float): Float = when {
            time >= end -> 1f
            last -> fraction(time, countAt(index), 300f)
            else -> fraction(time, feedEnd, 200f + 60 * index)
        }

        fun frame(time: Float): Frame {
            val fed = advance(top + LEAD, height, fraction(time, feedAt, feedEnd - feedAt))
            val lamps = when {
                last -> matches.indices.count { time >= countAt(it) + 300 }
                time >= feedEnd -> entry.hits
                index == 0 -> 0
                else -> entries[index - 1].hits
            }
            val status = if (last && lamps > 0) Display("Último jogo", Words.hits(lamps), 1f) else screen
            return Frame(time, fed, status, lamps, this)
        }
    }

    val best = entries.lastOrNull()?.hits ?: 0
    val tier = Lottery.tier(best)
    val winners = entries.asReversed().filter { it.hits >= 4 }
    val coins = when (best) { 6 -> 150; 5 -> 70; 4 -> 34; else -> 0 }
    val lines: List<Line>
    val footerTop: Int
    val footerHeight = 216 + winners.size * 50
    val total: Int
    val resultAt: Float
    val stampAt: Float
    val finishedAt: Float
    val verdict = if (tier == null) Display("Resultado", "Sem prêmio") else Display(Words.hits(best), tier)

    init {
        var y = HEAD_HEIGHT
        var time = GAMES
        lines = entries.indices.map { index ->
            Line(index, y, time).also {
                y += it.height
                time = it.end
            }
        }
        footerTop = y
        total = footerTop + footerHeight
        resultAt = time
        stampAt = resultAt + 1100
        finishedAt = stampAt + 390
    }

    private fun advance(top: Int, height: Int, fraction: Float): Float {
        val steps = maxOf(2, height / 11)
        return top + height * floor(fraction * steps) / steps
    }

    private val reading = Display("Resultado", "Lendo")
    private val checking = Display("Conferindo", Words.games(entries.size), 0f)
    private val finalLine = if (best > 0) Display("Último jogo", Words.hits(best), 1f)
        else Display("Último jogo", "${entries.size} de ${entries.size}", 1f)

    fun frame(time: Float): Frame = when {
        time < READ -> Frame(time, 0f, Display())
        time < HEADER -> Frame(time, 0f, reading)
        time < GAMES -> Frame(time, advance(0, HEAD_HEIGHT + LEAD, fraction(time, HEADER, 900f)), checking)
        time < resultAt -> {
            var lo = 0
            var hi = lines.lastIndex
            while (lo < hi) {
                val mid = (lo + hi) / 2
                if (time < lines[mid].end) hi = mid else lo = mid + 1
            }
            lines[lo].frame(time)
        }
        time < finishedAt -> Frame(time, advance(footerTop + LEAD, footerHeight, fraction(time, resultAt, 800f)), finalLine, best)
        else -> Frame(time, (total + LEAD).toFloat(), verdict, best)
    }
}
