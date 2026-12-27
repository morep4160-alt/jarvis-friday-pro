package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.MemoryEntry
import org.json.JSONArray
import org.json.JSONObject

class MemoryStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getAll(): List<MemoryEntry> = synchronized(lock) {
        val raw = prefs.getString(KEY_MEMORIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<MemoryEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val fact = obj.optString("fact").trim()
                if (fact.isNotEmpty()) {
                    list.add(
                        MemoryEntry(
                            id = obj.optString("id"),
                            fact = fact,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(fact: String): MemoryEntry = synchronized(lock) {
        val cleanFact = fact.trim()
        val list = getAll().toMutableList()
        val existing = list.firstOrNull { it.fact.equals(cleanFact, ignoreCase = true) }
        if (existing != null) return existing
        val entry = MemoryEntry(fact = cleanFact)
        list.add(0, entry)
        saveInternal(list.take(MAX_MEMORIES))
        entry
    }

    fun deleteById(id: String) = synchronized(lock) {
        val list = getAll().filterNot { it.id == id }
        saveInternal(list)
    }

    fun forgetMatching(query: String): Int = synchronized(lock) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val current = getAll()
        val remaining = current.filterNot { it.fact.lowercase().contains(q) }
        val removed = current.size - remaining.size
        if (removed > 0) saveInternal(remaining)
        removed
    }

    fun clearAll() = synchronized(lock) {
        prefs.edit().remove(KEY_MEMORIES).apply()
    }

    fun buildPromptContext(): String {
        val items = getAll().take(20)
        if (items.isEmpty()) return ""
        return buildString {
            append("User memories to keep in mind:\n")
            items.forEach { append("- ").append(it.fact).append("\n") }
        }
    }

    private fun saveInternal(list: List<MemoryEntry>) {
        val arr = JSONArray()
        for (entry in list) {
            arr.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("fact", entry.fact)
                    .put("createdAt", entry.createdAt)
            )
        }
        prefs.edit().putString(KEY_MEMORIES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_memory_store"
        private const val KEY_MEMORIES = "memories"
        private const val MAX_MEMORIES = 100
    }
}
