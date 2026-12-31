package com.gsampaio.bolao.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gsampaio.bolao.R
import com.gsampaio.bolao.ui.theme.LocalInk

@Composable
fun Toolbar(
    title: String, home: Boolean, receipt: Boolean, draw: Boolean, canCheck: Boolean, canClear: Boolean, enabled: Boolean,
    batch: (() -> Unit)?, back: () -> Unit, rename: () -> Unit, shares: () -> Unit, rip: () -> Unit, check: () -> Unit, clear: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (home) 20.dp else 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!home) IconButton(onClick = back, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_back), "Voltar")
        }
        AnimatedContent(
            title,
            Modifier.weight(1f).padding(start = if (home) 0.dp else 12.dp, end = 8.dp),
            label = "Título",
        ) {
            Text(
                it, Modifier.semantics { heading() }, color = ink.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = if (home) 32.sp else 22.sp,
                lineHeight = if (home) 40.sp else 28.sp,
                letterSpacing = if (home) (-.8).sp else 0.sp,
                fontWeight = if (home) FontWeight.Bold else FontWeight.Medium,
            )
        }
        when {
            receipt -> Box {
                IconButton(onClick = { menu = true }, enabled = enabled) {
                    Icon(painterResource(R.drawable.ic_more), "Mais opções")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = ink.paper) {
                    DropdownMenuItem(
                        text = { Text("Renomear") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_rename), null) },
                        onClick = { menu = false; rename() },
                    )
                    DropdownMenuItem(
                        text = { Text("Minhas cotas") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_ticket), null) },
                        onClick = { menu = false; shares() },
                    )
                    DropdownMenuItem(
                        text = { Text("Rasgar bolão", color = ink.ring) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_trash), null, tint = ink.ring) },
                        onClick = { menu = false; rip() },
                    )
                }
            }
            batch != null -> TextButton(onClick = batch, enabled = enabled) {
                Text("Vários jogos", fontSize = 15.sp)
            }
            draw -> TextButton(
                onClick = clear,
                enabled = enabled && canClear,
                colors = ButtonDefaults.textButtonColors(contentColor = ink.go),
            ) {
                Text("Limpar", fontSize = 15.sp)
            }
            home && canCheck -> FilledTonalButton(
                onClick = check,
                enabled = enabled,
                modifier = Modifier.padding(end = 8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = ink.go.copy(alpha = if (ink.dark) .2f else .11f), contentColor = ink.go,
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text("Conferir", fontSize = 15.sp)
            }
        }
    }
}
