package com.gsampaio.bolao.model

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The most recent Mega-Sena result, as published by Caixa. The date is already written as dd/MM/yyyy. */
data class LatestDraw(val contest: Int, val date: String, val numbers: List<Int>, val payout: Payout? = null) {
    init {
        require(numbers.size == Lottery.drawSize && Lottery.isSelection(numbers))
    }

    val checkedPayout get() = payout ?: Payout(numbers, contest, date)

    companion object {
        private const val ADDRESS = "https://servicebus2.caixa.gov.br/portaldeloterias/api/megasena"

        fun decode(text: String): LatestDraw {
            val root = JSONObject(text)
            // The numbers come as text: "05", "19"…
            val numbers = root.getJSONArray("listaDezenas").let { list -> List(list.length()) { list.getString(it).toInt() } }
            val draw = numbers.sorted()
            val contest = root.getInt("numero")
            val date = root.getString("dataApuracao")
            val payout = root.optJSONArray("listaRateioPremio")?.let { list ->
                val rates = MutableList(3) { 0L }
                for (index in 0 until list.length()) {
                    val row = list.optJSONObject(index) ?: continue
                    val tier = row.optInt("faixa")
                    if (tier !in 1..3) continue
                    val cents = runCatching {
                        row.get("valorPremio").toString().toBigDecimal().movePointRight(2).longValueExact()
                    }.getOrNull() ?: continue
                    if (cents > 0) rates[3 - tier] = cents
                }
                Payout(draw, contest, date, rates)
            }
            return LatestDraw(contest, date, draw, payout)
        }

        /** Blocks, so call it away from the main thread. */
        fun fetch(): LatestDraw {
            val connection = URL(ADDRESS).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                return decode(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        }
    }
}

sealed interface Latest {
    data object Loading : Latest
    data object Failed : Latest
    data class Ready(val draw: LatestDraw) : Latest
}
