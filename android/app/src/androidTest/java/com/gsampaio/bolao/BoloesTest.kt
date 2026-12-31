package com.gsampaio.bolao

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import androidx.activity.BackEventCompat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gsampaio.bolao.model.Contents
import com.gsampaio.bolao.model.JsonStore
import com.gsampaio.bolao.model.sampleGames
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class BoloesTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun demo(test: (ActivityScenario<MainActivity>) -> Unit) {
        val intent = Intent(context, MainActivity::class.java).putExtra("demo", true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            // The stack deliberately stays below the viewport for the first 175 ms.
            ui.waitUntil(6000) { ui.onNodeWithContentDescription("Amigos, 10 jogos").isDisplayed() }
            ui.waitForIdle()
            test(scenario)
        }
    }

    private fun waitFor(matcher: SemanticsMatcher, timeout: Long = 6000) {
        ui.waitUntil(timeout) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(description: String) {
        val node = ui.onNodeWithContentDescription(description)
        ui.waitUntil(6000) { node.isDisplayed() }
        node.performClick()
    }

    private fun mark(vararg picks: Int) = picks.forEach { tap(it.toString()) }

    private fun button(text: String) = ui.onNode(hasText(text) and hasClickAction())

    private fun landscape(activity: ActivityScenario<MainActivity>) {
        if (context.resources.configuration.smallestScreenWidthDp < 600) {
            activity.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            ui.waitUntil(6000) { context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        } else activity.recreate()
        ui.waitForIdle()
    }

    @Test fun createAndDiscardEmptyReceiptThenNameTearAndUndo() = demo { activity ->
        tap("Novo bolão")
        tap("Novo jogo")
        ui.onNode(hasSetTextAction()).assertIsFocused()
        tap("Voltar")
        ui.onAllNodes(hasContentDescription(", 0 jogos", substring = true)).assertCountEquals(0)
        tap("Novo bolão")
        ui.onNode(hasSetTextAction()).performTextReplacement("equipe do mês")
        ui.onNode(hasSetTextAction()).assertTextContains("EQUIPE DO MÊS")
        tap("Voltar")
        tap("EQUIPE DO MÊS, 0 jogos")
        tap("Mais opções")
        button("Renomear").performClick()
        ui.onNode(hasSetTextAction()).assertIsFocused().performTextReplacement("biscoito da sorte 2025X")
        ui.onNode(hasSetTextAction()).assertTextContains("BISCOITO DA SORTE 2025")
        tap("Mais opções")
        button("Rasgar bolão").performClick()
        waitFor(hasText("Desfazer"))
        ui.onNodeWithContentDescription("BISCOITO DA SORTE 2025, 0 jogos").assertDoesNotExist()
        activity.recreate()
        waitFor(hasText("Bolão rasgado"))
        button("Desfazer").performClick()
        ui.onNodeWithContentDescription("BISCOITO DA SORTE 2025, 0 jogos").assertExists()
    }

    @Test fun batchValidatesBeforeSavingAndUndoOnlyRemovesNewGames() = demo { activity ->
        tap("Eu e a Vó, 1 jogo")
        tap("Novo jogo")
        mark(4)
        button("Vários jogos").performClick()
        button("Guardar jogos").assertIsNotEnabled()
        button("Cancelar").performClick()
        ui.onNodeWithContentDescription("4").assertIsSelected()
        button("Vários jogos").performClick()
        val editor = ui.onNodeWithContentDescription("Jogos, um por linha")
        editor.performTextReplacement("1 2 3 4 5 6\n\n56-51-45-25-19-16-05-04-01")
        ui.onNodeWithText("Linha 3 · Esse jogo já está no bolão.").assertIsDisplayed()
        button("Guardar jogos").assertIsNotEnabled()
        editor.performTextReplacement("60 01 12 23 34 45\n05-14-22-38-41-60\n\n7 - 8 9-10 11 12")
        activity.recreate()
        waitFor(hasText("Guardar 3 jogos"))
        button("Guardar 3 jogos").assertIsDisplayed().performClick()
        waitFor(hasContentDescription("BOLÃO COM 4 JOGOS", substring = true))
        ui.onNodeWithContentDescription("1, 12, 23, 34, 45, 60").assertExists()
        ui.onNodeWithContentDescription("5, 14, 22, 38, 41, 60").assertExists()
        ui.onNodeWithContentDescription("7, 8, 9, 10, 11, 12").assertExists()
        ui.onNode(hasContentDescription("522,00", substring = true)).assertExists()
        button("Desfazer").performClick()
        ui.onNode(hasContentDescription("BOLÃO COM 1 JOGO,", substring = true)).assertExists()
        ui.onNodeWithContentDescription("1, 4, 5, 16, 19, 25, 45, 51, 56").assertExists()
    }

    @Test fun sharesAreOptionalAndBelongToOnePool() = demo { activity ->
        tap("Família, 4 jogos")
        ui.onNodeWithContentDescription("Minhas cotas").assertDoesNotExist()
        tap("Mais opções")
        button("Minhas cotas").performClick()
        val field = ui.onNode(hasSetTextAction() and hasText("Minhas cotas"))
        val total = ui.onNodeWithText("Total de cotas")
        field.performTextReplacement("0")
        button("Guardar").assertIsNotEnabled()
        field.performTextReplacement("002")
        total.performTextReplacement("1")
        button("Guardar").assertIsNotEnabled()
        total.performTextReplacement("10")
        ui.onNodeWithText("Prêmio total (R$)").performTextReplacement("795,20")
        ui.onNode(hasText("159,04", substring = true)).assertExists()
        activity.recreate()
        waitFor(hasText("Total de cotas"))
        button("Guardar").assertIsEnabled().performClick()
        ui.onNode(hasContentDescription("sua participação: 20%", substring = true)).assertExists()
        tap("Voltar")
        tap("Eu e a Vó, 1 jogo")
        ui.onNode(hasContentDescription("BOLÃO COM 1 JOGO", substring = true)).assertExists()
        tap("Voltar")
        tap("Família, 4 jogos, sua participação: 20%")
        tap("Mais opções")
        button("Minhas cotas").performClick()
        field.performTextReplacement("3")
        button("Cancelar").performClick()
        ui.onNode(hasContentDescription("sua participação: 20%", substring = true)).assertExists()
        ui.onNodeWithContentDescription("Minhas cotas").assertDoesNotExist()
        tap("Mais opções")
        button("Minhas cotas").performClick()
        button("Limpar cotas e valor informado").performScrollTo().performClick()
        button("Guardar").performClick()
        ui.onNode(hasContentDescription("sua participação", substring = true)).assertDoesNotExist()
        ui.onNode(hasContentDescription("BOLÃO COM 4 JOGOS", substring = true)).assertExists()
    }

    @Test fun editDuplicateGuardStrikeAndUndo() = demo {
        tap("Amigos, 10 jogos")
        tap("Novo jogo")
        button("Guardar").assertIsNotEnabled()
        mark(4, 21, 25, 26, 37, 52)
        button("Guardar").assertIsEnabled().performClick()
        ui.onNodeWithText("Esse jogo já está no bolão").assertExists()
        mark(25, 35)
        button("Guardar").performClick()
        val added = "4, 21, 26, 35, 37, 52"
        waitFor(hasContentDescription(added))
        tap(added)
        ui.onNodeWithText("Jogo 11").assertExists()
        button("Vários jogos").assertDoesNotExist()
        mark(11)
        button("Guardar").performClick()
        val edited = "4, 11, 21, 26, 35, 37, 52"
        waitFor(hasContentDescription(edited))
        ui.onNode(hasContentDescription("300,00", substring = true)).assertExists()
        ui.onNodeWithContentDescription(edited).performTouchInput { swipeLeft() }
        waitFor(hasText("Jogo riscado"))
        ui.onNodeWithContentDescription(edited).assertDoesNotExist()
        button("Desfazer").performClick()
        ui.onNodeWithContentDescription(edited).assertExists()
        tap("Voltar")
        ui.onNodeWithContentDescription("Amigos, 11 jogos").assertExists()
    }

    @Test fun slipSurvivesRecreationAndCanClearAQuickPick() = demo { activity ->
        tap("Família, 4 jogos")
        tap("Novo jogo")
        mark(1, 2, 3)
        activity.recreate()
        waitFor(hasText("Faltam 3"))
        ui.onNodeWithContentDescription("3").assertIsSelected()
        tap("Surpresinha com 20 números")
        waitFor(hasText("20 números, chance de 1 em 1.292"))
        button("Guardar").assertIsEnabled()
        tap("Anular jogo")
        waitFor(hasText("Guardar") and isNotEnabled())
        ui.onNodeWithContentDescription("Anular jogo").assertIsNotEnabled()
        tap("Voltar")
        ui.onNode(hasContentDescription("BOLÃO COM 4 JOGOS", substring = true)).assertExists()
    }

    @Test fun rotatingDuringQuickPickCompletesTheSameGameAndKeepsControlsReachable() = demo { activity ->
        tap("Firma, 6 jogos")
        tap("Novo jogo")
        ui.onNodeWithContentDescription("Surpresinha com 20 números").assertIsDisplayed()
        val numbers = isSelected() and !hasContentDescription("Surpresinha", substring = true)
        ui.mainClock.autoAdvance = false
        val before = try {
            tap("Surpresinha com 20 números")
            ui.mainClock.advanceTimeBy(620)
            val picked = ui.onAllNodes(numbers).fetchSemanticsNodes().map {
                it.config[SemanticsProperties.ContentDescription].single()
            }
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) assertTrue(picked.size in 2..19)
            landscape(activity)
            picked
        } finally {
            ui.mainClock.autoAdvance = true
        }
        waitFor(hasText("20 números, chance de 1 em 1.292"))
        ui.onAllNodes(numbers).assertCountEquals(20)
        before.forEach { ui.onNodeWithContentDescription(it).assertIsSelected() }
        ui.onNodeWithContentDescription("1").assertIsDisplayed()
        ui.onNodeWithContentDescription("60").assertIsDisplayed()
        ui.onNodeWithContentDescription("Surpresinha com 20 números").assertIsDisplayed()
        button("Guardar").assertIsDisplayed().performClick()
        waitFor(hasContentDescription("BOLÃO COM 7 JOGOS", substring = true))
    }

    @Test fun rotatingAfterGuardarReturnsToTheReceiptWithOneNewGame() = demo { activity ->
        tap("Família, 4 jogos")
        tap("Novo jogo")
        mark(1, 2, 3, 4, 5, 6)
        ui.mainClock.autoAdvance = false
        try {
            button("Guardar").performClick()
            ui.mainClock.advanceTimeBy(140)
            landscape(activity)
        } finally {
            ui.mainClock.autoAdvance = true
        }
        waitFor(hasContentDescription("BOLÃO COM 5 JOGOS", substring = true))
        ui.onNodeWithContentDescription("1, 2, 3, 4, 5, 6").assertExists()
        ui.onNodeWithText("Guardar").assertDoesNotExist()
        tap("Voltar")
        ui.onNodeWithContentDescription("Família, 5 jogos").assertExists()
    }

    @Test fun cancellingBackKeepsTheSlipAndShortSwipesKeepTheGame() = demo { activity ->
        fun back(edge: Int, cancel: Boolean) {
            activity.onActivity {
                it.onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, edge))
            }
            ui.waitForIdle()
            activity.onActivity {
                it.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(160f, 0f, .42f, edge))
            }
            ui.waitForIdle()
            activity.onActivity {
                if (cancel) it.onBackPressedDispatcher.dispatchOnBackCancelled()
                else it.onBackPressedDispatcher.onBackPressed()
            }
            ui.waitForIdle()
        }
        tap("Família, 4 jogos")
        val first = ui.onNodeWithContentDescription("2, 24, 39, 51, 53, 57")
        first.performTouchInput { swipe(center, center + Offset(width * .2f, 0f), 160) }
        first.assertIsDisplayed().performClick()
        tap("1")
        back(BackEventCompat.EDGE_RIGHT, cancel = true)
        ui.onNodeWithContentDescription("1").assertIsSelected().assertIsDisplayed()
        back(BackEventCompat.EDGE_LEFT, cancel = false)
        first.assertIsDisplayed()
        back(BackEventCompat.EDGE_LEFT, cancel = true)
        first.assertIsDisplayed()
        back(BackEventCompat.EDGE_RIGHT, cancel = false)
        ui.onNodeWithContentDescription("Família, 4 jogos").assertIsDisplayed()
    }

    @Test fun printerSkipsToSenaAndKeepsOnlyCompletedDraws() = demo {
        button("Conferir").performClick()
        mark(5, 19, 34, 42, 54, 55)
        mark(3)
        ui.onNodeWithText("No máximo 6 números").assertExists()
        button("Conferir").performClick()
        waitFor(hasContentDescription("Pular"), 12000)
        tap("Pular")
        waitFor(hasContentDescription("Impressora. 6 acertos Sena"), 12000)
        tap("Guardar")
        waitFor(hasText("Conferir"))
        button("Conferir").performClick()
        ui.onNodeWithContentDescription("54").assertIsSelected()
        mark(54, 60)
        button("Conferir").performClick()
        waitFor(hasContentDescription("Fechar"))
        tap("Fechar")
        waitFor(hasText("Conferir"))
        button("Conferir").performClick()
        ui.onNodeWithContentDescription("54").assertIsSelected()
        ui.onNodeWithContentDescription("60").assertIsNotSelected()
    }

    @Test fun clearingForgetsTheCheckedDraw() = demo {
        button("Conferir").performClick()
        button("Vários jogos").assertDoesNotExist()
        button("Limpar").assertIsNotEnabled()
        mark(5, 19, 34, 42, 54, 55)
        button("Conferir").performClick()
        waitFor(hasContentDescription("Pular"), 12000)
        tap("Pular")
        waitFor(hasContentDescription("Impressora. 6 acertos Sena"), 12000)
        tap("Guardar")
        waitFor(hasText("Conferir"))
        button("Conferir").performClick()
        ui.onNodeWithContentDescription("54").assertIsSelected()
        button("Limpar").assertIsEnabled().performClick()
        ui.onNodeWithContentDescription("54").assertIsNotSelected()
        button("Limpar").assertIsNotEnabled()
        button("Conferir").assertIsNotEnabled()
        tap("Voltar")
        button("Conferir").performClick()
        ui.onNodeWithContentDescription("54").assertIsNotSelected()
        // Asking once must not wipe what is marked afterwards.
        mark(1)
        ui.onNodeWithContentDescription("1").assertIsSelected()
    }

    @Test fun printerResumesInLandscapeAndExposesEveryGameForReading() = demo { activity ->
        button("Conferir").performClick()
        mark(1, 2, 3, 4, 5, 6)
        button("Conferir").performClick()
        val printing = hasContentDescription("Impressora. Conferindo ", substring = true)
        val result = hasContentDescription("Impressora. Resultado Sem prêmio")
        waitFor(printing or result, 15000)
        landscape(activity)
        waitFor(hasContentDescription("Impressora.", substring = true), 12000)
        ui.onNode(printing or hasContentDescription("Impressora. Último jogo ", substring = true) or result).assertExists()
        waitFor(result, 35000)
        activity.recreate()
        waitFor(result, 10000)
        val read = ui.onNode(result).fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        ui.runOnIdle { assertTrue(read.action()) }
        waitFor(hasText("Sem prêmio"))
        ui.onNodeWithText("EU E A VÓ, JOGO 1").assertIsDisplayed()
        ui.onNodeWithText("3 acertos").assertExists()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        ui.onNodeWithText("FAMÍLIA, JOGO 2").assertExists()
        button("Guardar").performClick()
        waitFor(hasText("Conferir"))
    }

    @Test fun androidCanDecodeAndStartEveryEffectOnTheMediaStream() = demo { activity ->
        activity.onActivity { assertEquals(AudioManager.STREAM_MUSIC, it.volumeControlStream) }
        val effects = ui.runOnUiThread { Effects(context.cacheDir) { true } }
        try {
            for (sound in Sound.entries) {
                // SoundPool returns a nonzero stream ID only when the sample starts.
                ui.waitUntil(6000) { ui.runOnUiThread { effects.play(sound) != 0 } }
            }
        } finally {
            ui.runOnUiThread { effects.release() }
        }
    }

    @Test fun atomicStoreRoundTripAndUnreadableCopy() {
        val dir = Files.createTempDirectory(context.cacheDir.toPath(), "store-test").toFile()
        try {
            val store = JsonStore(dir)
            val data = sampleGames().checked(listOf(1, 2, 3, 4, 5, 6))
            store.write(data)
            assertEquals(data, store.read { fail("Could not reopen valid file") })
            File(dir, "boloes.json").writeText("broken")
            var damaged = false
            assertEquals(Contents(), store.read { damaged = true })
            assertTrue(damaged)
            assertEquals("broken", dir.listFiles()!!.single { it.name.startsWith("boloes.unreadable-") }.readText())
            store.write(data)
            assertEquals(data, store.read { fail("Could not reopen recovered file") })
        } finally {
            dir.deleteRecursively()
        }
    }
}
