package com.jarvisfriday.app.data

import android.content.Context
import com.jarvisfriday.app.model.ExpenseItem
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class ExpenseStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun getAll(): List<ExpenseItem> = synchronized(lock) {
        val raw = prefs.getString(KEY_EXPENSES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<ExpenseItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    ExpenseItem(
                        id = obj.optString("id"),
                        amount = obj.optDouble("amount", 0.0),
                        description = obj.optString("description", "Expense"),
                        category = obj.optString("category", "General"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(amount: Double, description: String, category: String = "General"): ExpenseItem = synchronized(lock) {
        val item = ExpenseItem(
            amount = amount,
            description = description.trim().ifBlank { "Kharcha" },
            category = category.trim().ifBlank { "General" }
        )
        val list = getAll().toMutableList()
        list.add(0, item)
        saveInternal(list)
        item
    }

    fun deleteById(id: String) = synchronized(lock) {
        saveInternal(getAll().filterNot { it.id == id })
    }

    fun totalAllTime(): Double = getAll().sumOf { it.amount }

    fun totalToday(): Double {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val day = cal.get(Calendar.DAY_OF_YEAR)
        return getAll().filter {
            val itemCal = Calendar.getInstance().apply { timeInMillis = it.createdAt }
            itemCal.get(Calendar.YEAR) == year && itemCal.get(Calendar.DAY_OF_YEAR) == day
        }.sumOf { it.amount }
    }

    fun clearAll() = synchronized(lock) {
        prefs.edit().remove(KEY_EXPENSES).apply()
    }

    private fun saveInternal(list: List<ExpenseItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("amount", it.amount)
                    .put("description", it.description)
                    .put("category", it.category)
                    .put("createdAt", it.createdAt)
            )
        }
        prefs.edit().putString(KEY_EXPENSES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_friday_expense_store"
        private const val KEY_EXPENSES = "expenses"
    }
}
