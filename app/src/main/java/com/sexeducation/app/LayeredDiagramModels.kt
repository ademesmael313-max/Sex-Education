package com.sexeducation.app

import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes

/**
 * Layered diagrams: a calm base illustration that learners explore one
 * concept layer at a time (anatomy labels, cycle phases, placement steps)
 * instead of one cluttered static image.
 *
 * Everything a layer paints is optional: a vector overlay (highlighted arc,
 * band, segment) plus normalized annotation pins. Fractions are relative to
 * the diagram viewport, so pins align on every phone, tablet, orientation
 * and font scale.
 */
data class DiagramAnnotation(
    val id: String,
    val title: String,
    val note: String,
    val xFraction: Float,
    val yFraction: Float
)

data class DiagramLayer(
    val id: String,
    val label: String,
    val shortDescription: String,
    @ColorInt val accentColor: Int,
    @DrawableRes val drawableRes: Int? = null,
    val annotations: List<DiagramAnnotation> = emptyList()
)

data class LayeredDiagramData(
    val id: String,
    val title: String,
    @DrawableRes val baseDrawableRes: Int,
    val aspectRatio: Float = 1f,
    val layers: List<DiagramLayer>,
    val allowsMultiLayer: Boolean = false
)

/**
 * Curated decks, keyed by the app's topic taxonomy. Diagram content is
 * schematic by design (rings, bands, timelines) — calm, clinical-free
 * geometry that carries meaning through position and color, with the
 * teaching text living in the annotation notes rather than the artwork.
 */
object LayeredDiagramDeck {

    /**
     * The diagram shown for a post's first topic tag, or null when the
     * topic has no curated diagram (the block simply stays hidden).
     */
    fun forTopic(topicId: String?): LayeredDiagramData? = when (topicId) {
        "health" -> cyclePhases()
        "contraception" -> barrierSteps()
        "pregnancy" -> trimesters()
        else -> null
    }

    private fun cyclePhases() = LayeredDiagramData(
        id = "cycle_phases",
        title = "The menstrual cycle, phase by phase",
        baseDrawableRes = R.drawable.diagram_cycle_base,
        aspectRatio = 1f,
        allowsMultiLayer = true,
        layers = listOf(
            DiagramLayer(
                id = "menstrual",
                label = "Menstrual",
                shortDescription = "Days 1–5",
                accentColor = 0xFFC77B5B.toInt(),
                drawableRes = R.drawable.diagram_cycle_menstrual,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "menstrual_days",
                        title = "Days 1–5",
                        note = "The uterine lining sheds — bleeding is often heaviest in the first days. Rest, warmth and water help; pain that interrupts daily life is worth raising with a clinician.",
                        xFraction = 0.664f,
                        yFraction = 0.237f
                    )
                )
            ),
            DiagramLayer(
                id = "follicular",
                label = "Follicular",
                shortDescription = "Days 1–13",
                accentColor = 0xFF6B8F71.toInt(),
                drawableRes = R.drawable.diagram_cycle_follicular,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "follicular_days",
                        title = "Days 1–13",
                        note = "Estrogen climbs and one egg matures inside an ovary. Energy and mood often rise once the period ends.",
                        xFraction = 0.777f,
                        yFraction = 0.638f
                    )
                )
            ),
            DiagramLayer(
                id = "ovulation",
                label = "Ovulation",
                shortDescription = "Around day 14",
                accentColor = 0xFF8B7FA8.toInt(),
                drawableRes = R.drawable.diagram_cycle_ovulation,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "ovulation_release",
                        title = "Egg release",
                        note = "The egg leaves the ovary and lives about 12–24 hours. Cervical mucus often turns clear and stretchy — a sign of the fertile window.",
                        xFraction = 0.428f,
                        yFraction = 0.801f
                    ),
                    DiagramAnnotation(
                        id = "ovulation_window",
                        title = "Fertile window",
                        note = "Sperm can survive up to about five days, so pregnancy is possible from sex in the days before ovulation too — not only on the day itself.",
                        xFraction = 0.62f,
                        yFraction = 0.62f
                    )
                )
            ),
            DiagramLayer(
                id = "luteal",
                label = "Luteal",
                shortDescription = "Days 15–28",
                accentColor = 0xFF5B7B9A.toInt(),
                drawableRes = R.drawable.diagram_cycle_luteal,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "luteal_days",
                        title = "Days 15–28",
                        note = "Progesterone stabilizes the thickened lining. If pregnancy doesn't begin, both hormones dip and the next period starts. PMS symptoms are common here.",
                        xFraction = 0.207f,
                        yFraction = 0.399f
                    )
                )
            )
        )
    )

    private fun barrierSteps() = LayeredDiagramData(
        id = "barrier_steps",
        title = "Barrier protection, step by step",
        baseDrawableRes = R.drawable.diagram_steps_base,
        aspectRatio = 200f / 240f,
        allowsMultiLayer = false,
        layers = listOf(
            DiagramLayer(
                id = "step_check",
                label = "Step 1 · Check",
                shortDescription = "Sealed, in date, undamaged",
                accentColor = 0xFF6B8F71.toInt(),
                drawableRes = R.drawable.diagram_steps_1,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "step_check_note",
                        title = "Check first",
                        note = "Check the wrapper's seal and date, then open carefully — never with teeth or scissors near the barrier. A damaged or expired one can't be relied on.",
                        xFraction = 0.72f,
                        yFraction = 0.225f
                    )
                )
            ),
            DiagramLayer(
                id = "step_place",
                label = "Step 2 · Place",
                shortDescription = "Right way, all the way",
                accentColor = 0xFF5B7B9A.toInt(),
                drawableRes = R.drawable.diagram_steps_2,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "step_place_note",
                        title = "Place correctly",
                        note = "Place before any contact. Pinch the tip to leave space, roll all the way down. If it starts on the wrong way, discard it and start with a fresh one.",
                        xFraction = 0.72f,
                        yFraction = 0.5f
                    )
                )
            ),
            DiagramLayer(
                id = "step_hold",
                label = "Step 3 · Hold",
                shortDescription = "Hold while withdrawing",
                accentColor = 0xFFC77B5B.toInt(),
                drawableRes = R.drawable.diagram_steps_3,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "step_hold_note",
                        title = "Hold & remove",
                        note = "Withdraw right after climax while still firm, holding the rim so nothing spills. Tie it off, bin it — one barrier per use, never reused.",
                        xFraction = 0.72f,
                        yFraction = 0.775f
                    )
                )
            )
        )
    )

    private fun trimesters() = LayeredDiagramData(
        id = "trimesters",
        title = "Pregnancy: three trimesters",
        baseDrawableRes = R.drawable.diagram_timeline_base,
        aspectRatio = 2f,
        allowsMultiLayer = false,
        layers = listOf(
            DiagramLayer(
                id = "trimester_1",
                label = "Trimester 1",
                shortDescription = "Weeks 1–13",
                accentColor = 0xFFC77B5B.toInt(),
                drawableRes = R.drawable.diagram_timeline_t1,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "t1_note",
                        title = "Weeks 1–13",
                        note = "Organs form and the embryo becomes a fetus. Nausea and tiredness are common — and antenatal care should start here.",
                        xFraction = 0.211f,
                        yFraction = 0.5f
                    )
                )
            ),
            DiagramLayer(
                id = "trimester_2",
                label = "Trimester 2",
                shortDescription = "Weeks 14–27",
                accentColor = 0xFF6B8F71.toInt(),
                drawableRes = R.drawable.diagram_timeline_t2,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "t2_note",
                        title = "Weeks 14–27",
                        note = "First movements are usually felt between weeks 16–22. Energy often returns and the bump grows steadily.",
                        xFraction = 0.5f,
                        yFraction = 0.5f
                    )
                )
            ),
            DiagramLayer(
                id = "trimester_3",
                label = "Trimester 3",
                shortDescription = "Weeks 28–40+",
                accentColor = 0xFF5B7B9A.toInt(),
                drawableRes = R.drawable.diagram_timeline_t3,
                annotations = listOf(
                    DiagramAnnotation(
                        id = "t3_note",
                        title = "Weeks 28–40+",
                        note = "Rapid growth and brain development. Watch for warning signs — bleeding, severe headache, sudden swelling — and prepare for the birth.",
                        xFraction = 0.789f,
                        yFraction = 0.5f
                    )
                )
            )
        )
    )
}
