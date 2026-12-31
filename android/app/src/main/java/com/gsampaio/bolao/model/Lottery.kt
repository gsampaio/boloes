package com.gsampaio.bolao.model

import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong
import kotlin.random.Random

private fun newId() = UUID.randomUUID().toString().uppercase()

data class Game(val numbers: List<Int>, val id: String = newId()) {
    init {
        require(numbers.size in Lottery.sizes && Lottery.isSelection(numbers))
    }

    fun hits(draw: List<Int>) = numbers.count { it in draw }
    val rows get() = (numbers.size + 7) / 8
}

data class Bolao(
    val name: String = "",
    val games: List<Game> = emptyList(),
    val created: Instant = Instant.now(),
    val id: String = newId(),
    val myShares: Int? = null,
    val totalShares: Int? = null,
) {
    val participation get() = Words.participation(myShares, totalShares)
    val receiptSummary get() = "BOLÃO COM ${Words.games(games.size).uppercase()}"

    val discardable get() = name.isBlank() && games.isEmpty() && myShares == null

    fun bestHits(draw: List<Int>?) = if (draw == null) 0 else games.maxOfOrNull { it.hits(draw) } ?: 0

    fun put(game: Game): Bolao {
        require(games.none { it.id != game.id && it.numbers == game.numbers })
        val index = games.indexOfFirst { it.id == game.id }
        return copy(games = if (index < 0) games + game else games.toMutableList().apply { set(index, game) })
    }

    fun closed(): Bolao? {
        val trimmed = name.trim()
        if (discardable) return null
        val title = trimmed.ifEmpty { "Bolão" }
        return if (title == name) this else copy(name = title)
    }
}

data class Contents(
    val boloes: List<Bolao> = emptyList(),
    val draw: List<Int>? = null,
    val payout: Payout? = draw?.let { Payout(it) },
) {
    fun checked(numbers: List<Int>?, latest: Payout? = null) = copy(
        draw = numbers, payout = numbers?.let { (payout ?: Payout(it)).updated(it, latest) },
    )

    fun saveShares(id: String, mine: Int?, total: Int?, manual: Long?): Contents {
        val next = payout?.copy(manual = if (manual == null) payout.manual - id else payout.manual + (id to manual))
        return copy(payout = next).replace(id) { it.copy(myShares = mine, totalShares = total) }
    }

    init {
        require(draw == null || (draw.size == Lottery.drawSize && Lottery.isSelection(draw)))
    }

    operator fun get(id: String?) = boloes.firstOrNull { it.id == id }
    val hasGames get() = boloes.any { it.games.isNotEmpty() }

    fun replace(id: String, change: (Bolao) -> Bolao?) =
        copy(boloes = boloes.mapNotNull { if (it.id == id) change(it) else it })

    // A cold launch should look the same as backing out of the current receipt.
    fun forStorage() = copy(boloes = boloes.mapNotNull(Bolao::closed))
}

data class Entry(val title: String, val game: Game, val hits: Int)

object Lottery {
    val sizes = 6..20
    const val drawSize = 6
    const val simpleBet = 6L

    fun isSelection(numbers: List<Int>) = numbers.all { it in 1..60 } &&
        numbers.zipWithNext().all { (a, b) -> a < b }

    fun combinations(n: Int, k: Int): Long {
        if (k !in 0..n) return 0
        var count = 1L
        repeat(minOf(k, n - k)) { count = count * (n - it) / (it + 1) }
        return count
    }

    fun cost(games: List<Game>) = games.sumOf { combinations(it.numbers.size, drawSize) * simpleBet }

    fun odds(size: Int): Long {
        require(size in sizes)
        return (combinations(60, drawSize).toDouble() / combinations(size, drawSize)).roundToLong()
    }

    fun randomGame(size: Int, random: Random = Random.Default): List<Int> {
        require(size in sizes)
        return (1..60).shuffled(random).take(size).sorted()
    }

    fun tier(hits: Int) = when (hits) {
        4 -> "Quadra"
        5 -> "Quina"
        6 -> "Sena"
        else -> null
    }

    // Each winning subset uses exactly 'tier' hits and 6 - tier misses.
    fun prizes(hits: Int, size: Int) = (6 downTo 4).mapNotNull { tier ->
        val count = combinations(hits, tier) * combinations(size - hits, drawSize - tier)
        if (count == 0L) null else tier to count
    }

    // sortedBy is stable, so ties retain their order on the original receipts.
    fun entries(boloes: List<Bolao>, draw: List<Int>) = boloes.flatMap { bolao ->
        bolao.games.mapIndexed { index, game ->
            Entry("${bolao.name.uppercase()}, JOGO ${index + 1}", game, game.hits(draw))
        }
    }.sortedBy { it.hits }
}

object Words {
    val locale: Locale = Locale.forLanguageTag("pt-BR")
    private val day = DateTimeFormatter.ofPattern("dd/MM/yyyy", locale)
    private val hour = DateTimeFormatter.ofPattern("HH:mm", locale)

    fun shareCount(text: String): Int? =
        if (text.all { it in '0'..'9' }) text.toIntOrNull()?.takeIf { it > 0 } else null

    fun day(instant: Instant): String = day.format(instant.atZone(ZoneId.systemDefault()))
    fun hour(instant: Instant): String = hour.format(instant.atZone(ZoneId.systemDefault()))
    fun money(reais: Long): String = NumberFormat.getCurrencyInstance(locale).format(reais)
    fun integer(n: Long): String = NumberFormat.getIntegerInstance(locale).format(n)
    fun participation(mine: Int?, total: Int?): String? {
        if (mine == null || total == null || mine <= 0 || mine > total) return null
        if (mine == total) return "100%"
        val points = ((mine * 10_000L + total / 2) / total).toInt()
        if (points == 0) return "<0,01%"
        if (points == 10_000) return ">99,99%"
        val fraction = two(points % 100).trimEnd('0')
        return if (fraction.isEmpty()) "${points / 100}%" else "${points / 100},$fraction%"
    }

    fun two(n: Int) = if (n < 10) "0$n" else n.toString()
    fun games(n: Int) = if (n == 1) "1 jogo" else "$n jogos"
    fun hits(n: Int) = if (n == 1) "1 acerto" else "$n acertos"

    fun prizes(hits: Int, size: Int) = Lottery.prizes(hits, size).joinToString(" + ") { (tier, count) ->
        val name = requireNotNull(Lottery.tier(tier)).uppercase()
        if (count == 1L) "1 $name" else "$count ${name}S"
    }
}
