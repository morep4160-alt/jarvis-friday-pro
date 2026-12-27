package com.jarvisfriday.app.ai

import com.jarvisfriday.app.model.AiReply
import com.jarvisfriday.app.model.Persona
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ModalApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun chat(
        message: String,
        persona: Persona,
        history: List<Pair<String, String>>,
        memoryContext: String
    ): AiReply = withContext(Dispatchers.IO) {
        try {
            val enrichedMessage = if (memoryContext.isNotBlank()) {
                "[Context]\n$memoryContext\n\nUser: $message"
            } else {
                message
            }

            val historyArray = JSONArray()
            history.takeLast(10).forEach { (role, content) ->
                historyArray.put(
                    JSONObject()
                        .put("role", if (role == "user") "user" else "assistant")
                        .put("content", content)
                )
            }

            val payload = JSONObject()
                .put("message", enrichedMessage)
                .put("mode", persona.apiMode)
                .put("history", historyArray)

            val requestBody = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
            val request = Request.Builder()
                .url(ENDPOINT_URL)
                .post(requestBody)
                .addHeader("Content-Type", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AiReply(
                        text = "",
                        success = false,
                        errorMessage = "Server error (${response.code})"
                    )
                }

                val json = JSONObject(rawBody)
                val rawReply = json.optString("reply").ifBlank { json.optString("response") }
                val cleanReply = PromptSanitizer.cleanReply(rawReply)
                val audioB64 = json.optString("audio_b64").takeIf { it.isNotBlank() && it != "null" }

                if (cleanReply.isBlank()) {
                    AiReply(text = "", success = false, errorMessage = "Empty reply from server")
                } else {
                    AiReply(text = cleanReply, audioBase64 = audioB64, success = true)
                }
            }
        } catch (e: Exception) {
            AiReply(
                text = "",
                success = false,
                errorMessage = e.localizedMessage ?: "Network error"
            )
        }
    }

    companion object {
        const val ENDPOINT_URL = "https://morep4160-alt--jarvis-friday-live-api.us-east.modal.run/chat"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
