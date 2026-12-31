package com.gsampaio.bolao.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.*
import com.gsampaio.bolao.printer.Check
import com.gsampaio.bolao.ui.theme.LocalInk
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DRAW = "draw"
private const val NEW = "new"

/** A receipt never navigates away. All three papers move in the same viewport. */
@Composable
fun Stage(book: PoolBook, contents: Contents) {
    val feedback = LocalFeedback.current
    val focus = LocalFocusManager.current
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    var active by rememberSaveable { mutableStateOf<String?>(null) }
    // Only a slip that is still being edited should reopen after rotation.
    // A saved slip remains on screen just long enough for the number flight.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var showingBatch by rememberSaveable { mutableStateOf(false) }
    var outgoing by remember { mutableStateOf<String?>(null) }
    val slip = editing ?: outgoing
    var check by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var editingShares by rememberSaveable { mutableStateOf(false) }
    var rename by remember { mutableIntStateOf(0) }
    var clears by remember { mutableIntStateOf(0) }
    var marked by remember { mutableStateOf(false) }
    var ripping by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var landing by remember { mutableStateOf<Landing?>(null) }
    var flying by remember { mutableStateOf(false) }
    val pool = contents[active]
    val home = pool == null && slip == null
    val list = rememberLazyListState()
    val scroll = rememberScrollState()
    val stage = remember { mutableStateOf(Offset.Zero) }
    var liftFrom by remember { mutableFloatStateOf(0f) }
    var slipFrom by remember { mutableFloatStateOf(0f) }
    var returning by remember { mutableStateOf(false) }
    val sideways = remember { Animatable(0f) }
    val lift = remember { Animatable(if (pool == null) 0f else 1f) }
    val slipProgress = remember { Animatable(if (slip == null) 0f else 1f) }
    val entrance = remember { Animatable(if (still || !home) 0f else 1f) }

    suspend fun Animatable<Float, *>.moveTo(target: Float) {
        if (still) snapTo(target) else animateTo(target, slide)
    }
    LaunchedEffect(Unit) {
        if (pool == null && slip != DRAW) {
            active = null
            editing = null
            slipProgress.snapTo(0f)
        }
        if (entrance.value > 0) {
            delay(175)
            entrance.moveTo(0f)
        }
    }

    fun select(id: String?, top: Float) {
        if (active != null || slip != null || check != null || busy) return
        feedback.play(Sound.KEY)
        book.dismissUndo()
        val opening = id ?: Bolao().also { new ->
            book.change { it.copy(boloes = it.boloes + new) }
        }.id
        rename = 0
        liftFrom = top - stage.value.y - 12 * density
        active = opening
        busy = true
        scope.launch {
            entrance.snapTo(0f)
            scroll.scrollTo(0)
            lift.moveTo(1f)
            busy = false
        }
    }

    fun editShares() {
        focus.clearFocus()
        feedback.play(Sound.KEY)
        editingShares = true
    }

    fun showSlip(key: String, from: Float = 0f) {
        if (slip != null || check != null || busy || ripping) return
        book.dismissUndo()
        landing = null
        flying = false
        clears = 0
        marked = false
        slipFrom = from - stage.value.y - 12 * density
        editing = key
        busy = true
        scope.launch {
            slipProgress.moveTo(1f)
            busy = false
        }
    }

    fun endEditing() {
        outgoing = slip
        editing = null
    }

    fun back() {
        if (ripping) return
        focus.clearFocus()
        busy = true
        returning = true
        book.dismissUndo()
        scope.launch {
            launch { sideways.moveTo(0f) }
            if (slip != null) {
                endEditing()
                slipProgress.moveTo(0f)
                outgoing = null
            } else {
                landing = null
                flying = false
                lift.moveTo(0f)
                active?.let { book.update(it, Bolao::closed) }
                active = null
            }
            returning = false
            busy = false
        }
    }

    fun leaveCheck() {
        scope.launch {
            entrance.snapTo(1f)
            check = null
            entrance.moveTo(0f)
        }
    }

    PredictiveBackHandler(enabled = !home || check != null) { progress ->
        val current = if (slip != null) slipProgress else lift
        if (busy || ripping || check != null) {
            progress.collect { }
            if (check != null) leaveCheck()
            return@PredictiveBackHandler
        }
        try {
            progress.collect { event ->
                if (!still) {
                    returning = true
                    val edge = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    sideways.snapTo(edge * .35f * event.progress)
                    val left = 1 - event.progress
                    current.snapTo(left * left)
                }
            }
            back()
        } catch (_: CancellationException) {
            scope.launch {
                busy = true
                launch { sideways.moveTo(0f) }
                current.moveTo(1f)
                returning = false
                busy = false
            }
        }
    }

    fun tear(pool: Bolao) {
        book.tear(pool.id)
        active = null
        ripping = false
        scope.launch { lift.moveTo(0f) }
    }

    fun save(numbers: List<Int>, from: Map<Int, Offset>) {
        if (busy || returning) return
        if (slip == DRAW) {
            check = numbers.toIntArray()
            editing = null
            scope.launch { slipProgress.snapTo(0f) }
        } else if (pool != null) {
            val game = if (slip == NEW) Game(numbers) else Game(numbers, requireNotNull(slip))
            book.update(pool.id) { it.put(game) }
            if (still) back() else {
                endEditing()
                busy = true
                landing = Landing(game, from)
            }
        }
    }

    val old = pool?.games?.firstOrNull { it.id == slip }
    val past by remember { derivedStateOf { scroll.value > 58 * density } }
    val title = when {
        slip == DRAW -> "Conferir"
        slip == NEW -> "Novo jogo"
        old != null -> "Jogo ${pool.games.indexOf(old) + 1}"
        pool == null -> "Bolões"
        past -> pool.name.uppercase()
        else -> ""
    }
    val enabled = !busy && !ripping && !returning && check == null
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding()
                .then(if (check != null) Modifier.clearAndSetSemantics { } else Modifier)
        ) {
            Toolbar(
                title, home, pool != null && slip == null, slip == DRAW, contents.hasGames, marked, enabled,
                back = { feedback.play(Sound.KEY); back() },
                batch = if (slip == NEW) ({ feedback.play(Sound.KEY); showingBatch = true }) else null,
                rename = { rename++ },
                shares = ::editShares,
                rip = {
                    focus.clearFocus()
                    book.dismissUndo()
                    landing = null
                    flying = false
                    ripping = true
                },
                check = { feedback.play(Sound.KEY); showSlip(DRAW) },
                clear = {
                    feedback.play(Sound.KEY)
                    clears++
                    // Forget it on the receipts too, so it doesn't come back next time.
                    book.change { it.checked(null) }
                },
            )
            BoxWithConstraints(
                Modifier.fillMaxSize().onGloballyPositioned { stage.value = it.positionInRoot() }.clipToBounds()
            ) {
                val travel = constraints.maxHeight + 200 * density
                val width = constraints.maxWidth
                ReceiptScale {
                    Home(
                        contents, list, enabled && home, active, returning && slip == null,
                        hidden = { maxOf(entrance.value, lift.value, if (slip == DRAW) slipProgress.value else 0f) },
                        shift = { width * sideways.value }, scroll = { scroll.value },
                        select = { id, top -> select(id, top) },
                    )
                    if (pool != null) key(pool.id) {
                        val hidden = slip != null || returning
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                translationY = liftFrom * (1 - lift.value) + travel * slipProgress.value
                                alpha = if (returning && slip == null) 0f else 1f
                            }.then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)
                        ) {
                            OpenReceipt(
                                pool, contents.draw, contents.payout, scroll, rename, ripping, landing,
                                onType = { name -> book.update(pool.id) { it.copy(name = name) } },
                                onAdd = { showSlip(NEW, it) },
                                onEdit = { game, top -> showSlip(game.id, top) },
                                onStrike = { if (!ripping) book.strike(pool.id, it.id) },
                                onTorn = { tear(pool) },
                                onReady = { centers ->
                                    val flight = landing ?: return@OpenReceipt
                                    if (centers.isNotEmpty()) {
                                        flight.targets = centers.map { it + stage.value }
                                        flying = true
                                    } else landing = null
                                    back()
                                },
                            )
                        }
                    }
                }
                slip?.let { key ->
                    val draw = key == DRAW
                    key(key) {
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val from = if (draw) -travel else if (returning) travel else slipFrom
                            translationY = (1 - slipProgress.value) * from
                            translationX = width * sideways.value
                            alpha = if (returning || draw) 1f else (slipProgress.value * 5).coerceIn(0f, 1f)
                        }) {
                            Slip(
                                draw = draw,
                                name = if (draw) "resultado" else pool?.name.orEmpty().lowercase(Words.locale),
                                start = if (draw) contents.draw.orEmpty() else old?.numbers.orEmpty(),
                                taken = pool?.games.orEmpty().filter { it.id != key }.map { it.numbers },
                                latest = book.latest,
                                fetch = book::fetchLatest,
                                clears = clears,
                                onMarked = { marked = it },
                                save = { numbers, centers -> save(numbers, centers) },
                            )
                        }
                    }
                }
                if (busy || ripping || returning) Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                })
            }
        }
        landing?.takeIf { flying }?.let { flight ->
            NumberFlight(flight) {
                if (landing === flight) { landing = null; flying = false }
            }
        }
        if (editingShares && pool != null) {
            SharesDialog(pool, contents.payout, dismiss = { editingShares = false },
                refresh = { latest -> book.change { if (it.draw == latest.numbers) it.checked(it.draw, latest) else it } }
            ) { mine, total, manual ->
                book.change { it.saveShares(pool.id, mine, total, manual) }
                editingShares = false
                feedback.play(Sound.KEY)
            }
        }
        if (showingBatch && editing == NEW && pool != null) {
            BatchDialog(
                existing = pool.games,
                dismiss = { showingBatch = false },
                save = { numbers ->
                    showingBatch = false
                    back()
                    book.addBatch(pool.id, numbers)
                },
            )
        }
        UndoBar(book.undoAction, Modifier.align(Alignment.BottomCenter), book::undo, book::dismissUndo)
        check?.let { numbers ->
            val draw = numbers.toList()
            val entries = remember(contents.boloes, draw) { Lottery.entries(contents.boloes, draw) }
            Check(draw, entries, finished = { book.change { it.checked(draw, (book.latest as? Latest.Ready)?.draw?.checkedPayout) } }, close = { leaveCheck() })
        }
    }
}

@Composable
private fun UndoBar(undo: UndoAction?, modifier: Modifier, restore: () -> Unit, dismiss: () -> Unit) {
    val feedback = LocalFeedback.current
    val accessibility = LocalAccessibilityManager.current
    val ink = LocalInk.current
    var last by remember { mutableStateOf(undo?.message) }
    LaunchedEffect(undo) {
        if (undo != null) {
            last = undo.message
            delay(accessibility?.calculateRecommendedTimeoutMillis(6000, containsText = true, containsControls = true) ?: 6000)
            dismiss()
        }
    }
    AnimatedVisibility(
        undo != null, modifier.safeDrawingPadding().padding(16.dp),
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
    ) {
        Snackbar(
            modifier = Modifier.widthIn(max = 460.dp), containerColor = ink.text, contentColor = ink.paper,
            action = {
                TextButton(onClick = {
                    feedback.play(Sound.KEY)
                    if (undo != null) restore()
                }) { Text("Desfazer", color = if (ink.dark) ink.onGo else androidx.compose.ui.graphics.Color(0xff70edb7)) }
            },
        ) { Text((undo?.message ?: last).orEmpty()) }
    }
}
