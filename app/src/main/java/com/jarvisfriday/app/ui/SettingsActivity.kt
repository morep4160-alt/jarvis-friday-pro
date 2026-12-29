package com.jarvisfriday.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.data.ChatHistoryStore
import com.jarvisfriday.app.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: AppPreferences
    private lateinit var chatStore: ChatHistoryStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = AppPreferences(this)
        chatStore = ChatHistoryStore(this)

        binding.btnBack.setOnClickListener { finish() }

        // Load saved values
        binding.etGroqKey.setText(prefs.groqApiKey)
        binding.etEmergencyContact.setText(prefs.emergencyContact)
        binding.switchShakeWake.isChecked = prefs.shakeToWakeEnabled
        binding.switchKeepScreenOn.isChecked = prefs.keepScreenOn
        binding.switchBatteryAlerts.isChecked = prefs.batteryAlertsEnabled
        binding.switchWaConfirm.isChecked = prefs.requireWhatsAppSendConfirm
        binding.switchHandsFree.isChecked = prefs.continuousHandsFree
        binding.switchPhoneControl.isChecked = prefs.phoneControlEnabled

        binding.btnSaveSettings.setOnClickListener {
            prefs.groqApiKey = binding.etGroqKey.text?.toString().orEmpty()
            prefs.emergencyContact = binding.etEmergencyContact.text?.toString().orEmpty()
            prefs.shakeToWakeEnabled = binding.switchShakeWake.isChecked
            prefs.keepScreenOn = binding.switchKeepScreenOn.isChecked
            prefs.batteryAlertsEnabled = binding.switchBatteryAlerts.isChecked
            prefs.requireWhatsAppSendConfirm = binding.switchWaConfirm.isChecked
            prefs.continuousHandsFree = binding.switchHandsFree.isChecked
            val pcEnabled = binding.switchPhoneControl.isChecked
            prefs.phoneControlEnabled = pcEnabled
            if (!pcEnabled) {
                com.jarvisfriday.app.automation.JarvisAccessibilityService.instance?.cancelActiveAgent("Phone Control band kar diya.")
                com.jarvisfriday.app.automation.ConversationTaskManager.clearAll()
            }
            if (com.jarvisfriday.app.service.FloatingJarvisService.isRunning) {
                val sync = Intent(this, com.jarvisfriday.app.service.FloatingJarvisService::class.java).apply {
                    action = com.jarvisfriday.app.service.FloatingJarvisService.ACTION_SYNC_HANDS_FREE
                }
                startService(sync)
            }
            Toast.makeText(this, "Settings saved!", Toast.LENGTH_SHORT).show()
        }

        binding.btnAllMemories.setOnClickListener {
            startActivity(Intent(this, MemoriesActivity::class.java))
        }

        binding.btnDashboard.setOnClickListener {
            startActivity(Intent(this, DashboardActivity::class.java))
        }

        binding.btnPowerButtonWake.setOnClickListener {
            PermissionHelper.openDefaultAssistantSettings(this)
        }

        binding.btnAccessibility.setOnClickListener {
            PermissionHelper.openAccessibilitySettings(this)
        }

        binding.btnRestrictedSettings.setOnClickListener {
            Toast.makeText(
                this,
                "App Info mein upar 3-dots dabao -> 'Allow restricted settings'",
                Toast.LENGTH_LONG
            ).show()
            PermissionHelper.openAppInfoForRestrictedSettings(this)
        }

        binding.btnOverlayPermission.setOnClickListener {
            PermissionHelper.openOverlaySettings(this)
        }

        binding.btnClearChat.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear Chat History?")
                .setMessage("Saari conversations delete ho jayengi. Memories safe rahengi.")
                .setPositiveButton("Clear") { _, _ ->
                    chatStore.clear()
                    Toast.makeText(this, "Chat history cleared", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        val accStatus = if (PermissionHelper.isAccessibilityEnabled(this)) "ON" else "OFF"
        val orbStatus = if (PermissionHelper.hasOverlayPermission(this)) "ON" else "OFF"
        binding.tvAccStatus.text = "Accessibility: $accStatus"
        binding.tvOverlayStatus.text = "Edge Orb Overlay: $orbStatus"
    }
}
