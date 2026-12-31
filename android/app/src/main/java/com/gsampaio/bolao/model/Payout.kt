package com.gsampaio.bolao.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat

/** All amounts are in centavos. The three rates correspond to 4, 5 and 6 hits. */
data class Payout(
    val numbers: List<Int>,
    val contest: Int? = null,
    val date: String? = null,
    val rates: List<Long> = listOf(0L, 0L, 0L),
    val manual: Map<String, Long> = emptyMap(),
) {
    fun updated(draw: List<Int>, latest: Payout?): Payout {
        val previous = if (numbers == draw) this else Payout(draw)
        if (latest == null || latest.numbers != draw) return previous
        if (previous.contest != null && previous.contest != latest.contest) return latest
        if (latest.rates.all { it == 0L } && previous.rates.any { it > 0 }) return previous
        return latest.copy(manual = previous.manual)
    }

    fun automatic(pool: Bolao): Long? {
        if (contest == null || rates.size != 3) return null
        var total = 0L
        for (game in pool.games) {
            for ((hits, count) in Lottery.prizes(game.hits(numbers), game.numbers.size)) {
                val rate = rates[hits - 4]
                if (rate <= 0 || rate > (Long.MAX_VALUE - total) / count) return null
                total += rate * count
            }
        }
        return total.takeIf { it > 0 }
    }

    fun source(pool: Bolao) = when {
        pool.id in manual -> "Valor informado"
        contest != null && date != null -> "Concurso $contest · $date"
        else -> "Conferência manual"
    }

    fun receipt(pool: Bolao): String? {
        val amount = manual[pool.id] ?: automatic(pool)
            ?: return if (pool.bestHits(numbers) >= 4) "RATEIO INDISPONÍVEL" else null
        return money(part(amount, pool.myShares, pool.totalShares) ?: amount)
    }

    companion object {
        fun part(cents: Long, mine: Int?, total: Int?): Long? {
            if (cents < 0 || mine == null || total == null || mine !in 1..total) return null
            return (BigDecimal.valueOf(cents) * mine.toBigDecimal())
                .divide(total.toBigDecimal(), 0, RoundingMode.HALF_UP).longValueExact()
        }

        fun money(cents: Long): String =
            NumberFormat.getCurrencyInstance(Words.locale).format(BigDecimal.valueOf(cents, 2))

        private val amount = Regex("""(?:[0-9]+(?:[.,][0-9]{1,2})?|[0-9]{1,3}(?:\.[0-9]{3})+(?:,[0-9]{1,2})?)""")
        fun readMoney(input: String): Long? {
            val text = input.trim().removePrefix("R$").trim()
            if (!amount.matches(text)) return null
            val normalized = if (',' in text || text.substringAfterLast('.').length == 3)
                text.replace(".", "").replace(',', '.') else text
            return runCatching { normalized.toBigDecimal().movePointRight(2).longValueExact() }.getOrNull()
        }
    }
}
