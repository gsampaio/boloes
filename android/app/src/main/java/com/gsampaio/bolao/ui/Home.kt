package com.gsampaio.bolao.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.gsampaio.bolao.model.Contents
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.min

private val tilts = floatArrayOf(-1f, .8f, -.5f, 1.1f, -.8f)
private const val gap = 126

@Composable
fun Home(
    contents: Contents,
    list: LazyListState,
    enabled: Boolean,
    active: String?,
    returning: Boolean,
    hidden: () -> Float,
    shift: () -> Float,
    scroll: () -> Int,
    select: (String?, Float) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current
    var pull by remember { mutableFloatStateOf(0f) }
    val fan = remember(still) {
        object : NestedScrollConnection {
            private var release: Job? = null

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pull > 0 && available.y < 0) {
                    release?.cancel()
                    val consumed = min(pull / .42f, -available.y)
                    pull = (pull - consumed * .42f).coerceAtLeast(0f)
                    return Offset(0f, -consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!still && source == NestedScrollSource.UserInput && available.y > 0) {
                    release?.cancel()
                    pull += available.y * .42f
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull <= 0) return Velocity.Zero
                release = scope.launch { animate(pull, 0f, animationSpec = slide) { v, _ -> pull = v } }
                return Velocity(0f, available.y)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val discarding = returning && contents[active]?.discardable == true
        val blankHeight = maxOf(150.dp, maxHeight - (contents.boloes.size * gap + 12).dp)
        val travel = maxHeight + 200.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(fan),
            state = list, userScrollEnabled = enabled, overscrollEffect = null,
            contentPadding = PaddingValues(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(contents.boloes.size + 1, key = { contents.boloes.getOrNull(it)?.id ?: "blank" }) { i ->
                val pool = contents.boloes.getOrNull(i)
                val hero = pool != null && pool.id == active
                val tilt = if (pool == null) 0f else tilts[i % tilts.size]
                val presses = remember { MutableInteractionSource() }
                val down by presses.collectIsPressedAsState()
                val scale by animateFloatAsState(if (down && !still) .985f else 1f, bounce, label = "Papel")
                var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val click = { select(pool?.id, coords?.positionInRoot()?.y ?: 0f) }
                Box(
                    Modifier.width(334.dp).height(if (pool == null) blankHeight else gap.dp)
                        .then(if (still || pool == null) Modifier else Modifier.animateItem(
                            fadeInSpec = null, placementSpec = spring(dampingRatio = .8f, stiffness = 195f),
                            fadeOutSpec = null,
                        ))
                        .onGloballyPositioned { coords = it }
                        .graphicsLayer {
                            val drop = hidden()
                            val rank = (i - list.firstVisibleItemIndex).coerceIn(0, 8)
                            // A small stagger keeps the edges of the stack visible during a spring.
                            val stagger = drop * (1 - drop) * rank * .1f
                            val homeTop = (i - list.firstVisibleItemIndex) * gap.dp.toPx() - list.firstVisibleItemScrollOffset
                            translationY = if (hero) -(homeTop + scroll()) * drop
                            else travel.toPx() * (drop + stagger) + pull * (1f + .2f * i)
                            translationX = if (hero) shift() else 0f
                            rotationZ = if (hero) tilt * (1 - drop)
                            else tilt + (if (i % 2 == 0) -1 else 1) * pull / density * .012f
                            transformOrigin = TransformOrigin(.5f, 0f)
                            scaleX = scale
                            scaleY = scale
                        }
                        .clickable(enabled = enabled, interactionSource = presses, indication = null, onClick = click)
                        .clearAndSetSemantics {
                            if (enabled) {
                                contentDescription = if (pool == null) "Novo bolão"
                                else "${pool.name}, ${Words.games(pool.games.size)}" +
                                    (pool.participation?.let { ", sua participação: $it" } ?: "")
                                if (pool != null) Lottery.tier(pool.bestHits(contents.draw))?.let {
                                    stateDescription = it
                                }
                                role = Role.Button
                                onClick { click(); true }
                            }
                        }
                ) {
                    if ((!hero || returning) && !(pool == null && discarding)) {
                        if (i > 0) Box(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(24.dp)
                                .offset(y = (-9).dp).graphicsLayer { alpha = if (hero) 1 - hidden() else 1f }
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .17f))))
                        )
                        val paper = Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                        if (pool == null || hero && discarding) BlankReceipt(paper)
                        else Receipt(pool, contents.draw, paper, payout = contents.payout, open = hero, stampAlpha = { if (hero) 1 - hidden() else 1f })
                    }
                }
            }
        }
    }
}
