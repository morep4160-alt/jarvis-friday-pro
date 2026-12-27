package com.jarvisfriday.app.ui

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.tabs.TabLayout
import com.jarvisfriday.app.data.CountdownStore
import com.jarvisfriday.app.data.ExpenseStore
import com.jarvisfriday.app.data.HabitStore
import com.jarvisfriday.app.data.NotesStore
import com.jarvisfriday.app.data.TodoStore
import com.jarvisfriday.app.databinding.ActivityDashboardBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DashboardActivity : AppCompatActivity() {
    private lateinit var binding: ActivityDashboardBinding
    private lateinit var notesStore: NotesStore
    private lateinit var expenseStore: ExpenseStore
    private lateinit var todoStore: TodoStore
    private lateinit var habitStore: HabitStore
    private lateinit var countdownStore: CountdownStore
    private lateinit var adapter: DashboardItemAdapter

    private var activeTab = 0
    private val dateFmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        notesStore = NotesStore(this)
        expenseStore = ExpenseStore(this)
        todoStore = TodoStore(this)
        habitStore = HabitStore(this)
        countdownStore = CountdownStore(this)

        binding.btnBack.setOnClickListener { finish() }

        adapter = DashboardItemAdapter(
            onItemClick = { row -> handleRowClick(row.id) },
            onDeleteClick = { row -> handleDeleteClick(row.id) }
        )
        binding.rvDashboard.layoutManager = LinearLayoutManager(this)
        binding.rvDashboard.adapter = adapter

        listOf("Notes", "Expenses", "To-Do", "Habits", "Countdown").forEach { title ->
            binding.tabLayout.addTab(binding.tabLayout.newTab().setText(title))
        }
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                activeTab = tab?.position ?: 0
                reload()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) = Unit
            override fun onTabReselected(tab: TabLayout.Tab?) = Unit
        })

        binding.btnAddItem.setOnClickListener { showAddDialogForTab() }
        reload()
    }

    private fun reload() {
        val rows = when (activeTab) {
            0 -> {
                binding.tvSummary.text = "Saved Voice Notes & Scripts (${notesStore.getAll().size})"
                notesStore.getAll().map {
                    DashboardItemAdapter.RowItem(
                        id = it.id,
                        title = if (it.isScript) "[Script] ${it.title}" else it.title,
                        subtitle = it.content
                    )
                }
            }
            1 -> {
                val today = String.format(Locale.US, "%.0f", expenseStore.totalToday())
                val total = String.format(Locale.US, "%.0f", expenseStore.totalAllTime())
                binding.tvSummary.text = "Aaj: ₹$today  •  Total Kharcha: ₹$total"
                expenseStore.getAll().map {
                    DashboardItemAdapter.RowItem(
                        id = it.id,
                        title = "₹${String.format(Locale.US, "%.0f", it.amount)} — ${it.description}",
                        subtitle = "${it.category} • ${dateFmt.format(Date(it.createdAt))}"
                    )
                }
            }
            2 -> {
                val pending = todoStore.getAll().count { !it.isDone }
                binding.tvSummary.text = "Pending To-Do / Shopping: $pending (tap to toggle)"
                todoStore.getAll().map {
                    DashboardItemAdapter.RowItem(
                        id = it.id,
                        title = if (it.isDone) "✓ ${it.text}" else "○ ${it.text}",
                        subtitle = if (it.isDone) "Completed" else "Pending",
                        isHighlighted = it.isDone
                    )
                }
            }
            3 -> {
                binding.tvSummary.text = "Daily Habit Streaks (tap habit to check in today)"
                habitStore.getAll().map {
                    DashboardItemAdapter.RowItem(
                        id = it.id,
                        title = "${it.name} — ${it.streak} day streak",
                        subtitle = if (it.lastCompletedDate.isBlank()) "Not checked in yet" else "Last: ${it.lastCompletedDate}"
                    )
                }
            }
            else -> {
                binding.tvSummary.text = "Countdown Days Tracker"
                countdownStore.getAll().map {
                    val days = countdownStore.daysRemaining(it)
                    val targetStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(it.targetEpochMillis))
                    DashboardItemAdapter.RowItem(
                        id = it.id,
                        title = "${it.title} — ${if (days >= 0) "$days days left" else "${-days} days ago"}",
                        subtitle = "Target: $targetStr"
                    )
                }
            }
        }
        adapter.submitList(rows)
        binding.tvEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun handleRowClick(id: String) {
        when (activeTab) {
            2 -> {
                todoStore.toggle(id)
                reload()
            }
            3 -> {
                val updated = habitStore.checkIn(id)
                Toast.makeText(this, "${updated.name}: ${updated.streak} din streak!", Toast.LENGTH_SHORT).show()
                reload()
            }
        }
    }

    private fun handleDeleteClick(id: String) {
        when (activeTab) {
            0 -> notesStore.deleteById(id)
            1 -> expenseStore.deleteById(id)
            2 -> todoStore.deleteById(id)
            3 -> habitStore.deleteById(id)
            else -> countdownStore.deleteById(id)
        }
        reload()
    }

    private fun showAddDialogForTab() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val first = EditText(this)
        val second = EditText(this)

        when (activeTab) {
            0 -> {
                first.hint = "Note / Script title"
                second.hint = "Content"
                layout.addView(first)
                layout.addView(second)
            }
            1 -> {
                first.hint = "Amount in ₹ (e.g. 250)"
                first.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                second.hint = "Description (e.g. Chai / Travel)"
                layout.addView(first)
                layout.addView(second)
            }
            2 -> {
                first.hint = "To-Do / Shopping item"
                layout.addView(first)
            }
            3 -> {
                first.hint = "Habit name (e.g. Workout / Reading)"
                layout.addView(first)
            }
            else -> {
                first.hint = "Event title (e.g. Birthday / Exam)"
                second.hint = "Days from today (e.g. 30)"
                second.inputType = android.text.InputType.TYPE_CLASS_NUMBER
                layout.addView(first)
                layout.addView(second)
            }
        }

        AlertDialog.Builder(this)
            .setTitle("Add Item")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val v1 = first.text?.toString()?.trim().orEmpty()
                val v2 = second.text?.toString()?.trim().orEmpty()
                if (v1.isBlank()) return@setPositiveButton
                when (activeTab) {
                    0 -> notesStore.add(v1, v2.ifBlank { v1 }, isScript = false)
                    1 -> {
                        val amt = v1.toDoubleOrNull() ?: return@setPositiveButton
                        expenseStore.add(amt, v2.ifBlank { "Kharcha" })
                    }
                    2 -> todoStore.add(v1)
                    3 -> habitStore.addHabit(v1)
                    else -> {
                        val days = v2.toIntOrNull() ?: 7
                        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, days) }
                        countdownStore.add(v1, cal.timeInMillis)
                    }
                }
                reload()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
