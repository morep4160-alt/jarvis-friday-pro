package com.jarvisfriday.app.ai

import com.jarvisfriday.app.data.AppPreferences
import com.jarvisfriday.app.data.MemoryStore
import com.jarvisfriday.app.model.AiReply
import com.jarvisfriday.app.model.Persona

class AiRouter(
    private val prefs: AppPreferences,
    private val memoryStore: MemoryStore,
    private val modalClient: ModalApiClient = ModalApiClient(),
    private val groqClient: GroqApiClient = GroqApiClient()
) {
    suspend fun sendMessage(
        message: String,
        persona: Persona,
        history: List<Pair<String, String>>
    ): AiReply {
        if (PromptSanitizer.isCreatorQuestion(message)) {
            return AiReply(
                text = PromptSanitizer.creatorReply(persona),
                audioBase64 = null,
                success = true
            )
        }

        val memoryContext = memoryStore.buildPromptContext()
        val groqKey = prefs.groqApiKey

        if (groqKey.isNotBlank()) {
            val groqReply = groqClient.chat(
                apiKey = groqKey,
                message = message,
                persona = persona,
                history = history,
                memoryContext = memoryContext
            )
            if (groqReply.success) return groqReply
        }

        val modalReply = modalClient.chat(
            message = message,
            persona = persona,
            history = history,
            memoryContext = memoryContext
        )
        if (modalReply.success) return modalReply

        val fallbackText = if (persona == Persona.JARVIS) {
            "Abhi network ya server thoda busy lag raha hai bhai. Ek baar phir try kar!"
        } else {
            "Abhi connection thoda slow hai yaar. Chalo ek baar phir se try karte hain!"
        }
        return AiReply(
            text = fallbackText,
            audioBase64 = null,
            success = false,
            errorMessage = modalReply.errorMessage
        )
    }
}
