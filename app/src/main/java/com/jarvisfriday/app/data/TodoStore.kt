package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.TodoItem
import org.json.JSONArray
import org.json.JSONObject

class TodoStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getAll(): List<TodoItem> = synchronized(lock) {
        val raw = prefs.getString(KEY_TODOS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<TodoItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    TodoItem(
                        id = obj.optString("id"),
                        text = obj.optString("text"),
                        isDone = obj.optBoolean("isDone", false),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(text: String): TodoItem = synchronized(lock) {
        val item = TodoItem(text = text.trim())
        val list = getAll().toMutableList()
        list.add(0, item)
        saveInternal(list)
        item
    }

    fun toggle(id: String) = synchronized(lock) {
        val updated = getAll().map {
            if (it.id == id) it.copy(isDone = !it.isDone) else it
        }
        saveInternal(updated)
    }

    fun markDoneMatching(query: String): Boolean = synchronized(lock) {
        val q = query.trim().lowercase()
        var found = false
        val updated = getAll().map {
            if (!found && !it.isDone && it.text.lowercase().contains(q)) {
                found = true
                it.copy(isDone = true)
            } else {
                it
            }
        }
        if (found) saveInternal(updated)
        found
    }

    fun deleteById(id: String) = synchronized(lock) {
        saveInternal(getAll().filterNot { it.id == id })
    }

    private fun saveInternal(list: List<TodoItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("text", it.text)
                    .put("isDone", it.isDone)
                    .put("createdAt", it.createdAt)
            )
        }
        prefs.edit().putString(KEY_TODOS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_todo_store"
        private const val KEY_TODOS = "todos"
    }
}
