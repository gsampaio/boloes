package com.gsampaio.bolao.model

/** Only a fully validated list can be added. Blank lines still count for error messages. */
data class GameBatch(val games: List<List<Int>> = emptyList(), val error: String? = null) {
    companion object {
        private val separators = Regex("""[\s\p{Zs}‐‑–—-]+""")

        fun parse(text: String, existing: List<Game>): GameBatch {
            val taken = existing.mapTo(mutableSetOf()) { it.numbers }
            val seen = mutableSetOf<List<Int>>()
            val games = mutableListOf<List<Int>>()
            for ((index, raw) in text.lineSequence().withIndex()) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                val parts = line.split(separators).filter { it.isNotEmpty() }
                val numbers = parts.mapNotNull { part ->
                    if (part.all { it in '0'..'9' }) part.toIntOrNull() else null
                }.sorted()
                val message = when {
                    line.first() !in '0'..'9' || numbers.size != parts.size ->
                        "Separe os números com espaços ou hífens."
                    numbers.any { it !in 1..60 } -> "Use números de 1 a 60."
                    numbers.distinct().size != numbers.size -> "Há números repetidos no jogo."
                    numbers.size !in Lottery.sizes ->
                        "Informe de ${Lottery.sizes.first} a ${Lottery.sizes.last} números."
                    numbers in taken -> "Esse jogo já está no bolão."
                    !seen.add(numbers) -> "Jogo repetido na lista."
                    else -> null
                }
                if (message != null) return GameBatch(error = "Linha ${index + 1} · $message")
                games.add(numbers)
            }
            return GameBatch(games)
        }
    }
}
