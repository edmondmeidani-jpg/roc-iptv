package com.roc.iptv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lists kept on the device (channels, films, series, categories), so the app opens at once
 * and the server is asked again quietly in the background.
 */
object Disk {
    @Volatile var dir: File? = null
    const val FRESH = 24 * 3600_000L

    private fun file(key: String): File? = dir?.let { d -> File(d, "l_" + Integer.toHexString(key.hashCode()) + "_" + key.length + ".json") }

    suspend fun saveItems(key: String, items: List<Item>) = withContext(Dispatchers.IO) {
        val f = file(key) ?: return@withContext
        runCatching {
            val a = JSONArray()
            items.forEach { a.put(it.json()) }
            val tmp = File(f.path + ".tmp")
            tmp.writeText(a.toString())
            tmp.renameTo(f)
        }
    }

    /** the kept list and how old it is (ms), or null */
    suspend fun items(key: String): Pair<List<Item>, Long>? = withContext(Dispatchers.IO) {
        val f = file(key) ?: return@withContext null
        if (!f.exists()) return@withContext null
        runCatching {
            val a = JSONArray(f.readText())
            (0 until a.length()).map { Item.from(a.getJSONObject(it)) } to (System.currentTimeMillis() - f.lastModified())
        }.getOrNull()
    }

    suspend fun saveCats(key: String, cats: List<Category>) = withContext(Dispatchers.IO) {
        val f = file("c_$key") ?: return@withContext
        runCatching {
            val a = JSONArray()
            cats.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("n", it.count)) }
            f.writeText(a.toString())
        }
    }

    suspend fun cats(key: String): List<Category>? = withContext(Dispatchers.IO) {
        val f = file("c_$key") ?: return@withContext null
        if (!f.exists()) return@withContext null
        runCatching {
            val a = JSONArray(f.readText())
            (0 until a.length()).map { val o = a.getJSONObject(it); Category(o.optString("id"), o.optString("name"), o.optInt("n", -1)) }
        }.getOrNull()
    }

    /** a kept list younger than a day exists */
    fun has(key: String): Boolean = file(key)?.let { it.exists() && System.currentTimeMillis() - it.lastModified() < FRESH } ?: false

    fun clear() { dir?.listFiles()?.forEach { if (it.name.startsWith("l_")) it.delete() } }
}
