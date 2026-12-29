package com.jarvisfriday.app.automation

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import com.jarvisfriday.app.model.CommandResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceController(private val context: Context) {
    private var torchEnabled = false

    fun tryHandle(rawInput: String): CommandResult? {
        val lower = rawInput.lowercase().trim()

        // Flashlight
        if (lower.contains("flashlight") || lower.contains("torch") || lower.contains("टॉर्च") || lower.contains("फ्लैशलाइट")) {
            val turnOn = lower.contains("on") || lower.contains("chalu") || lower.contains("jalao") || lower.contains("चालू") || lower.contains("जलाओ")
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("bujhao") || lower.contains("बंद")
            val target = when {
                turnOff -> false
                turnOn -> true
                else -> !torchEnabled
            }
            val ok = setTorch(target)
            return CommandResult(
                handled = true,
                reply = when {
                    !ok -> "Is phone par flashlight control available nahi hua."
                    target -> "Flashlight ON kar di!"
                    else -> "Flashlight OFF kar di!"
                }
            )
        }

        // Volume controls
        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("awaz") || lower.contains("आवाज") || lower.contains("वॉल्यूम")) {
            return handleVolume(lower)
        }

        // Wi-Fi / Bluetooth / Mobile Data / Brightness Panels
        if (lower.contains("mobile data") || lower.contains("cellular") || lower.contains("मोबाइल डेटा") || lower.contains("net panel")) {
            val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else {
                Settings.ACTION_DATA_ROAMING_SETTINGS
            }
            openSettingsIntent(action)
            return CommandResult(handled = true, reply = "Mobile Data panel khol diya!", launchedExternalApp = true)
        }

        if (lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("वाईफाई") || lower.contains("internet panel")) {
            val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_WIFI
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
            openSettingsIntent(action)
            return CommandResult(handled = true, reply = "Wi-Fi panel khol diya!", launchedExternalApp = true)
        }

        if (lower.contains("bluetooth") || lower.contains("ब्लूटूथ")) {
            openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS)
            return CommandResult(handled = true, reply = "Bluetooth settings khol di!", launchedExternalApp = true)
        }

        if (lower.contains("brightness") || lower.contains("रोशनी") || lower.contains("ब्राइटनेस")) {
            return handleBrightness(lower)
        }

        // Alarm
        if (lower.contains("alarm") || lower.contains("अलार्म")) {
            return handleAlarm(lower)
        }

        // Timer
        if ((lower.contains("timer") || lower.contains("टाइमर")) && !lower.contains("sleep timer")) {
            return handleTimer(lower)
        }

        // Media play / pause / next / prev
        if (lower.contains("pause") || lower.contains("music band") || lower.contains("gaana roko")) {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            return CommandResult(handled = true, reply = "Media pause kar diya.")
        }
        if (lower.contains("resume music") || lower.contains("play music") || lower.contains("gaana bajao") || lower == "play") {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            return CommandResult(handled = true, reply = "Media play kar diya.")
        }
        if (lower.contains("next song") || lower.contains("agla gaana")) {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            return CommandResult(handled = true, reply = "Agla gaana laga diya!")
        }
        if (lower.contains("previous song") || lower.contains("pichla gaana")) {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            return CommandResult(handled = true, reply = "Pichla gaana laga diya!")
        }

        // Battery % and temperature (°C)
        if (lower.contains("battery") || lower.contains("बैटरी")) {
            return CommandResult(handled = true, reply = getBatteryReport())
        }

        // Storage info
        if (lower.contains("storage") || lower.contains("memory space") || lower.contains("स्टोरेज")) {
            return CommandResult(handled = true, reply = getStorageReport())
        }

        // Network info
        if (lower.contains("network") || lower.contains("net status") || lower.contains("internet status") || lower.contains("नेटवर्क")) {
            return CommandResult(handled = true, reply = getNetworkReport())
        }

        // Time / Date
        if (lower.contains("time") || lower.contains("kitne baje") || lower.contains("samay") || lower.contains("समय") || lower.contains("कितने बजे")) {
            val timeStr = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
            return CommandResult(handled = true, reply = "Abhi $timeStr ho rahe hain.")
        }
        if (lower.contains("date") || lower.contains("aaj ki tarikh") || lower.contains("aaj kya din") || lower.contains("तारीख")) {
            val dateStr = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.US).format(Date())
            return CommandResult(handled = true, reply = "Aaj $dateStr hai.")
        }

        return null
    }

    private fun setTorch(enabled: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(cameraId, enabled)
            torchEnabled = enabled
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun handleVolume(lower: String): CommandResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percentMatch = Regex("""(\d{1,3})\s*%?""").find(lower)

        return when {
            lower.contains("mute") || lower.contains("zero") || lower.contains("band") -> {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                CommandResult(handled = true, reply = "Media volume mute kar diya.")
            }
            lower.contains("full") || lower.contains("max") -> {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, AudioManager.FLAG_SHOW_UI)
                CommandResult(handled = true, reply = "Media volume full kar diya!")
            }
            lower.contains("up") || lower.contains("badhao") || lower.contains("tez") || lower.contains("बढ़ाओ") -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                CommandResult(handled = true, reply = "Volume badha diya.")
            }
            lower.contains("down") || lower.contains("kam") || lower.contains("dheere") || lower.contains("कम") -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                CommandResult(handled = true, reply = "Volume kam kar diya.")
            }
            percentMatch != null -> {
                val pct = percentMatch.groupValues[1].toInt().coerceIn(0, 100)
                val target = ((maxVol * pct) / 100.0).toInt().coerceIn(0, maxVol)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
                CommandResult(handled = true, reply = "Media volume $pct% par set kar diya.")
            }
            else -> {
                val currentPct = ((am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100.0) / maxVol).toInt()
                CommandResult(handled = true, reply = "Abhi media volume $currentPct% hai.")
            }
        }
    }

    private fun handleAlarm(lower: String): CommandResult {
        val timeMatch = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm|baje)?""").find(lower)
        val hourRaw = timeMatch?.groupValues?.get(1)?.toIntOrNull()
        val minute = timeMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
        val mer = timeMatch?.groupValues?.get(3).orEmpty()

        val hour = if (hourRaw != null) {
            when {
                mer == "pm" && hourRaw in 1..11 -> hourRaw + 12
                mer == "am" && hourRaw == 12 -> 0
                else -> hourRaw.coerceIn(0, 23)
            }
        } else {
            7
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis & Friday Alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult(
                handled = true,
                reply = String.format(Locale.US, "%02d:%02d ka alarm set karne ke liye Clock open kar diya!", hour, minute),
                launchedExternalApp = true
            )
        } catch (_: Exception) {
            CommandResult(handled = true, reply = "Alarm app available nahi mila.")
        }
    }

    private fun handleBrightness(lower: String): CommandResult {
        val up = lower.contains("up") || lower.contains("badhao") || lower.contains("jyada") || lower.contains("full") || lower.contains("बढ़ाओ")
        val down = lower.contains("down") || lower.contains("kam") || lower.contains("low") || lower.contains("कम")

        if (Settings.System.canWrite(context)) {
            try {
                val cr = context.contentResolver
                val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128)
                val target = when {
                    up -> (cur + 64).coerceAtMost(255)
                    down -> (cur - 64).coerceAtLeast(10)
                    else -> cur
                }
                if (up || down) {
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, target)
                    val pct = (target * 100) / 255
                    return CommandResult(handled = true, reply = "Brightness $pct% par set kar di!")
                }
            } catch (_: Exception) {
            }
        }
        openSettingsIntent(Settings.ACTION_DISPLAY_SETTINGS)
        return CommandResult(handled = true, reply = "Brightness/Display panel khol diya!", launchedExternalApp = true)
    }

    private fun handleTimer(lower: String): CommandResult {
        val numMatch = Regex("""(\d+)\s*(min|minute|minutes|sec|second|seconds|hr|hour|hours|घंटा|मिनट)?""").find(lower)
        val value = numMatch?.groupValues?.get(1)?.toIntOrNull() ?: 5
        val unit = numMatch?.groupValues?.get(2).orEmpty()

        val seconds = when {
            unit.startsWith("sec") -> value
            unit.startsWith("hr") || unit.startsWith("hour") || unit.contains("घंटा") -> value * 3600
            else -> value * 60
        }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Jarvis & Friday Timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult(
                handled = true,
                reply = "$seconds seconds ka timer start kar raha hoon!",
                launchedExternalApp = true
            )
        } catch (_: Exception) {
            CommandResult(handled = true, reply = "Timer app open nahi ho paaya.")
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun openSettingsIntent(action: String) {
        try {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun getBatteryReport(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return "Battery info nahi mil paayi."
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (scale > 0) (level * 100) / scale else level
        val tempRaw = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val tempC = tempRaw / 10.0
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val stateText = if (charging) "charging par hai" else "discharging hai"
        return String.format(Locale.US, "Battery %d%% hai (%s) aur temperature %.1f°C hai.", pct, stateText, tempC)
    }

    private fun getStorageReport(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        val totalGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "Storage mein %.1f GB free hai out of %.1f GB.", freeGb, totalGb)
    }

    private fun getNetworkReport(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return "Abhi koi internet connection nahi hai."
        val caps = cm.getNetworkCapabilities(network) ?: return "Network capabilities unavailable."
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Phone Wi-Fi se connected hai aur online hai."
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Phone Mobile Data se connected hai aur online hai."
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Phone Ethernet se connected hai."
            else -> "Internet connected hai."
        }
    }
}
