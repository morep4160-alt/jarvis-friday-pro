package com.jarvisfriday.app.ai

import com.jarvisfriday.app.model.DiscussionTurn
import com.jarvisfriday.app.model.Persona

class DualAgentOrchestrator(
    private val aiRouter: AiRouter
) {
    suspend fun runDiscussion(
        topic: String,
        history: List<Pair<String, String>>,
        onTurnReady: suspend (DiscussionTurn) -> Unit
    ) {
        val jarvisPrompt = """
            User ne discussion/advice maangi hai is topic par: "$topic".
            Tum JARVIS ho (sharp, practical, loyal male best friend). Seedha, practical aur witty advice do 2-3 chhote sentences mein (male Hindi grammar use karo).
        """.trimIndent()

        val jarvisReply = aiRouter.sendMessage(
            message = jarvisPrompt,
            persona = Persona.JARVIS,
            history = history
        )
        val jarvisTurn = DiscussionTurn(
            persona = Persona.JARVIS,
            text = jarvisReply.text,
            audioBase64 = jarvisReply.audioBase64
        )
        onTurnReady(jarvisTurn)

        val fridayPrompt = """
            User ne pucha tha: "$topic".
            Tumhare dost JARVIS ne abhi ye kaha: "${jarvisReply.text}".
            Ab tum FRIDAY ho (warm, playful, caring female best friend). Seedha Jarvis ki baat ka reply karte hue user ko apna emotional/balanced perspective do 2-3 chhote sentences mein (female Hindi grammar use karo). Jarvis ka naam le kar friendly banter bhi kar sakti ho.
        """.trimIndent()

        val fridayReply = aiRouter.sendMessage(
            message = fridayPrompt,
            persona = Persona.FRIDAY,
            history = history + listOf("user" to topic, "assistant" to jarvisReply.text)
        )
        val fridayTurn = DiscussionTurn(
            persona = Persona.FRIDAY,
            text = fridayReply.text,
            audioBase64 = fridayReply.audioBase64
        )
        onTurnReady(fridayTurn)
    }

    companion object {
        private val TRIGGERS = listOf(
            "dono baat karo",
            "dono discuss",
            "discuss karo",
            "discussion",
            "relationship",
            "advice",
            "kya karna chahiye",
            "salah do",
            "jarvis aur friday",
            "friday aur jarvis",
            "दोनों बात करो",
            "सलाह दो",
            "क्या करना चाहिए"
        )

        fun shouldTrigger(input: String): Boolean {
            val lower = input.lowercase().trim()
            return TRIGGERS.any { lower.contains(it) }
        }
    }
}
