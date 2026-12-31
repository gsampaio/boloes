package com.gsampaio.bolao.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gsampaio.bolao.LocalFeedback
import com.gsampaio.bolao.Sound
import com.gsampaio.bolao.model.Game
import com.gsampaio.bolao.model.GameBatch
import com.gsampaio.bolao.model.Words
import com.gsampaio.bolao.ui.theme.LocalInk

@Composable
internal fun BatchDialog(existing: List<Game>, dismiss: () -> Unit, save: (List<List<Int>>) -> Unit) {
    val ink = LocalInk.current
    val feedback = LocalFeedback.current
    var text by rememberSaveable { mutableStateOf("") }
    val batch = remember(text, existing) { GameBatch.parse(text, existing) }
    val request = remember { FocusRequester() }
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 17.sp, lineHeight = 25.sp, color = ink.pen)

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(ink.desk).safeDrawingPadding().padding(horizontal = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            val editor: @Composable (Modifier) -> Unit = { modifier ->
                BasicTextField(
                    value = text, onValueChange = { text = it },
                    modifier = modifier.background(ink.paper, RoundedCornerShape(6.dp)).padding(7.dp)
                        .background(ink.field).padding(12.dp).focusRequester(request)
                        .semantics { contentDescription = "Jogos, um por linha" },
                    textStyle = style,
                    cursorBrush = SolidColor(ink.go),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    decorationBox = { field ->
                        Box {
                            if (text.isEmpty()) Text(
                                "01 12 23 34 45 56\n05-14-22-38-41-60",
                                Modifier.clearAndSetSemantics { }, style = style, color = ink.muted,
                            )
                            field()
                        }
                    },
                )
            }
            val actions: @Composable () -> Unit = {
                batch.error?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = ink.ring, style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = { feedback.play(Sound.KEY); save(batch.games) },
                    enabled = batch.games.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    colors = ButtonDefaults.buttonColors(disabledContentColor = ink.muted),
                ) {
                    Text(if (batch.games.isEmpty()) "Guardar jogos" else "Guardar ${Words.games(batch.games.size)}",
                        fontSize = 16.sp)
                }
            }
            val split = maxWidth >= 600.dp && maxHeight < 420.dp
            val space = Arrangement.spacedBy(12.dp)
            Row(Modifier.widthIn(max = if (split) 900.dp else 560.dp).fillMaxSize().padding(vertical = 12.dp),
                horizontalArrangement = space) {
                if (split) editor(Modifier.weight(1f).fillMaxHeight())
                Column(
                    Modifier.weight(1f).then(if (split) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = space,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Vários jogos", Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleLarge, color = ink.text)
                        TextButton(onClick = dismiss) { Text("Cancelar") }
                    }
                    Text("Cole um jogo por linha. Separe os números com espaços ou hífens.", color = ink.muted)
                    if (!split) editor(Modifier.weight(1f).fillMaxWidth())
                    actions()
                }
            }
            LaunchedEffect(Unit) { request.requestFocus() }
        }
    }
}
