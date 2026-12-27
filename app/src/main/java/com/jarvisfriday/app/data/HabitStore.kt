package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.HabitItem
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class HabitStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun getAll(): List<HabitItem> = synchronized(lock) {
        val raw = prefs.getString(KEY_HABITS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<HabitItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    HabitItem(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        streak = obj.optInt("streak", 0),
                        lastCompletedDate = obj.optString("lastCompletedDate")
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun checkIn(nameOrId: String): HabitItem = synchronized(lock) {
        val today = fmt.format(Calendar.getInstance().time)
        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterday = fmt.format(yesterdayCal.time)

        val list = getAll().toMutableList()
        val idx = list.indexOfFirst {
            it.id == nameOrId || it.name.equals(nameOrId.trim(), ignoreCase = true) ||
                it.name.lowercase().contains(nameOrId.trim().lowercase())
        }

        val updated = if (idx >= 0) {
            val current = list[idx]
            val newStreak = when (current.lastCompletedDate) {
                today -> current.streak
                yesterday -> current.streak + 1
                else -> 1
            }
            val item = current.copy(streak = newStreak, lastCompletedDate = today)
            list[idx] = item
            item
        } else {
            val item = HabitItem(name = nameOrId.trim(), streak = 1, lastCompletedDate = today)
            list.add(0, item)
            item
        }

        saveInternal(list)
        updated
    }

    fun addHabit(name: String): HabitItem = synchronized(lock) {
        val item = HabitItem(name = name.trim(), streak = 0, lastCompletedDate = "")
        val list = getAll().toMutableList()
        list.add(0, item)
        saveInternal(list)
        item
    }

    fun deleteById(id: String) = synchronized(lock) {
        saveInternal(getAll().filterNot { it.id == id })
    }

    private fun saveInternal(list: List<HabitItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("streak", it.streak)
                    .put("lastCompletedDate", it.lastCompletedDate)
            )
        }
        prefs.edit().putString(KEY_HABITS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_habit_store"
        private const val KEY_HABITS = "habits"
    }
}
