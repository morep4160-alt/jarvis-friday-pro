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

class GroqApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun chat(
        apiKey: String,
        message: String,
        persona: Persona,
        history: List<Pair<String, String>>,
        memoryContext: String
    ): AiReply = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext AiReply(text = "", success = false, errorMessage = "Missing API key")
        }
        try {
            val messages = JSONArray()
            messages.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", PromptSanitizer.buildPersonaSystemPrompt(persona, memoryContext))
            )

            history.takeLast(10).forEach { (role, content) ->
                messages.put(
                    JSONObject()
                        .put("role", if (role == "user") "user" else "assistant")
                        .put("content", content)
                )
            }
            messages.put(JSONObject().put("role", "user").put("content", message))

            val payload = JSONObject()
                .put("model", MODEL_NAME)
                .put("reasoning_effort", "low")
                .put("messages", messages)
                .put("temperature", 0.7)
                .put("max_tokens", 512)

            val request = Request.Builder()
                .url(GROQ_URL)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AiReply(
                        text = "",
                        success = false,
                        errorMessage = "Groq error (${response.code})"
                    )
                }

                val json = JSONObject(rawBody)
                val choices = json.optJSONArray("choices")
                val rawReply = choices?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
                val cleanReply = PromptSanitizer.cleanReply(rawReply)

                if (cleanReply.isBlank()) {
                    AiReply(text = "", success = false, errorMessage = "Empty response")
                } else {
                    AiReply(text = cleanReply, audioBase64 = null, success = true)
                }
            }
        } catch (e: Exception) {
            AiReply(
                text = "",
                success = false,
                errorMessage = e.localizedMessage ?: "Groq network error"
            )
        }
    }

    companion object {
        private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
        const val MODEL_NAME = "openai/gpt-oss-120b"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
