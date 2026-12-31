package com.gsampaio.bolao

import com.gsampaio.bolao.model.Bolao
import com.gsampaio.bolao.model.Contents
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.LatestDraw
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.StoreJson
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.model.sampleGames
import org.json.JSONException
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import kotlin.random.Random

class LotteryTest {
    private val draw = (1..6).toList()

    @Test fun participationDistinguishesMissingAndFullOwnership() {
        assertNull(Bolao().participation)
        assertNull(Words.participation(2, 1))
        assertEquals("12,5%", Words.participation(1, 8))
        assertEquals("33,33%", Words.participation(1, 3))
        assertEquals("3,13%", Words.participation(1, 32))
        assertEquals("<0,01%", Words.participation(1, 100_000))
        assertEquals(">99,99%", Words.participation(99_999, 100_000))
        assertEquals("100%", Words.participation(10, 10))
    }

    @Test fun oddsAndPriceMatchThePrintedGames() {
        assertEquals(50_063_860L, Lottery.odds(6))
        assertEquals(7_151_980L, Lottery.odds(7))
        assertEquals(1292L, Lottery.odds(20))
        assertEquals(232_560L, Lottery.cost(listOf(Game((1..20).toList()))))
        assertEquals("7.151.980", Words.integer(Lottery.odds(7)))
        assertEquals(0L, Lottery.combinations(4, 5))
        assertEquals(0L, Lottery.combinations(8, -1))
        assertEquals(1L, Lottery.combinations(0, 0))
    }

    @Test fun prizeBreakdownCountsAllWinningSubsets() {
        assertEquals("1 SENA + 6 QUINAS", Words.prizes(6, 7))
        assertEquals("1 SENA + 84 QUINAS + 1365 QUADRAS", Words.prizes(6, 20))
        assertEquals("3 QUINAS + 15 QUADRAS", Words.prizes(5, 8))
        assertEquals("1 QUADRA", Words.prizes(4, 6))
        assertEquals("", Words.prizes(3, 20))
        // Independent enumeration of all six-number subsets up to 12 picks.
        for (size in 6..12) for (hits in 0..6) {
            val subsets = (0 until (1 shl size)).filter { it.countOneBits() == 6 }
            val counts = subsets.map { (it and ((1 shl hits) - 1)).countOneBits() }
            val expected = counts.filter { it > 3 }.groupingBy { it }.eachCount().mapValues { it.value.toLong() }
            assertEquals(expected, Lottery.prizes(hits, size).toMap())
        }
    }

    @Test fun quickPickIsAlwaysDistinctSortedAndInRange() {
        val random = Random(42)
        for (n in 6..20) repeat(100) {
            val game = Lottery.randomGame(n, random)
            assertEquals(n, game.size)
            assertEquals(game.sorted().distinct(), game)
            assertTrue(game.all { it in 1..60 })
        }
        listOf(draw.drop(1), draw.reversed(), draw + 6, draw + 61, (1..21).toList()).forEach {
            assertThrows(IllegalArgumentException::class.java) { Game(it) }
        }
    }

    @Test fun editKeepsIdAndPositionAndCannotDuplicateAnotherGame() {
        val first = Game(draw)
        val second = Game((2..7).toList())
        val pool = Bolao("Gente").put(first).put(second)
        val changed = pool.put(first.copy(numbers = (6..11).toList()))
        assertEquals(listOf(first.id, second.id), changed.games.map { it.id })
        assertThrows(IllegalArgumentException::class.java) { pool.put(Game(draw)) }
        assertThrows(IllegalArgumentException::class.java) { pool.put(second.copy(numbers = draw)) }
        assertNull(Bolao("  ").closed())
        assertEquals("Bolão", pool.copy(name = " ").closed()?.name)
        assertEquals("TURMA", Bolao(" TURMA ").closed()?.name)
    }

    @Test fun demoMatchesIOSAndCheckOrdersTiesStably() {
        val contents = sampleGames()
        val amigos = contents.boloes.last()
        assertEquals(listOf(4, 21, 25, 26, 37, 52), amigos.games.first().numbers)
        assertEquals(258L, Lottery.cost(amigos.games))
        val entries = Lottery.entries(contents.boloes, listOf(5, 19, 34, 42, 55, 60))
        assertEquals(21, entries.size)
        assertEquals(entries.map { it.hits }.sorted(), entries.map { it.hits })
        assertEquals("AMIGOS, JOGO 7", entries.last().title)
        assertEquals(5, entries.last().hits)
        for (h in 0..6) {
            assertEquals(contents.boloes.flatMap { it.games }.filter { it.hits(listOf(5, 19, 34, 42, 55, 60)) == h },
                entries.filter { it.hits == h }.map { it.game })
        }
    }

    @Test fun readsAndWritesTheSwiftCodableFormat() {
        val source = """{"boloes":[{"id":"31BBD8FA-8866-4807-9BC7-0515881BDDD0",
            "name":"AÇÃO","created":0.5,"games":[{"id":"499A7CAA-6840-4BAE-9597-409358024D19",
            "numbers":[1,2,3,4,5,6]}]}],"draw":[1,2,3,4,5,6]}"""
        val actual = StoreJson.decode(source)
        assertEquals(Instant.parse("2001-01-01T00:00:00.500Z"), actual.boloes.single().created)
        assertEquals(6, actual.boloes.single().bestHits(actual.draw))
        assertEquals(actual, StoreJson.decode(StoreJson.encode(actual)))
        assertEquals(Contents(), StoreJson.decode("""{"boloes":[]}"""))
        assertThrows(IllegalArgumentException::class.java) { StoreJson.decode(source.replace("5,6", "5,5")) }
        assertThrows(IllegalArgumentException::class.java) { StoreJson.decode(source.replace("5,6", "5,5.5")) }
    }

    @Test fun optionalSharesRoundTripAndNeverDiscardGames() {
        for (text in listOf("", "0", "1.2", "-1", "+2", "2147483648", "2a")) assertNull(Words.shareCount(text))
        assertEquals(2, Words.shareCount("002"))
        val pool = Bolao("Sorte", listOf(Game(draw)), Instant.EPOCH, myShares = 1)
        assertEquals("BOLÃO COM 1 JOGO", pool.receiptSummary)
        assertNull(pool.participation)
        val contents = Contents(listOf(pool), draw)
        val json = StoreJson.encode(contents)
        assertEquals(contents, StoreJson.decode(json))
        val old = contents.copy(boloes = listOf(pool.copy(myShares = null)))
        assertFalse(StoreJson.encode(old).contains("myShares"))
        for (value in listOf("0", "-1", "1.25", "2147483648", "true", "null", "\"bad\"")) {
            assertEquals(old, StoreJson.decode(json.replace("\"myShares\":1", "\"myShares\":$value")))
        }
        val draft = Bolao(myShares = 2)
        assertEquals(draft.copy(name = "Bolão"), draft.closed())
    }

    @Test fun readsTheLatestDrawAndRefusesAnythingElse() {
        // Trimmed from the real answer for contest 3099.
        val source = """{"acumulado":false,"dataApuracao":"15/12/2026","id":null,
            "dezenasSorteadasOrdemSorteio":["28","33","43","57","51","30"],
            "listaDezenas":["28","30","33","43","51","57"],"listaDezenasSegundoSorteio":null,
            "numero":3099,"tipoJogo":"MEGA_SENA","ultimoConcurso":true}"""
        assertEquals(LatestDraw(3099, "15/12/2026", listOf(28, 30, 33, 43, 51, 57)), LatestDraw.decode(source))
        assertEquals(listOf(5, 28, 33, 43, 51, 57), LatestDraw.decode(source.replace("\"30\",\"33", "\"05\",\"33")).numbers)
        // A contest that hasn't been drawn answers with an error instead.
        assertThrows(JSONException::class.java) { LatestDraw.decode("""{"exceptionMessage":"","message":""}""") }
        assertThrows(IllegalArgumentException::class.java) { LatestDraw.decode(source.replace(",\"57\"]", "]")) }
        assertThrows(IllegalArgumentException::class.java) { LatestDraw.decode(source.replace(",\"57\"]", ",\"61\"]")) }
        assertThrows(IllegalArgumentException::class.java) { LatestDraw.decode(source.replace(",\"57\"]", ",\"51\"]")) }
    }

    @Test fun aColdStartDropsOnlyUnnamedEmptyDrafts() {
        val withGames = Bolao("  ", listOf(Game(draw)))
        val names = Contents(listOf(Bolao(), Bolao("  "), Bolao(" TURMA  "), withGames), draw)
        val saved = names.forStorage()
        assertEquals(listOf("TURMA", "Bolão"), saved.boloes.map { it.name })
        assertEquals(withGames.id, saved.boloes.last().id)
        assertEquals(withGames.games, saved.boloes.last().games)
        assertEquals(draw, saved.draw)
        assertEquals(saved, saved.forStorage())
    }
}
