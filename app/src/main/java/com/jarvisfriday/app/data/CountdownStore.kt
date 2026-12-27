package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.CountdownItem
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class CountdownStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getAll(): List<CountdownItem> = synchronized(lock) {
        val raw = prefs.getString(KEY_COUNTDOWNS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<CountdownItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    CountdownItem(
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        targetEpochMillis = obj.optLong("targetEpochMillis", System.currentTimeMillis())
                    )
                )
            }
            list.sortedBy { it.targetEpochMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(title: String, targetEpochMillis: Long): CountdownItem = synchronized(lock) {
        val item = CountdownItem(title = title.trim(), targetEpochMillis = targetEpochMillis)
        val list = getAll().toMutableList()
        list.add(item)
        saveInternal(list)
        item
    }

    fun deleteById(id: String) = synchronized(lock) {
        saveInternal(getAll().filterNot { it.id == id })
    }

    fun daysRemaining(item: CountdownItem): Long {
        val diff = item.targetEpochMillis - System.currentTimeMillis()
        return TimeUnit.MILLISECONDS.toDays(diff)
    }

    private fun saveInternal(list: List<CountdownItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("targetEpochMillis", it.targetEpochMillis)
            )
        }
        prefs.edit().putString(KEY_COUNTDOWNS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_countdown_store"
        private const val KEY_COUNTDOWNS = "countdowns"
    }
}
