package com.jarvisfriday.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

class CurrencyClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun convert(amount: Double, fromCode: String, toCode: String): String =
        withContext(Dispatchers.IO) {
            val from = fromCode.uppercase(Locale.US)
            val to = toCode.uppercase(Locale.US)
            try {
                val request = Request.Builder()
                    .url("https://open.er-api.com/v6/latest/$from")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext "Currency rate abhi fetch nahi ho paaya."
                    }
                    val json = JSONObject(response.body?.string().orEmpty())
                    val rates = json.optJSONObject("rates")
                        ?: return@withContext "Currency rates unavailable hain."
                    if (!rates.has(to)) {
                        return@withContext "$to currency code nahi mila."
                    }
                    val rate = rates.getDouble(to)
                    val converted = amount * rate
                    val amtStr = String.format(Locale.US, "%.2f", amount)
                    val resStr = String.format(Locale.US, "%.2f", converted)
                    val rateStr = String.format(Locale.US, "%.4f", rate)
                    "$amtStr $from = $resStr $to (1 $from = $rateStr $to)."
                }
            } catch (_: Exception) {
                "Live currency rate abhi nahi mil raha, internet check kar lo."
            }
        }
}
