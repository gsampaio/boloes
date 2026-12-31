package com.gsampaio.bolao.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Payout
import com.gsampaio.bolao.model.Bolao
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import java.text.BreakIterator
import kotlin.math.roundToInt

@Composable
fun OpenReceipt(
    pool: Bolao,
    draw: List<Int>?,
    payout: Payout?,
    scroll: ScrollState,
    renameRequest: Int,
    ripping: Boolean,
    landing: Landing?,
    onType: (String) -> Unit,
    onAdd: (Float) -> Unit,
    onEdit: (Game, Float) -> Unit,
    onStrike: (Game) -> Unit,
    onTorn: () -> Unit,
    onReady: (List<Offset>) -> Unit,
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val request = remember { FocusRequester() }
    val feedback = LocalFeedback.current
    val still = LocalReducedMotion.current
    var printed by remember { mutableIntStateOf(0) }
    var refused by remember { mutableIntStateOf(0) }
    var add by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var viewport by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val jolt = remember { Animatable(0f) }
    // A row recreated by Undo expands in place. New games have their own number flight.
    val struck = remember { mutableSetOf<String>() }

    LaunchedEffect(printed) {
        if (printed > 0 && !still) {
            jolt.snapTo(3f)
            jolt.animateTo(0f, tween(90, easing = LinearEasing))
        }
    }
    LaunchedEffect(renameRequest, refused) {
        if (!ripping && (pool.name.isEmpty() || renameRequest > 0 || refused > 0)) {
            if (still) scroll.scrollTo(0) else scroll.animateScrollTo(0)
            request.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(scroll.isScrollInProgress) {
        if (scroll.isScrollInProgress && scroll.value != 0) focus.clearFocus()
    }

    // The receipt is already laid out behind the slip. Measure in its own
    // viewport, ignoring the translation that currently keeps it off screen.
    LaunchedEffect(landing) {
        if (landing == null) return@LaunchedEffect
        withFrameNanos { }
        delay(55)
        val parent = viewport
        val row = landing.row
        if (parent == null || row == null || !row.isAttached || !parent.isAttached) {
            onReady(emptyList())
            return@LaunchedEffect
        }
        val delta = parent.localPositionOf(row, Offset.Zero).y + (row.size.height - parent.size.height) / 2f
        scroll.scrollTo(scroll.value + delta.roundToInt())
        withFrameNanos { }
        if (!row.isAttached || !parent.isAttached) {
            onReady(emptyList())
            return@LaunchedEffect
        }
        val unit = row.size.width / PaperArt.INNER
        landing.scale = unit
        onReady(landing.game.numbers.indices.map { index ->
            val center = Offset(
                PaperArt.CELL * (index % 8 + .5f) * unit,
                (26.5f + PaperArt.LINE * (index / 8)) * unit,
            )
            parent.localPositionOf(row, center)
        })
    }

    Column(
        Modifier.fillMaxSize().onGloballyPositioned { viewport = it }.verticalScroll(scroll)
            .padding(top = 12.dp, bottom = 90.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.width(334.dp)) {
            if (ripping) {
                TornReceipt(pool, draw, payout, onTorn)
            } else Receipt(
                pool = pool,
                draw = draw,
                payout = payout,
                open = true,
                stampAlpha = { 0f },
                landing = landing,
                modifier = Modifier.graphicsLayer { translationY = jolt.value * density },
                nameField = {
                    NameField(pool, request, refused) {
                        printed++
                        feedback.play(Sound.TICK, false)
                        onType(it)
                    }
                },
                gameModifier = { game ->
                    Modifier.gameInteractions(
                        game, draw, landing, restored = game.id in struck,
                        edit = { tapped, top ->
                            focus.clearFocus()
                            onEdit(tapped, top)
                        },
                        strike = {
                            struck.add(it.id)
                            onStrike(it)
                        },
                    )
                },
                addModifier = Modifier.onGloballyPositioned { add = it }
                    .semantics { contentDescription = "Novo jogo" }
                    .clickable(role = Role.Button) {
                        if (pool.name.isBlank()) {
                            feedback.play(Sound.NO)
                            refused++
                        } else {
                            focus.clearFocus()
                            feedback.play(Sound.KEY)
                            onAdd(add?.positionInRoot()?.y ?: 0f)
                        }
                    },
            )
        }
    }
}

@Composable
private fun NameField(pool: Bolao, request: FocusRequester, refused: Int, onType: (String) -> Unit) {
    val art = LocalArt.current
    val ink = art.ink
    val focus = LocalFocusManager.current
    var input by rememberSaveable(pool.id, stateSaver = TextFieldValue.Saver) {
        val name = pool.name.uppercase(Words.locale)
        mutableStateOf(TextFieldValue(name, TextRange(name.length)))
    }
    val empty = input.text.isEmpty()
    val size = remember(input.text) { art.type.titleSize(input.text) }
    val letters = remember { BreakIterator.getCharacterInstance(Words.locale) }
    Row(
        Modifier.fillMaxWidth().height(48.dp).shake(refused),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(!empty, enter = scaleIn(bounce), exit = scaleOut()) {
            Canvas(Modifier.padding(end = 8.dp).size(32.dp)) {
                art.clover(drawContext.canvas.nativeCanvas, center.x, center.y, this.size.width / 56)
            }
        }
        BasicTextField(
            value = input,
            onValueChange = { value ->
                val upper = value.text.uppercase(Words.locale)
                letters.setText(upper)
                val boundary = letters.next(22)
                val text = if (boundary == BreakIterator.DONE) upper else upper.take(boundary)
                if (text != input.text) onType(text)
                input = value.copy(text = text)
            },
            modifier = Modifier.focusRequester(request)
                .then(if (empty) Modifier.fillMaxWidth() else Modifier.widthIn(18.dp, 226.dp).width(IntrinsicSize.Min))
                .semantics { contentDescription = "Nome do bolão" },
            textStyle = TextStyle(
                fontFamily = art.type.titleFamily, fontSize = size.sp, color = ink.text,
                textAlign = if (empty) TextAlign.Center else TextAlign.Start,
            ),
            cursorBrush = SolidColor(ink.go),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false, imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    if (empty) androidx.compose.material3.Text(
                        "NOME?", fontFamily = art.type.titleFamily, fontSize = 31.sp,
                        color = ink.muted.copy(alpha = .65f),
                    )
                    field()
                }
            },
        )
    }
}
