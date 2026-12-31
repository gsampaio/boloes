package com.gsampaio.bolao

import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.GameBatch
import org.junit.Assert.*
import org.junit.Test

class GameBatchTest {
    @Test fun acceptsMixedSeparatorsAndKeepsLineOrder() {
        val batch = GameBatch.parse(" 60  05 4 3 2 01\r\n \t\r\n07-08-09-10-11-12\n20 - 19 18–17\t16-15 14\n", emptyList())
        assertNull(batch.error)
        assertEquals(listOf(listOf(1, 2, 3, 4, 5, 60), (7..12).toList(), (14..20).toList()), batch.games)
        assertEquals(GameBatch(), GameBatch.parse(" \n\t", emptyList()))
        val max = (1..20).toList()
        assertEquals(listOf(max), GameBatch.parse(max.joinToString("-"), emptyList()).games)
    }

    @Test fun invalidLineRejectsTheWholeBatchAndIncludesItsLineNumber() {
        val existing = listOf(Game(listOf(1, 2, 3, 4, 5, 60)))
        for (line in listOf(
            "1 2 3 4 5", (1..21).joinToString("-"), "0 1 2 3 4 5", "1 2 3 4 5 61",
            "-1 2 3 4 5 6", "1 2 3 4 5 05", "1 2 3 4 5 6 x", "1 2 3 4 5 +6",
            "1 2 3 4 5 6 99999999999999", "60 05 04 03 02 01", "12-11-10-09-08-07",
        )) {
            val result = GameBatch.parse("7 8 9 10 11 12\n\n$line", existing)
            assertTrue(line, result.games.isEmpty())
            assertTrue(line, result.error?.startsWith("Linha 3 ") == true)
        }
    }
}
