package com.gsampaio.bolao.model

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.Executors

class UndoAction(val message: String, internal val restore: (Contents) -> Contents)

class PoolBook : ViewModel() {
    var contents by mutableStateOf<Contents?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var undoAction by mutableStateOf<UndoAction?>(null)
        private set

    var latest by mutableStateOf<Latest>(Latest.Loading)
        private set

    private var store: JsonStore? = null
    private var fetching: Job? = null
    private var loading = false

    fun load(directory: File, demo: Boolean) {
        if (loading || contents != null) return
        if (demo) {
            contents = sampleGames()
            return
        }
        loading = true
        error = null
        val local = JsonStore(directory)
        store = local
        disk.execute {
            var damaged = false
            val result = runCatching { local.read { damaged = true } }
            viewModelScope.launch {
                loading = false
                result.onSuccess {
                    contents = it
                    if (damaged) error = "Arquivo ilegível. Guardamos uma cópia no aparelho."
                }.onFailure {
                    Log.e("Bolões", "Could not open games", it)
                    error = "Não foi possível abrir os bolões."
                }
            }
        }
    }

    /** A result that already arrived stays up while a newer one is looked for. */
    fun fetchLatest() {
        if (fetching?.isActive == true) return
        if (latest !is Latest.Ready) latest = Latest.Loading
        fetching = viewModelScope.launch {
            try {
                latest = Latest.Ready(withContext(Dispatchers.IO) { LatestDraw.fetch() })
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (failure: Exception) {
                Log.w("Bolões", "Could not fetch the latest draw", failure)
                if (latest !is Latest.Ready) latest = Latest.Failed
            }
        }
    }

    fun change(update: (Contents) -> Contents) {
        val current = contents ?: return
        val next = update(current)
        if (next == current) return
        contents = next
        save(next)
    }

    fun update(id: String, change: (Bolao) -> Bolao?) = change { it.replace(id, change) }

    // Retain one undo across configuration changes, without keeping any Views alive.
    fun addBatch(poolId: String, numbers: List<List<Int>>) {
        if (numbers.isEmpty()) return
        val added = numbers.map { Game(it) }
        update(poolId) { it.copy(games = it.games + added) }
        val ids = added.mapTo(mutableSetOf()) { it.id }
        val message = if (added.size == 1) "1 jogo guardado" else "${added.size} jogos guardados"
        undoAction = UndoAction(message) { current ->
            current.replace(poolId) { pool ->
                pool.copy(games = pool.games.filterNot { it.id in ids })
            }
        }
    }

    fun strike(poolId: String, gameId: String) {
        val games = contents?.get(poolId)?.games ?: return
        val index = games.indexOfFirst { it.id == gameId }
        val removed = games.getOrNull(index) ?: return
        update(poolId) { it.copy(games = games.toMutableList().apply { removeAt(index) }) }
        undoAction = UndoAction("Jogo riscado") { current ->
            current.replace(poolId) { pool ->
                pool.copy(games = pool.games.toMutableList().apply { add(minOf(index, size), removed) })
            }
        }
    }

    fun tear(poolId: String) {
        val pools = contents?.boloes ?: return
        val index = pools.indexOfFirst { it.id == poolId }
        val removed = pools.getOrNull(index) ?: return
        update(poolId) { null }
        undoAction = UndoAction("Bolão rasgado") { current ->
            current.copy(boloes = current.boloes.toMutableList().apply { add(minOf(index, size), removed) })
        }
    }

    fun undo() {
        val action = undoAction ?: return
        undoAction = null
        change(action.restore)
    }

    fun dismissUndo() { undoAction = null }

    fun acknowledge() {
        error = null
        contents?.let(::save)
    }

    // Immutable snapshots, in order. A queued save survives finishing the Activity.
    private fun save(snapshot: Contents) {
        val local = store ?: return
        disk.execute {
            try {
                local.write(snapshot.forStorage())
            } catch (failure: Exception) {
                Log.e("Bolões", "Could not save games", failure)
                viewModelScope.launch {
                    if (contents === snapshot) error = "Não foi possível salvar os bolões."
                }
            }
        }
    }

    private companion object {
        val disk = Executors.newSingleThreadExecutor()
    }
}

/** Mirror the iOS debug fixture, including its deterministic number generator. */
internal fun sampleGames(): Contents {
    var seed = 2468L
    fun game(size: Int): Game {
        val set = sortedSetOf<Int>()
        while (set.size < size) {
            seed = seed * 16807 % 2147483647
            set.add(1 + (seed * 60 / 2147483647).toInt())
        }
        return Game(set.toList())
    }

    fun pool(name: String, day: Int, vararg sizes: Int): Bolao {
        val date = LocalDateTime.of(2026, 12, day, 10, day).atZone(ZoneId.systemDefault()).toInstant()
        return Bolao(name, sizes.map(::game), date)
    }

    return Contents(
        listOf(
            pool("Família", 21, 6, 7, 6, 6),
            pool("Firma", 22, 6, 6, 8, 6, 6, 6),
            pool("Eu e a Vó", 26, 9),
            pool("Amigos", 28, 6, 6, 7, 6, 6, 8, 6, 6, 6, 6),
        )
    )
}
