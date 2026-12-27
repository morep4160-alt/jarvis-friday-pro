package com.jarvisfriday.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WeatherClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchWeather(city: String = "Bhopal"): String = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(city.trim().ifBlank { "Bhopal" }, "UTF-8")
            val request = Request.Builder()
                .url("https://wttr.in/$encoded?format=j1")
                .addHeader("User-Agent", "JarvisFridayAndroid/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext "$city ka mausam abhi fetch nahi ho paaya."
                }
                val json = JSONObject(response.body?.string().orEmpty())
                val current = json.getJSONArray("current_condition").getJSONObject(0)
                val tempC = current.optString("temp_C", "--")
                val feelsLike = current.optString("FeelsLikeC", tempC)
                val humidity = current.optString("humidity", "--")
                val desc = current.optJSONArray("weatherDesc")
                    ?.optJSONObject(0)
                    ?.optString("value")
                    .orEmpty()
                "$city mein abhi $tempC°C hai ($desc), feels like $feelsLike°C, aur humidity $humidity% hai."
            }
        } catch (_: Exception) {
            "$city ka live mausam abhi nahi mil raha, internet check kar lo."
        }
    }
}
