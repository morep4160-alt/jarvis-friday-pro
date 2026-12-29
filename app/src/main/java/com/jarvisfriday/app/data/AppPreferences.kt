package com.jarvisfriday.app.data

import android.content.Context
import android.content.SharedPreferences
import com.jarvisfriday.app.model.Persona

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var activePersona: Persona
        get() = Persona.fromMode(prefs.getString(KEY_PERSONA, Persona.JARVIS.apiMode))
        set(value) = prefs.edit().putString(KEY_PERSONA, value.apiMode).apply()

    var phoneControlEnabled: Boolean
        get() = prefs.getBoolean(KEY_PHONE_CONTROL_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_PHONE_CONTROL_ENABLED, value).apply()

    var groqApiKey: String
        get() = prefs.getString(KEY_GROQ_API_KEY, "")?.trim().orEmpty()
        set(value) = prefs.edit().putString(KEY_GROQ_API_KEY, value.trim()).apply()

    var emergencyContact: String
        get() = prefs.getString(KEY_EMERGENCY_CONTACT, "")?.trim().orEmpty()
        set(value) = prefs.edit().putString(KEY_EMERGENCY_CONTACT, value.trim()).apply()

    var shakeToWakeEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHAKE_TO_WAKE, true)
        set(value) = prefs.edit().putBoolean(KEY_SHAKE_TO_WAKE, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var batteryAlertsEnabled: Boolean
        get() = prefs.getBoolean(KEY_BATTERY_ALERTS, true)
        set(value) = prefs.edit().putBoolean(KEY_BATTERY_ALERTS, value).apply()

    var continuousHandsFree: Boolean
        get() = prefs.getBoolean(KEY_CONTINUOUS_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_CONTINUOUS_MODE, value).apply()

    var requireWhatsAppSendConfirm: Boolean
        get() = prefs.getBoolean(KEY_WA_SEND_CONFIRM, true)
        set(value) = prefs.edit().putBoolean(KEY_WA_SEND_CONFIRM, value).apply()

    var autoOrbOnAppLaunch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ORB_LAUNCH, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ORB_LAUNCH, value).apply()

    var lastBatteryAlertTag: String
        get() = prefs.getString(KEY_LAST_BATTERY_ALERT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LAST_BATTERY_ALERT, value).apply()

    var weatherCity: String
        get() = prefs.getString(KEY_WEATHER_CITY, "Bhopal")?.ifBlank { "Bhopal" } ?: "Bhopal"
        set(value) = prefs.edit().putString(KEY_WEATHER_CITY, value.trim().ifBlank { "Bhopal" }).apply()

    companion object {
        private const val PREFS_NAME = "jarvis_friday_prefs"
        private const val KEY_PERSONA = "active_persona"
        private const val KEY_PHONE_CONTROL_ENABLED = "phone_control_enabled"
        private const val KEY_GROQ_API_KEY = "groq_api_key"
        private const val KEY_EMERGENCY_CONTACT = "emergency_contact"
        private const val KEY_SHAKE_TO_WAKE = "shake_to_wake"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_BATTERY_ALERTS = "battery_alerts"
        private const val KEY_CONTINUOUS_MODE = "continuous_mode"
        private const val KEY_WA_SEND_CONFIRM = "require_wa_send_confirm"
        private const val KEY_AUTO_ORB_LAUNCH = "auto_orb_launch"
        private const val KEY_LAST_BATTERY_ALERT = "last_battery_alert"
        private const val KEY_WEATHER_CITY = "weather_city"
    }
}
