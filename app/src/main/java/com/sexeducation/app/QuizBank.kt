package com.sexeducation.app

/**
 * Self-check quiz bank: short comprehension checks + a swipeable
 * myth-vs-fact deck, drawn from the same public-health content as the
 * glossary. Feedback is always explanatory ("why this matters"), never
 * punitive — the copy and the color language stay calm.
 */
sealed class Question {
    abstract val id: String
    abstract val topic: String

    /** Multiple choice with one correct option and an inline rationale. */
    data class Choice(
        override val id: String,
        override val topic: String,
        val prompt: String,
        val options: List<String>,
        val correctIndex: Int,
        val why: String
    ) : Question()

    /** A statement the learner sorts as Myth or Fact by swiping/tapping. */
    data class Swipe(
        override val id: String,
        override val topic: String,
        val statement: String,
        /** The truth: true = the statement is a myth. */
        val isMyth: Boolean,
        val why: String
    ) : Question()
}

object QuizBank {

    val questions: List<Question> = listOf(
        Question.Swipe(
            id = "sw_first_time",
            topic = "Contraception",
            statement = "You can't get pregnant the first time you have sex.",
            isMyth = true,
            why = "Pregnancy is possible any time ovulation and sperm meet — including the very first time."
        ),
        Question.Choice(
            id = "ch_consent",
            topic = "Consent",
            prompt = "Which of these is real, ongoing consent?",
            options = listOf(
                "A yes given earlier in the evening",
                "A clear, freely-given yes that can be withdrawn at any time",
                "Staying silent and not resisting",
                "Agreeing after repeated pressure"
            ),
            correctIndex = 1,
            why = "Consent must be freely given, informed, and can be withdrawn at any moment — silence or giving in to pressure is not consent."
        ),
        Question.Swipe(
            id = "sw_two_condoms",
            topic = "Safety",
            statement = "Wearing two condoms gives double protection.",
            isMyth = true,
            why = "Friction between two condoms makes both more likely to slip or tear. One condom used correctly, with water-based lubricant, is the safe way."
        ),
        Question.Choice(
            id = "ch_sti",
            topic = "STIs",
            prompt = "Most STIs…",
            options = listOf(
                "Always cause obvious symptoms",
                "Show no symptoms at all for months or years",
                "Only affect older adults",
                "Can be diagnosed by appearance alone"
            ),
            correctIndex = 1,
            why = "Most STIs cause no symptoms for months or years — people can look and feel healthy and still pass one on. Testing is the only reliable way to know."
        ),
        Question.Swipe(
            id = "sw_sti_look",
            topic = "STIs",
            statement = "You can tell someone has an STI just by looking at them.",
            isMyth = true,
            why = "Most STIs show no symptoms at all — appearance tells you nothing. Testing, not looks, is the only way to know."
        ),
        Question.Choice(
            id = "ch_prep",
            topic = "PrEP",
            prompt = "PrEP protects against…",
            options = listOf(
                "All STIs at once",
                "Pregnancy",
                "HIV only",
                "Herpes and syphilis"
            ),
            correctIndex = 2,
            why = "PrEP is about 99% effective against HIV — but it gives no protection against other STIs or pregnancy, so condoms remain useful."
        ),
        Question.Choice(
            id = "ch_emergency",
            topic = "Contraception",
            prompt = "Emergency contraception works by…",
            options = listOf(
                "Ending an existing pregnancy",
                "Delaying ovulation so fertilisation never happens",
                "Permanently reducing fertility",
                "Protecting against STIs"
            ),
            correctIndex = 1,
            why = "It works before a pregnancy begins — mainly by delaying ovulation. It has no effect on an existing pregnancy and does not harm future fertility."
        ),
        Question.Swipe(
            id = "sw_period",
            topic = "Pregnancy",
            statement = "You can't get pregnant during your period.",
            isMyth = true,
            why = "Uncommon but possible, especially with short cycles — sperm survive up to five days and ovulation can arrive earlier than expected."
        ),
        Question.Choice(
            id = "ch_puberty",
            topic = "Puberty",
            prompt = "Puberty usually starts between…",
            options = listOf(
                "5 and 8 years old",
                "8 and 15 years old",
            "16 and 18 years old",
                "Exactly 12 for everyone"
            ),
            correctIndex = 1,
            why = "The normal window is roughly 8–15, and everyone's timing is different. 'Early' or 'late' within that range is rarely a problem."
        ),
        Question.Swipe(
            id = "sw_masturbation",
            topic = "Health",
            statement = "Masturbation causes weakness and infertility.",
            isMyth = true,
            why = "Medical research finds no harm — it is a normal part of human sexuality. The real damage is the shame this myth creates."
        ),
        Question.Choice(
            id = "ch_hiv",
            topic = "HIV",
            prompt = "Who can get HIV?",
            options = listOf(
                "Only gay men",
                "Only people who inject drugs",
                "Anyone having unprotected sex, of any gender or orientation",
                "Only people in certain countries"
            ),
            correctIndex = 2,
            why = "HIV is passed by specific body fluids, not by identity — worldwide, most people living with HIV are heterosexual women."
        ),
        Question.Swipe(
            id = "sw_virginity",
            topic = "Identity",
            statement = "There is a reliable medical test for virginity.",
            isMyth = true,
            why = "Virginity is a social idea, not a medical one — the hymen varies naturally and no physical test can show whether someone has had sex."
        )
    )
}
