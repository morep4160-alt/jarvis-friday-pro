package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.NoteItem
import org.json.JSONArray
import org.json.JSONObject

class NotesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getAll(): List<NoteItem> = synchronized(lock) {
        val raw = prefs.getString(KEY_NOTES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<NoteItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    NoteItem(
                        id = obj.optString("id"),
                        title = obj.optString("title", "Note"),
                        content = obj.optString("content"),
                        isScript = obj.optBoolean("isScript", false),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(title: String, content: String, isScript: Boolean = false): NoteItem = synchronized(lock) {
        val item = NoteItem(
            title = title.trim().ifBlank { if (isScript) "Script" else "Voice Note" },
            content = content.trim(),
            isScript = isScript
        )
        val list = getAll().toMutableList()
        list.add(0, item)
        saveInternal(list)
        item
    }

    fun deleteById(id: String) = synchronized(lock) {
        saveInternal(getAll().filterNot { it.id == id })
    }

    private fun saveInternal(list: List<NoteItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("content", it.content)
                    .put("isScript", it.isScript)
                    .put("createdAt", it.createdAt)
            )
        }
        prefs.edit().putString(KEY_NOTES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_notes_store"
        private const val KEY_NOTES = "notes"
    }
}
