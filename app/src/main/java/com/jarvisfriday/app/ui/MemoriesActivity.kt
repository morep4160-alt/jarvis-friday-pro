package com.jarvisfriday.app.ui

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.jarvisfriday.app.data.MemoryStore
import com.jarvisfriday.app.databinding.ActivityMemoriesBinding

class MemoriesActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMemoriesBinding
    private lateinit var memoryStore: MemoryStore
    private lateinit var adapter: MemoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMemoriesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        memoryStore = MemoryStore(this)
        binding.btnBack.setOnClickListener { finish() }

        adapter = MemoryAdapter { entry ->
            memoryStore.deleteById(entry.id)
            reload()
        }
        binding.rvMemories.layoutManager = LinearLayoutManager(this)
        binding.rvMemories.adapter = adapter

        binding.btnAddMemory.setOnClickListener { showAddDialog() }
        binding.btnClearAllMemories.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear all memories?")
                .setMessage("Sabhi saved long-term memories delete ho jayengi.")
                .setPositiveButton("Delete All") { _, _ ->
                    memoryStore.clearAll()
                    reload()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        reload()
    }

    private fun showAddDialog() {
        val input = EditText(this).apply {
            hint = "Example: Mera naam Pawan hai"
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("Add Memory")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val text = input.text?.toString()?.trim().orEmpty()
                if (text.isNotBlank()) {
                    memoryStore.add(text)
                    reload()
                    Toast.makeText(this, "Memory saved!", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun reload() {
        val list = memoryStore.getAll()
        adapter.submitList(list)
        binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }
}
