package com.sexeducation.app

import android.content.Context

/**
 * "Ask Yourself" reflection cards: private practice for real-life phrasing
 * around consent, boundaries and communication. Knowing *what* a boundary
 * is differs from knowing *how* to say it out loud — these cards pair a
 * realistic scenario with supportive, non-judgmental sample phrasing and a
 * short note on why it works.
 */
data class ReflectionCard(
    val id: String,
    val category: String,
    val scenarioPrompt: String,
    val samplePhrasing: String,
    val whyItWorks: String,
    val optionalJournalCue: String? = null
)

/** Practiced-marking persistence (SharedPreferences, app convention). */
object ReflectionStore {
    private const val PREFS = "reflection_store"
    private const val KEY = "practiced"

    fun isPracticed(context: Context, cardId: String): Boolean = try {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())?.contains(cardId) == true
    } catch (e: Exception) {
        false
    }

    fun toggle(context: Context, cardId: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).toMutableSet()
        val nowPracticed = !current.contains(cardId)
        if (nowPracticed) current.add(cardId) else current.remove(cardId)
        prefs.edit().putStringSet(KEY, current).apply()
        return nowPracticed
    }
}

object ReflectionDeck {

    val cards = listOf(
        ReflectionCard(
            id = "ref_party_pace",
            category = "Consent",
            scenarioPrompt = "At a party, someone you like moves closer than you're comfortable with. How might you pause the moment calmly?",
            samplePhrasing = "\"Hey, I really like talking to you — I'm just not ready to be this close yet. Can we keep a bit of space?\"",
            whyItWorks = "It names your comfort limit without rejecting the person, and asks for something specific — which is easier for both of you to act on.",
            optionalJournalCue = "When something felt too fast, what helped you speak up — or made you hold back?"
        ),
        ReflectionCard(
            id = "ref_boundary_repeat",
            category = "Boundaries",
            scenarioPrompt = "A partner continues something you asked them to stop earlier. How do you bring it up without turning it into a fight?",
            samplePhrasing = "\"You know I care about you. I said earlier that I don't want to go further — I need you to hear that and stop, every time.\"",
            whyItWorks = "Consent is ongoing: an earlier 'no' stays a no. Restating a boundary is not confrontation — it's the same honesty a healthy relationship runs on.",
            optionalJournalCue = null
        ),
        ReflectionCard(
            id = "ref_condom",
            category = "Communication",
            scenarioPrompt = "A new partner says they \"don't like\" condoms. How do you hold your position without shaming them?",
            samplePhrasing = "\"Using a condom is what works for me — it protects us both, and honestly it helps me relax and enjoy the moment.\"",
            whyItWorks = "The 'what works for me' frame is assertive without blaming. It states a condition, not an accusation — and gives them an easy way to agree.",
            optionalJournalCue = "What protections matter to you, and how will you say so before the moment arrives?"
        ),
        ReflectionCard(
            id = "ref_clinic",
            category = "Self-Advocacy",
            scenarioPrompt = "You're at a clinic and the health worker is rushing through words you don't understand. How do you slow things down?",
            samplePhrasing = "\"Could you slow down and explain that in simpler words? I want to make sure I understand before deciding anything.\"",
            whyItWorks = "Asking for plain language is completely normal — good clinicians do it every day. Your understanding matters more than anyone's schedule.",
            optionalJournalCue = null
        ),
        ReflectionCard(
            id = "ref_friend_alcohol",
            category = "Consent",
            scenarioPrompt = "A friend has been drinking a lot and someone is persuading them to leave together. How do you step in without deciding for your friend?",
            samplePhrasing = "\"Let's get some air — I think we've had a lot tonight. We can figure out what's next when everyone's feeling clear-headed.\"",
            whyItWorks = "It interrupts the pressure gently and buys time, while leaving the choice with your friend. Consent given while heavily intoxicated isn't free consent.",
            optionalJournalCue = null
        ),
        ReflectionCard(
            id = "ref_pressure_texts",
            category = "Boundaries",
            scenarioPrompt = "Someone keeps messaging you after you said you're not interested. How do you close the door clearly and kindly?",
            samplePhrasing = "\"I've said I'm not interested, and I need that to be the end of it. Please don't contact me again.\"",
            whyItWorks = "A complete 'no' doesn't need apologies or explanations. Repeating your boundary once — then disengaging — is the clearest, calmest exit.",
            optionalJournalCue = "Is there a message you keep re-writing instead of sending? What would the honest version say?"
        ),
        ReflectionCard(
            id = "ref_talk_first",
            category = "Communication",
            scenarioPrompt = "You want to talk about protection and testing with a new partner, but keep putting the conversation off. How might you open it?",
            samplePhrasing = "\"Before we go further, I'd like us to talk about protection and testing. It's easier now than later — and it's how I take care of us both.\"",
            whyItWorks = "Framing it as shared care, not suspicion, invites the same honesty back. Having the talk early, clothed and sober, is what makes it easy.",
            optionalJournalCue = null
        ),
        ReflectionCard(
            id = "ref_family_question",
            category = "Self-Advocacy",
            scenarioPrompt = "A relative asks a personal question about your relationships that you don't want to answer. How do you decline warmly?",
            samplePhrasing = "\"That's a bit private for me — I'd rather keep that part of my life to myself. But I appreciate that you care.\"",
            whyItWorks = "You can acknowledge goodwill and still decline. Privacy is a boundary you never have to justify — warmth and 'no' travel together well.",
            optionalJournalCue = null
        )
    )

    /** Topic-tint id for the card's category (sage/slate/terracotta/lavender). */
    fun tintTopicFor(category: String): String = when (category) {
        "Consent" -> "consent"
        "Boundaries" -> "safety"
        "Communication" -> "qa"
        "Self-Advocacy" -> "sti"
        else -> "general"
    }
}
