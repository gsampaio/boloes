package com.gsampaio.bolao.printer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gsampaio.bolao.model.Entry
import com.gsampaio.bolao.model.Lottery
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalInk

/** Preserve the full check if the device's GL driver cannot create the renderer. */
@Composable
fun ResultList(draw: List<Int>, entries: List<Entry>, finished: () -> Unit, close: () -> Unit) {
    val ink = LocalInk.current
    val best = entries.lastOrNull()?.hits ?: 0
    LaunchedEffect(Unit) { finished() }
    Column(
        Modifier.fillMaxSize().background(ink.desk).safeDrawingPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(Lottery.tier(best) ?: "Sem prêmio", style = MaterialTheme.typography.headlineLarge)
        Text(draw.joinToString("  ", transform = Words::two), style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.widthIn(max = 480.dp).fillMaxWidth().weight(1f)) {
            items(entries.asReversed()) { entry ->
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                    Text(entry.game.numbers.joinToString("  ", transform = Words::two))
                    Text(Words.hits(entry.hits))
                    if (entry.hits >= 4) Text(Words.prizes(entry.hits, entry.game.numbers.size), color = ink.go)
                }
                HorizontalDivider()
            }
        }
        Button(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Guardar") }
    }
}
