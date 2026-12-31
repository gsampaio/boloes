package com.gsampaio.bolao

import com.gsampaio.bolao.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class PayoutTest {
    private val latest = LatestDraw.decode("""{"numero":99,"dataApuracao":"10/10/2026",
        "listaDezenas":["01","02","03","04","05","06"],"listaRateioPremio":[
        {"faixa":3,"valorPremio":795.2},{"faixa":1,"valorPremio":10000.01},{"faixa":2,"valorPremio":1000}]}""")
    private val pool = Bolao("Time", listOf(Game(listOf(1,2,3,4,8,9))), Instant.EPOCH, myShares = 2, totalShares = 10)

    @Test fun exactPrizeIncludesMultipleWinsAndRequiresEveryWinningRate() {
        val rates = requireNotNull(latest.payout)
        assertEquals(listOf(79520L, 100000L, 1000001L), rates.rates)
        assertEquals("BOLÃO COM 1 JOGO", pool.receiptSummary)
        assertEquals("20%", pool.participation)
        assertEquals(Payout.money(79520), rates.receipt(pool.copy(totalShares = null)))
        assertEquals(Payout.money(15904), rates.receipt(pool))
        val multiple = pool.put(Game((1..7).toList()))
        assertEquals(1679521L, rates.automatic(multiple))
        assertNull(rates.copy(rates = listOf(79520, 0, 1000001)).automatic(multiple))
    }

    @Test fun manualOverridesStayWithThePoolAndDraw() {
        val data = Contents(listOf(pool)).checked(latest.numbers, latest.payout).saveShares(pool.id, 2, 10, 20000)
        assertEquals(Payout.money(4000), data.payout?.receipt(pool))
        assertEquals(Payout.money(15904), data.payout?.receipt(pool.copy(id = "other")))
        assertEquals(data, StoreJson.decode(StoreJson.encode(data)))
        assertEquals(data, data.checked(latest.numbers, latest.payout))
        val other = (2..7).toList()
        assertEquals(Payout(other), data.checked(other, latest.payout).payout)
        assertNull(data.checked(null).payout)
        assertEquals(latest.payout, data.saveShares(pool.id, 2, 10, null).payout)
    }

    @Test fun amountsAreParsedAndRoundedOnce() {
        assertEquals(1L, Payout.part(1, 1, 2))
        assertEquals(3333L, Payout.part(10000, 1, 3))
        assertEquals(6667L, Payout.part(10000, 2, 3))
        assertEquals(Long.MAX_VALUE, Payout.part(Long.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(Payout.part(100, 11, 10))
        listOf("R$ 1.234,50", "1234,5", "1234.50").forEach { assertEquals(123450L, Payout.readMoney(it)) }
        listOf("-1", "2,345", "abc", "2.23,54", "").forEach { assertNull(Payout.readMoney(it)) }
    }
}
