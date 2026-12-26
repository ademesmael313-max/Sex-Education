package com.sexeducation.app

/**
 * Interactive contraception explorer: a calm, judgment-free comparison of
 * methods — typical vs. perfect use, reversibility, hormone-free choices
 * and STI protection — as scannable animated bars and side-by-side cards
 * instead of dense walls of text.
 *
 * Numbers follow widely published first-year effectiveness figures
 * (typical use vs. perfect use, pregnancies avoided per 100 users/year,
 * rounded). They are teaching approximations, not personal medical
 * advice — the screen carries a clinician-guidance footer.
 */
enum class MethodCategory(val labelRes: Int) {
    BARRIER(R.string.cat_barrier),
    HORMONAL(R.string.cat_hormonal),
    LARC(R.string.cat_larc),
    BEHAVIORAL(R.string.cat_behavioral),
    PERMANENT(R.string.cat_permanent)
}

enum class StiProtection(val labelRes: Int) {
    NONE(R.string.sti_level_none),
    LOW(R.string.sti_level_low),
    MODERATE(R.string.sti_level_moderate),
    HIGH(R.string.sti_level_high)
}

enum class EffectivenessMode {
    TYPICAL_USE,
    PERFECT_USE,
    BOTH
}

data class ContraceptionMethod(
    val id: String,
    val name: String,
    val category: MethodCategory,
    val typicalEffectivenessPercent: Float,
    val perfectEffectivenessPercent: Float,
    val reversibilitySummary: String,
    val hormoneFree: Boolean,
    val stiProtectionLevel: StiProtection,
    val durationLabel: String,
    val notes: String,
    val clinicianQuestions: List<String> = emptyList()
)

/**
 * Immutable filter/compare state for the explorer screen. The list of
 * matching methods is derived from it, never mutated in place.
 */
data class ExplorerUiState(
    val selectedCategories: Set<MethodCategory> = emptySet(),
    val hormoneFreeOnly: Boolean = false,
    val stiProtectiveOnly: Boolean = false,
    val comparedMethodIds: List<String> = emptyList(),
    val useMode: EffectivenessMode = EffectivenessMode.TYPICAL_USE
) {
    /** Filtered, effectiveness-sorted list (stable order under DiffUtil). */
    fun visibleMethods(dataset: List<ContraceptionMethod>): List<ContraceptionMethod> =
        dataset
            .filter { method ->
                (selectedCategories.isEmpty() || method.category in selectedCategories) &&
                    (!hormoneFreeOnly || method.hormoneFree) &&
                    (!stiProtectiveOnly || method.stiProtectionLevel != StiProtection.NONE)
            }
            .sortedByDescending { it.typicalEffectivenessPercent }

    /** True if [methodId] can join the comparison (cap of two, no dupes). */
    fun canCompare(methodId: String): Boolean =
        comparedMethodIds.size < 2 || comparedMethodIds.contains(methodId)

    fun withToggledCompare(methodId: String): ExplorerUiState {
        val current = comparedMethodIds
        val next = when {
            current.contains(methodId) -> current - methodId
            current.size < 2 -> current + methodId
            else -> return this // never happens — the cap is guarded upstream
        }
        return copy(comparedMethodIds = next)
    }
}

object ContraceptionDataset {

    val methods: List<ContraceptionMethod> = listOf(
        ContraceptionMethod(
            id = "implant",
            name = "Implant",
            category = MethodCategory.LARC,
            typicalEffectivenessPercent = 99.9f,
            perfectEffectivenessPercent = 99.95f,
            reversibilitySummary = "Removal restores fertility quickly",
            hormoneFree = false,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Up to 5 years",
            notes = "A matchstick-sized rod under the skin of the upper arm releasing progestin.",
            clinicianQuestions = listOf(
                "Is progestin-only contraception right for my health history?",
                "What does insertion and removal involve?"
            )
        ),
        ContraceptionMethod(
            id = "iud_hormonal",
            name = "Hormonal IUD",
            category = MethodCategory.LARC,
            typicalEffectivenessPercent = 99.8f,
            perfectEffectivenessPercent = 99.9f,
            reversibilitySummary = "Removal restores fertility quickly",
            hormoneFree = false,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "3–8 years",
            notes = "A small T-shaped device in the uterus releasing levonorgestrel.",
            clinicianQuestions = listOf(
                "How might it affect my bleeding pattern?",
                "What are the insertion options and aftercare?"
            )
        ),
        ContraceptionMethod(
            id = "iud_copper",
            name = "Copper IUD",
            category = MethodCategory.LARC,
            typicalEffectivenessPercent = 99.2f,
            perfectEffectivenessPercent = 99.4f,
            reversibilitySummary = "Removal restores fertility quickly",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "5–10 years",
            notes = "A hormone-free T-shaped device in the uterus; copper is toxic to sperm.",
            clinicianQuestions = listOf(
                "Will it make my periods heavier or more painful?",
                "Am I a good candidate given my bleeding history?"
            )
        ),
        ContraceptionMethod(
            id = "sterilization_female",
            name = "Sterilization (fallopian tubes)",
            category = MethodCategory.PERMANENT,
            typicalEffectivenessPercent = 99.5f,
            perfectEffectivenessPercent = 99.5f,
            reversibilitySummary = "Meant to be permanent; reversal is not guaranteed",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Permanent",
            notes = "Blocking or removing the fallopian tubes so eggs cannot reach the uterus.",
            clinicianQuestions = listOf(
                "Am I certain I want no future pregnancies?",
                "What are the risks and recovery time?"
            )
        ),
        ContraceptionMethod(
            id = "vasectomy",
            name = "Vasectomy",
            category = MethodCategory.PERMANENT,
            typicalEffectivenessPercent = 99.9f,
            perfectEffectivenessPercent = 99.9f,
            reversibilitySummary = "Meant to be permanent; reversal is not guaranteed",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Permanent (effective ~3 months)",
            notes = "Sealing the tubes that carry sperm; a back-up method is needed until tests confirm success.",
            clinicianQuestions = listOf(
                "When is it considered fully effective?",
                "What does recovery involve?"
            )
        ),
        ContraceptionMethod(
            id = "injection",
            name = "Injection (DMPA)",
            category = MethodCategory.HORMONAL,
            typicalEffectivenessPercent = 96f,
            perfectEffectivenessPercent = 99.8f,
            reversibilitySummary = "Fertility can take several months to a year to return",
            hormoneFree = false,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "3 months per shot",
            notes = "A progestin shot every 13 weeks; no daily attention needed.",
            clinicianQuestions = listOf(
                "How might it affect my bone density over time?",
                "What happens to my cycle on it?"
            )
        ),
        ContraceptionMethod(
            id = "pill",
            name = "Combined / progestin pill",
            category = MethodCategory.HORMONAL,
            typicalEffectivenessPercent = 93f,
            perfectEffectivenessPercent = 99.7f,
            reversibilitySummary = "Fertility usually returns within a cycle or two",
            hormoneFree = false,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Daily",
            notes = "The classic 'perfect vs. typical' gap: missing even a few pills a year lowers protection.",
            clinicianQuestions = listOf(
                "Combined or progestin-only — which suits my health profile?",
                "What backup should I use after a missed pill?"
            )
        ),
        ContraceptionMethod(
            id = "patch",
            name = "Skin patch",
            category = MethodCategory.HORMONAL,
            typicalEffectivenessPercent = 93f,
            perfectEffectivenessPercent = 99.7f,
            reversibilitySummary = "Fertility usually returns quickly after stopping",
            hormoneFree = false,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Weekly",
            notes = "A thin patch delivering estrogen and progestin through the skin.",
            clinicianQuestions = listOf(
                "How well does it stay on in heat and water?",
                "Is estrogen safe for me?"
            )
        ),
        ContraceptionMethod(
            id = "ring",
            name = "Vaginal ring",
            category = MethodCategory.HORMONAL,
            typicalEffectivenessPercent = 93f,
            perfectEffectivenessPercent = 99.7f,
            reversibilitySummary = "Fertility usually returns within a cycle",
            hormoneFree = false,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Monthly",
            notes = "A flexible ring left in for three weeks, out for one.",
            clinicianQuestions = listOf(
                "Can I use a schedule that skips my period?",
                "Will I feel it day to day?"
            )
        ),
        ContraceptionMethod(
            id = "condom_external",
            name = "External condom",
            category = MethodCategory.BARRIER,
            typicalEffectivenessPercent = 87f,
            perfectEffectivenessPercent = 98f,
            reversibilitySummary = "Immediate — nothing to undo",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.HIGH,
            durationLabel = "Single use",
            notes = "The only widely available method that also lowers STI risk — used correctly, every time.",
            clinicianQuestions = listOf(
                "Which size and material fit comfortably?",
                "How do I use it correctly every time?"
            )
        ),
        ContraceptionMethod(
            id = "condom_internal",
            name = "Internal condom",
            category = MethodCategory.BARRIER,
            typicalEffectivenessPercent = 79f,
            perfectEffectivenessPercent = 95f,
            reversibilitySummary = "Immediate — nothing to undo",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.MODERATE,
            durationLabel = "Single use",
            notes = "Worn inside the vagina; can be placed ahead of time and also lowers STI risk.",
            clinicianQuestions = listOf(
                "How do I place it correctly?",
                "Where can I get it locally?"
            )
        ),
        ContraceptionMethod(
            id = "diaphragm",
            name = "Diaphragm + spermicide",
            category = MethodCategory.BARRIER,
            typicalEffectivenessPercent = 83f,
            perfectEffectivenessPercent = 92f,
            reversibilitySummary = "Immediate — nothing to undo",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.LOW,
            durationLabel = "Per use (up to 24h)",
            notes = "A shallow silicone dome covering the cervix, used with gel each time.",
            clinicianQuestions = listOf(
                "Do I need a fitting?",
                "How do I combine it best with spermicide?"
            )
        ),
        ContraceptionMethod(
            id = "spermicide",
            name = "Spermicide alone",
            category = MethodCategory.BARRIER,
            typicalEffectivenessPercent = 79f,
            perfectEffectivenessPercent = 82f,
            reversibilitySummary = "Immediate — nothing to undo",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Per use",
            notes = "Gel or film placed in the vagina before sex; works best paired with a barrier.",
            clinicianQuestions = listOf(
                "Could it irritate my skin?",
                "How much more effective is it combined with a condom?"
            )
        ),
        ContraceptionMethod(
            id = "withdrawal",
            name = "Withdrawal",
            category = MethodCategory.BEHAVIORAL,
            typicalEffectivenessPercent = 80f,
            perfectEffectivenessPercent = 96f,
            reversibilitySummary = "Immediate — nothing to undo",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Every time",
            notes = "Relying on pulling out before ejaculation; sensitive to timing and self-control.",
            clinicianQuestions = listOf(
                "Is this realistic for us as a main method?",
                "What about pre-ejaculate fluid?"
            )
        ),
        ContraceptionMethod(
            id = "fam",
            name = "Fertility awareness",
            category = MethodCategory.BEHAVIORAL,
            typicalEffectivenessPercent = 77f,
            perfectEffectivenessPercent = 98f,
            reversibilitySummary = "Immediate — nothing to undo",
            hormoneFree = true,
            stiProtectionLevel = StiProtection.NONE,
            durationLabel = "Daily tracking",
            notes = "Tracking temperature, mucus or cycle days to avoid sex in the fertile window.",
            clinicianQuestions = listOf(
                "How do I learn to chart accurately?",
                "Is my cycle regular enough for this?"
            )
        )
    )
}
