package com.sexeducation.app

/** What the glossary sheet is currently showing (immutable sheet state). */
sealed interface SheetContent {
    data class GlossaryTerm(val termId: String) : SheetContent
    data class MythFact(val mythId: String) : SheetContent
    object Hidden : SheetContent
}

/**
 * Contextual learning catalog: glossary terms ("Myth vs. Fact" entries) that
 * learners can peek at while reading, without leaving the article.
 *
 * Definitions are kept short, factual and neutral (aligned with public
 * health guidance from WHO / CDC). Each term carries optional
 * longer-form medical notes shown behind a "Read more" that expands the
 * sheet in place.
 */
object Glossary {

    /** One glossary entry. [aliases] drive matching inside post text. */
    data class Term(
        val id: String,
        val title: String,
        val short: String,
        val note: String?,
        val related: List<String>,
        val aliases: List<String>,
        /** Aliases that must match with their exact casing (e.g. "PrEP"). */
        val caseSensitiveAliases: List<String> = emptyList()
    )

    /** One myth-vs-fact pair. [keywords] pick a relevant myth for a post. */
    data class MythFactEntry(
        val id: String,
        val myth: String,
        val fact: String,
        val keywords: List<String>
    )

    val terms: List<Term> = listOf(
        Term(
            id = "consent",
            title = "Consent",
            short = "Consent means freely saying yes — a clear, informed choice made without pressure, " +
                "threats or manipulation. It can be withdrawn at any moment, and silence or a frozen " +
                "reaction is not consent.",
            note = "Enthusiastic, ongoing consent is the standard taught in modern sex education: all " +
                "people involved agree, stay aware of each other's comfort, and stop when anyone " +
                "hesitates or says no. Being in a relationship, married, or having said yes before " +
                "does not remove the need for consent each time.",
            related = listOf("puberty", "contraception"),
            aliases = listOf("consent", "consenting", "assault", "permission")
        ),
        Term(
            id = "contraception",
            title = "Contraception",
            short = "Contraception (birth control) is any method used to prevent pregnancy — from " +
                "condoms and pills to implants and intrauterine devices (IUDs).",
            note = "Effectiveness varies widely: implants and IUDs are over 99% effective and work for " +
                "years, while pills and condoms depend on correct, consistent use. Only condoms also " +
                "protect against sexually transmitted infections, including HIV.",
            related = listOf("condom", "emergency_contraception"),
            aliases = listOf(
                "contraception", "contraceptive", "contraceptives", "birth control",
                "family planning", "IUD", "IUDs", "implant", "pill", "pills"
            )
        ),
        Term(
            id = "condom",
            title = "Condom",
            short = "A condom is a barrier worn on the penis (or inside the vagina for internal " +
                "condoms) that blocks sperm and greatly reduces the risk of sexually transmitted " +
                "infections, including HIV.",
            note = "Condoms work best with water-based lubricant, correct storage (heat and wallets " +
                "damage latex), and a new condom for every act. Never wear two at once — friction " +
                "makes both more likely to break.",
            related = listOf("contraception", "sti"),
            aliases = listOf("condom", "condoms")
        ),
        Term(
            id = "emergency_contraception",
            title = "Emergency contraception",
            short = "Emergency contraception (the 'morning-after pill' or a copper IUD) prevents a " +
                "pregnancy from starting after unprotected sex. It is not an abortion and does not " +
                "end an existing pregnancy.",
            note = "It works mainly by delaying ovulation, so the earlier it is taken the better — " +
                "within 72 hours for levonorgestrel pills, up to 5 days for ulipristal or a copper " +
                "IUD. It does not affect future fertility and is safe to use more than once.",
            related = listOf("contraception", "ovulation"),
            aliases = listOf(
                "emergency contraception", "emergency contraceptive", "morning-after pill",
                "morning after pill", "plan b"
            )
        ),
        Term(
            id = "sti",
            title = "STI (sexually transmitted infection)",
            short = "STIs are infections passed on through sexual contact — such as chlamydia, " +
                "gonorrhoea, syphilis and herpes. Many cause no symptoms at all, so testing is the " +
                "only reliable way to know.",
            note = "Most STIs are curable with antibiotics or manageable with antiviral medicine. " +
                "Left untreated they can cause infertility, chronic pain and increased HIV risk. " +
                "Regular testing is recommended for anyone who is sexually active.",
            related = listOf("hiv", "condom"),
            aliases = listOf(
                "STI", "STIs", "STD", "STDs", "sexually transmitted", "sexually-transmitted",
                "chlamydia", "gonorrhoea", "gonorrhea", "syphilis", "herpes"
            )
        ),
        Term(
            id = "hiv",
            title = "HIV & AIDS",
            short = "HIV is a virus that weakens the immune system. With today's treatment, people " +
                "with HIV live long, healthy lives and cannot pass the virus on when their treatment " +
                "works (undetectable = untransmittable).",
            note = "AIDS is the late stage of untreated HIV, and modern medicine prevents it almost " +
                "entirely. HIV is passed by specific body fluids — not by hugging, sharing food, " +
                "toilets or mosquito bites. Anyone of any gender or orientation can get HIV.",
            related = listOf("sti", "prep"),
            aliases = listOf("HIV", "AIDS", "antiretroviral")
        ),
        Term(
            id = "prep",
            title = "PrEP",
            short = "PrEP (pre-exposure prophylaxis) is medicine taken by an HIV-negative person to " +
                "prevent HIV — taken daily or before and after sex, it is about 99% effective.",
            note = "PrEP protects against HIV only, not against other STIs or pregnancy, so condoms " +
                "remain useful. It is available in many countries through clinics and needs simple " +
                "kidney-function check-ups every few months.",
            related = listOf("hiv"),
            aliases = emptyList(),
            caseSensitiveAliases = listOf("PrEP")
        ),
        Term(
            id = "puberty",
            title = "Puberty",
            short = "Puberty is the years when a child's body matures into an adult's — hormones from " +
                "the brain trigger growth, body changes and new emotions. It usually starts between " +
                "8 and 15 years of age.",
            note = "Everyone's timing is different, and 'early' or 'late' is rarely a problem. The " +
                "same hormones that cause body changes also cause mood swings — feeling intense " +
                "emotions during puberty is normal, not a character flaw.",
            related = listOf("menstruation", "consent"),
            aliases = listOf("puberty", "pubescent", "adolescence", "teenager", "teenagers")
        ),
        Term(
            id = "menstruation",
            title = "Menstruation (period)",
            short = "Menstruation is the monthly shedding of the uterus lining through the vagina — " +
                "a natural, healthy part of the cycle, not 'dirty blood' or illness.",
            note = "Cycles commonly run 21–35 days and vary by a few days each month, especially in " +
                "the first years. Severe pain that stops daily activity, or a cycle that suddenly " +
                "changes a lot, is worth discussing with a clinician. Period products (pads, tampons, " +
                "cups) are a personal choice.",
            related = listOf("ovulation", "puberty"),
            aliases = listOf(
                "menstruation", "menstrual", "period", "periods", "menstruate",
                "sanitary pad", "tampon", "tampons", "menstrual cup"
            )
        ),
        Term(
            id = "ovulation",
            title = "Ovulation",
            short = "Ovulation is the release of an egg from an ovary, roughly mid-cycle. It is the " +
                "few days when pregnancy is most likely — but sperm can survive several days inside " +
                "the body, so timing is not a reliable contraception method.",
            note = "Signs can include changes in cervical mucus and a slight temperature rise. Apps " +
                "predicting 'safe days' often fail, because cycles shift naturally with stress, " +
                "illness and travel.",
            related = listOf("menstruation", "contraception"),
            aliases = listOf("ovulation", "ovulate", "ovulating", "fertile window")
        ),
        Term(
            id = "masturbation",
            title = "Masturbation",
            short = "Masturbation is touching one's own body for pleasure. Medically it is considered " +
                "a normal, safe part of human sexuality — it does not cause illness, infertility, " +
                "weakness or mental harm.",
            note = "Cultural or religious views vary, and families decide their own values — but the " +
                "physical-health claims used to frighten people (blindness, weakness, infertility) " +
                "are myths. The main real risk is guilt created by misinformation.",
            related = listOf("puberty"),
            aliases = listOf("masturbation", "masturbate", "self-pleasure")
        ),
        Term(
            id = "virginity",
            title = "Virginity",
            short = "Virginity is a social idea, not a medical one — there is no physical test, and " +
                "the hymen varies naturally between people and can change for many reasons besides " +
                "sex.",
            note = "'Losing your virginity' means whatever you and your partner agree it means, and " +
                "choosing to wait — for any reason — is equally valid. What matters medically is " +
                "consent, protection and honest communication, not a certificate or a check.",
            related = listOf("consent"),
            aliases = listOf("virginity", "virgin", "hymen", "virgins")
        )
    )

    val myths: List<MythFactEntry> = listOf(
        MythFactEntry(
            id = "first_time",
            myth = "You can't get pregnant the first time you have sex.",
            fact = "Pregnancy is possible any time ovulation and sperm meet — including the very " +
                "first time. Around 1 in 5 unintended pregnancies happen to first-time couples who " +
                "relied on this myth.",
            keywords = listOf("first time", "first sex")
        ),
        MythFactEntry(
            id = "two_condoms",
            myth = "Wearing two condoms gives double protection.",
            fact = "The friction between two condoms makes both more likely to slip or tear. One " +
                "correctly worn condom, with water-based lubricant, is the safe way to use them.",
            keywords = listOf("two condoms", "double condom", "double protection")
        ),
        MythFactEntry(
            id = "sti_look",
            myth = "You can tell someone has an STI just by looking at them.",
            fact = "Most STIs show no symptoms at all for months or years — people can look and feel " +
                "completely healthy and still pass on an infection. Testing, not appearance, is the " +
                "only way to know.",
            keywords = listOf("you can tell", "looks healthy", "signs of sti")
        ),
        MythFactEntry(
            id = "withdrawal",
            myth = "Pulling out before ejaculation is reliable birth control.",
            fact = "Pre-ejaculate can carry sperm, and timing fails under real-world pressure — " +
                "about 1 in 5 couples relying on withdrawal get pregnant within a year. It also " +
                "gives no protection against STIs.",
            keywords = listOf("withdrawal", "pulling out", "pull out")
        ),
        MythFactEntry(
            id = "period_pregnancy",
            myth = "You can't get pregnant during your period.",
            fact = "It's uncommon but possible, especially with short cycles — sperm survive up to " +
                "five days, and ovulation can arrive earlier than expected. There is no completely " +
                "'safe' day without real contraception.",
            keywords = listOf("during your period", "on your period", "while menstruating")
        ),
        MythFactEntry(
            id = "masturbation_harm",
            myth = "Masturbation causes weakness, infertility or mental illness.",
            fact = "Medical research finds no harm — it is a normal part of human sexuality across " +
                "all ages. The real damage is the shame this myth creates; no clinic treats " +
                "'masturbation illness' because it does not exist.",
            keywords = listOf("masturbation", "weakness", "infertility")
        ),
        MythFactEntry(
            id = "hiv_gay",
            myth = "Only gay men get HIV.",
            fact = "HIV is passed by blood, semen, vaginal fluids and breast milk — not by identity. " +
                "Worldwide, most people living with HIV are heterosexual women. Anyone having " +
                "unprotected sex can be exposed.",
            keywords = listOf("gay", "heterosexual", "HIV")
        ),
        MythFactEntry(
            id = "ec_abortion",
            myth = "Emergency contraception causes an abortion.",
            fact = "Emergency contraception works before a pregnancy begins — it delays ovulation so " +
                "fertilisation never happens. It has no effect on an existing pregnancy and cannot " +
                "harm a developing embryo.",
            keywords = listOf("emergency contraception", "abortion", "morning-after")
        )
    )

    fun termById(id: String): Term? = terms.firstOrNull { it.id == id }

    fun mythById(id: String): MythFactEntry? = myths.firstOrNull { it.id == id }

    /** Terms whose aliases appear (whole-word, case-insensitive) in [text]. */
    fun matchTerms(text: String): List<Term> {
        if (text.isBlank()) return emptyList()
        return terms.filter { term ->
            term.aliases.any { alias -> containsWord(text, alias, ignoreCase = true) } ||
                term.caseSensitiveAliases.any { alias -> containsWord(text, alias, ignoreCase = false) }
        }
    }

    /** Index of the first myth whose keywords relate to [text], else null. */
    fun matchMyth(text: String): Int? {
        if (text.isBlank()) return null
        return myths.indexOfFirst { m ->
            m.keywords.any { kw -> containsWord(text, kw, ignoreCase = true) }
        }.takeIf { it >= 0 }
    }

    /** Whole-word (phrase) containment with word boundaries. */
    private fun containsWord(text: String, phrase: String, ignoreCase: Boolean): Boolean = try {
        val pattern = Regex(
            "\\b${Regex.escape(phrase)}\\b",
            if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        )
        pattern.containsMatchIn(text)
    } catch (e: Exception) {
        text.contains(phrase, ignoreCase = true)
    }
}
