package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.ChatMessage
import com.jarvisfriday.app.model.Persona
import org.json.JSONArray
import org.json.JSONObject

class ChatHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getMessages(): List<ChatMessage> = synchronized(lock) {
        val raw = prefs.getString(KEY_MESSAGES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<ChatMessage>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    ChatMessage(
                        id = obj.optString("id"),
                        role = obj.optString("role", "assistant"),
                        content = obj.optString("content"),
                        persona = Persona.fromMode(obj.optString("persona", Persona.JARVIS.apiMode)),
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addMessage(message: ChatMessage) = synchronized(lock) {
        val list = getMessages().toMutableList()
        list.add(message)
        val trimmed = if (list.size > MAX_MESSAGES) list.takeLast(MAX_MESSAGES) else list
        saveInternal(trimmed)
    }

    fun getRecentApiHistory(limit: Int = 12): List<Pair<String, String>> {
        return getMessages()
            .takeLast(limit)
            .map { it.role to it.content }
    }

    fun clear() = synchronized(lock) {
        prefs.edit().remove(KEY_MESSAGES).apply()
    }

    private fun saveInternal(list: List<ChatMessage>) {
        val arr = JSONArray()
        for (msg in list) {
            val obj = JSONObject()
                .put("id", msg.id)
                .put("role", msg.role)
                .put("content", msg.content)
                .put("persona", msg.persona.apiMode)
                .put("timestamp", msg.timestamp)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_chat_store"
        private const val KEY_MESSAGES = "chat_messages"
        private const val MAX_MESSAGES = 120
    }
}
