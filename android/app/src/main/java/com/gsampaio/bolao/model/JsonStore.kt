package com.gsampaio.bolao.model

import android.util.AtomicFile
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlin.math.floor
import kotlin.math.roundToLong

/** The same field names, UUIDs and 2001 reference date as Swift's Codable. */
object StoreJson {
    private const val epoch = 978307200L

    private fun JSONObject.id() = UUID.fromString(getString("id")).toString().uppercase()

    private inline fun <T> JSONArray.readItems(item: (JSONObject) -> T) =
        List(length()) { item(getJSONObject(it)) }

    private fun JSONArray.numbers() = List(length()) {
        val n = get(it) as Number
        n.toInt().also { v -> require(v.toDouble() == n.toDouble()) }
    }

    fun decode(text: String): Contents {
        val root = JSONObject(text)
        val boloes = root.getJSONArray("boloes").readItems { pool ->
            val time = pool.getDouble("created")
            require(time.isFinite())
            val seconds = floor(time).toLong()
            val created = Instant.ofEpochSecond(epoch + seconds, ((time - seconds) * 1e9).roundToLong())
            val games = pool.getJSONArray("games").readItems {
                Game(it.getJSONArray("numbers").numbers(), it.id())
            }
            require(games.distinctBy { it.id }.size == games.size)
            Bolao(pool.getString("name"), games, created, pool.id())
        }
        require(boloes.distinctBy { it.id }.size == boloes.size)
        return Contents(boloes, if (root.isNull("draw")) null else root.getJSONArray("draw").numbers())
    }

    fun encode(contents: Contents) = JSONObject().apply {
        put("boloes", JSONArray(contents.boloes.map { pool ->
            JSONObject().apply {
                put("id", pool.id)
                put("name", pool.name)
                put("created", (pool.created.epochSecond - epoch) + pool.created.nano / 1e9)
                put("games", JSONArray(pool.games.map {
                    JSONObject().put("id", it.id).put("numbers", JSONArray(it.numbers))
                }))
            }
        }))
        contents.draw?.let { put("draw", JSONArray(it)) }
    }.toString()
}

class JsonStore(directory: File) {
    private val file = AtomicFile(File(directory, "boloes.json"))

    fun read(onDamaged: () -> Unit): Contents {
        val bytes = try {
            file.readFully()
        } catch (missing: FileNotFoundException) {
            if (file.baseFile.exists()) throw missing
            return Contents()
        }
        return try {
            StoreJson.decode(bytes.decodeToString(throwOnInvalidSequence = true))
        } catch (invalid: Exception) {
            // JSON parser exception messages may contain the user's original file.
            Log.w("Bolões", "Unreadable local data (${invalid.javaClass.simpleName})")
            val backup = File(file.baseFile.parentFile, "boloes.unreadable-${System.currentTimeMillis()}.json")
            if (!file.baseFile.renameTo(backup)) throw IOException("Could not preserve original")
            onDamaged()
            Contents()
        }
    }

    fun write(contents: Contents) {
        val bytes = StoreJson.encode(contents).encodeToByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
    }
}
