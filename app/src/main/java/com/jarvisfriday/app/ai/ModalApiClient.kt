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
            val systemHint = PromptSanitizer.buildPersonaSystemPrompt(persona, memoryContext)
            val enrichedMessage = "$systemHint\n\nUser: $message"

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

    suspend fun decideAgentAction(
        goal: String,
        currentApp: String,
        stepIndex: Int,
        screenNodesJson: String,
        lastActions: List<String>,
        persona: Persona
    ): com.jarvisfriday.app.model.AgentAction = withContext(Dispatchers.IO) {
        val prompt = """
            You are Jarvis & Friday (${persona.displayName}), an autonomous Android phone-control agent.
            NEVER give manual tutorials (NEVER say "khud kholo", "search karo", or "send dabao").
            NEVER claim an app was opened ("Camera khul gaya" / "Instagram khul gaya") unless you actually return act="open_app" and verify it in last_actions.
            Respond with ONLY ONE single-line JSON object matching one of:
            {"act":"open_app","target":"<app name>","say":"<short>"}
            {"act":"close_app","say":"<short>"}
            {"act":"click","node_id":<int>,"say":"<short>"}
            {"act":"type","node_id":<int>,"text":"<text>","submit":true,"say":"<short>"}
            {"act":"scroll","direction":"down","say":"<short>"}
            {"act":"nav","target":"home|back|recents|notifications","say":"<short>"}
            {"act":"done","say":"<short honest Hinglish confirmation>"}
            {"act":"ask","say":"<short question only if truly ambiguous>"}
            {"act":"chat","say":"<short natural Hinglish reply, zero emojis>"}
            Strict rules:
            - Never tap/type on password, PIN, OTP, or UPI payment fields. Use "ask" if login/payment/PIN is needed.
            - For Play Store installs: open Play Store, click Search, type app name, open matching app, click Install/Download.
            - ZERO emojis, ZERO markdown, short Hinglish "say".

            State JSON:
            {"goal":${JSONObject.quote(goal)},"current_app":${JSONObject.quote(currentApp)},"step_index":$stepIndex,"last_actions":${JSONArray(lastActions)},"screen_nodes":$screenNodesJson}
        """.trimIndent()

        val reply = chat(
            message = prompt,
            persona = persona,
            history = emptyList(),
            memoryContext = ""
        )
        if (!reply.success) {
            com.jarvisfriday.app.model.AgentAction(
                act = "done",
                say = "Network busy hai, ek baar phir bolo."
            )
        } else {
            AgentActionParser.parse(reply.text)
        }
    }

    companion object {
        const val ENDPOINT_URL = "https://morep4160-alt--jarvis-friday-live-api.us-east.modal.run/chat"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
