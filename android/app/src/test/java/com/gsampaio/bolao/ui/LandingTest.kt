package com.gsampaio.bolao.ui

import com.gsampaio.bolao.model.Game
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LandingTest {
    @Test fun theReceiptKeepsEveryNumberThroughTheRebound() = runBlocking {
        val flight = Landing(Game((1..20).toList()), emptyMap())
        for (ms in 0..flight.duration) {
            flight.clock.snapTo(ms.toFloat())
            for (i in flight.game.numbers.indices) {
                val age = ms - flight.arrival(i)
                val printed = flight.squash(i)
                assertEquals(age >= 0, printed != null)
                assertEquals(age in -760 until 0, flight.progress(i) in 0f..<1f)
                if (age == 0) assertEquals(.3f, requireNotNull(printed), .001f)
                if (age == 120) assertTrue(requireNotNull(printed) < 0f)
                if (age >= 300) assertEquals(0f, requireNotNull(printed), 0f)
            }
        }
    }
}
