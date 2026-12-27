package com.jarvisfriday.app.data

import android.content.Context
import java.util.Locale

class SmartDataExporter(context: Context) {
    private val notesStore = NotesStore(context)
    private val expenseStore = ExpenseStore(context)
    private val todoStore = TodoStore(context)
    private val habitStore = HabitStore(context)
    private val countdownStore = CountdownStore(context)

    fun buildBriefSummary(): String {
        val openTodos = todoStore.getAll().count { !it.isDone }
        val todaySpend = String.format(Locale.US, "%.0f", expenseStore.totalToday())
        val notesCount = notesStore.getAll().size
        val topHabit = habitStore.getAll().maxByOrNull { it.streak }
        val nextCountdown = countdownStore.getAll().firstOrNull {
            countdownStore.daysRemaining(it) >= 0
        }

        return buildString {
            append("Aaj ka kharcha ₹$todaySpend hai. ")
            append("$openTodos pending kaam hain aur $notesCount saved notes hain. ")
            if (topHabit != null && topHabit.streak > 0) {
                append("Best habit streak: ${topHabit.name} (${topHabit.streak} din). ")
            }
            if (nextCountdown != null) {
                append("${nextCountdown.title} mein ${countdownStore.daysRemaining(nextCountdown)} din bache hain.")
            }
        }.trim()
    }
}
