package com.gsampaio.bolao.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gsampaio.bolao.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal

@Composable
internal fun SharesDialog(
    pool: Bolao, payout: Payout?, dismiss: () -> Unit, refresh: (Payout) -> Unit,
    save: (Int?, Int?, Long?) -> Unit,
) {
    var mine by rememberSaveable { mutableStateOf(pool.myShares?.toString().orEmpty()) }
    var total by rememberSaveable { mutableStateOf(pool.totalShares?.toString().orEmpty()) }
    var prize by rememberSaveable {
        mutableStateOf(payout?.manual?.get(pool.id)?.let { BigDecimal.valueOf(it, 2).toPlainString().replace('.', ',') }.orEmpty())
    }
    val owned = Words.shareCount(mine)
    val all = Words.shareCount(total)
    val manual = Payout.readMoney(prize)
    val automatic = remember(pool, payout) { payout?.automatic(pool) }
    val amount = if (prize.isEmpty()) automatic else manual
    val result = amount?.let { Payout.part(it, owned, all) }
    val error = when {
        mine.isEmpty() && total.isEmpty() && prize.isEmpty() -> null
        owned == null -> "Informe quantas cotas você tem."
        all == null -> "Informe o total de cotas do bolão."
        owned > all -> "Suas cotas não podem ultrapassar o total."
        prize.isNotEmpty() && manual == null -> "Use um valor como 1.250,50."
        else -> null
    }

    LaunchedEffect(pool.id) {
        if (payout != null && pool.bestHits(payout.numbers) >= 4 && automatic == null) {
            val latest = withContext(Dispatchers.IO) { runCatching { LatestDraw.fetch().checkedPayout }.getOrNull() }
            if (latest != null && latest.numbers == payout.numbers) refresh(latest)
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Minhas cotas") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pool.name.isNotEmpty()) Text(pool.name, style = MaterialTheme.typography.labelLarge)
                AmountField("Minhas cotas", mine) { mine = it }
                AmountField("Total de cotas", total) { total = it }
                val percent = Words.participation(owned, all)
                if (percent != null) {
                    Text("$owned de $all · $percent",
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                HorizontalDivider()
                Text(if (payout == null) "Simular prêmio" else "Prêmio do bolão", style = MaterialTheme.typography.titleMedium)
                if (payout != null) {
                    Text(if (payout.contest != null) "Concurso ${payout.contest} · ${payout.date}"
                        else payout.numbers.joinToString("  ") { Words.two(it) })
                    if (automatic != null) Text("Total pela Caixa · ${Payout.money(automatic)}")
                    else if (prize.isEmpty() && pool.bestHits(payout.numbers) >= 4) {
                        Text("Rateio indisponível. Informe o prêmio do bolão.")
                    }
                }
                AmountField(if (automatic == null) "Prêmio total (R$)" else "Outro valor (R$)", prize, decimal = true) { prize = it }
                if (prize.isNotEmpty() && automatic != null) {
                    TextButton(onClick = { prize = "" }) { Text("Usar valor da Caixa") }
                }
                if (result != null) {
                    Text("Minha parte estimada", style = MaterialTheme.typography.labelLarge)
                    Text(Payout.money(result), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall)
                }
                Text(if (payout == null) "Informe o prêmio de todos os jogos juntos. A simulação não será salva."
                    else "O cálculo considera os jogos cadastrados. Um valor informado substitui o automático só para estas dezenas. Confira o concurso e o valor no bilhete.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { mine = ""; total = ""; prize = "" }) {
                    Text("Limpar cotas e valor informado", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(enabled = error == null, onClick = { save(owned, all, manual) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun AmountField(label: String, value: String, decimal: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = change, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { if (decimal) Text("Opcional") },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
    )
}
