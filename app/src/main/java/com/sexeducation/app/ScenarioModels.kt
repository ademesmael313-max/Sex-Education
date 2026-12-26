package com.sexeducation.app

/**
 * "What happens next?" — short, 2–3 step decision paths in which learners
 * safely rehearse real-life choices (consent, digital boundaries, peer
 * pressure, awkward conversations) and meet a calm, supportive outcome —
 * never punitive, never lecturing.
 *
 * The graph is immutable data; the player owns a history stack so a
 * learner can rewind and explore a different path effortlessly. Every
 * reference is validated when the deck loads (choices pointing at missing
 * nodes are dropped, dead ends get a graceful generic outcome), so
 * malformed data can never crash the screen.
 */

enum class ChoiceTone {
    NEUTRAL,
    GENTLE,
    FIRM
}

data class ScenarioChoice(
    val id: String,
    val label: String,
    val nextNodeId: String,
    val tone: ChoiceTone = ChoiceTone.NEUTRAL
)

data class ScenarioOutcome(
    val title: String,
    val reflection: String,
    val keyTakeaway: String,
    val samplePhrasing: String? = null
)

data class ScenarioNode(
    val id: String,
    val prompt: String,
    val contextNote: String? = null,
    val choices: List<ScenarioChoice> = emptyList(),
    val outcome: ScenarioOutcome? = null
)

data class ScenarioFlow(
    val id: String,
    val title: String,
    val category: String,
    val estimatedMinutes: Int,
    val startNodeId: String,
    val nodes: Map<String, ScenarioNode>
) {
    /** Longest start-to-outcome path, for the "Step X of Y" breadcrumb. */
    val deepestPath: Int by lazy {
        fun depth(nodeId: String, visited: Set<String>): Int {
            val node = nodes[nodeId] ?: return 1
            if (nodeId in visited) return 1
            val next = node.choices
                .map { it.nextNodeId }
                .filter { it in nodes }
            if (next.isEmpty()) return 1
            return 1 + (next.maxOf { depth(it, visited + nodeId) })
        }
        depth(startNodeId, emptySet())
    }
}

object ScenarioDeck {


    /** Validated flows (bad references dropped — never crash the player). */
    val flows: List<ScenarioFlow> = rawFlows().map(::sanitize)

    fun byId(id: String): ScenarioFlow? = flows.firstOrNull { it.id == id }

    /** A calm outcome shown if data ever dead-ends unexpectedly. */
    val fallbackOutcome = ScenarioOutcome(
        title = "The path pauses here",
        reflection = "This branch ran out of road — which is fine. Every scenario is about exploring " +
            "choices, not finishing them perfectly. Step back and try a different path.",
        keyTakeaway = "Rehearsing the choice is the whole point."
    )

    private fun sanitize(flow: ScenarioFlow): ScenarioFlow {
        val nodes = flow.nodes.mapValues { (_, node) ->
            node.copy(choices = node.choices.filter { it.nextNodeId in flow.nodes })
        }.filterValues { it.choices.isNotEmpty() || it.outcome != null }
            .let { if (flow.startNodeId !in it) it + mapOf(flow.startNodeId to nodeOf(flow)) else it }
        return flow.copy(nodes = nodes)
    }

    private fun nodeOf(flow: ScenarioFlow) = ScenarioNode(
        id = flow.startNodeId,
        prompt = flow.title,
        outcome = fallbackOutcome
    )

    // --- the flows -----------------------------------------------------------

    private fun rawFlows(): List<ScenarioFlow> = listOf(
        ScenarioFlow(
            id = "digital_boundaries",
            title = "The late-night photo request",
            category = "Digital boundaries",
            estimatedMinutes = 3,
            startNodeId = "ask_photo",
            nodes = mapOf(
                "ask_photo" to ScenarioNode(
                    id = "ask_photo",
                    prompt = "It's late. Someone you've been dating for a month asks you to send a nude photo. You like them — but your stomach tightens a little.",
                    contextNote = "You're texting. The conversation has been warm and flirty all evening, and the request arrived right after they said goodnight once already.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "send",
                            label = "Send it — they clearly like me, and I don't want to seem cold",
                            nextNodeId = "reaction_push",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "hold",
                            label = "Tell them I'm not comfortable — kindly, but clearly",
                            nextNodeId = "outcome_held",
                            tone = ChoiceTone.FIRM
                        ),
                        ScenarioChoice(
                            id = "wait",
                            label = "Not tonight — say I want to think about it",
                            nextNodeId = "second_ask",
                            tone = ChoiceTone.GENTLE
                        )
                    )
                ),
                "reaction_push" to ScenarioNode(
                    id = "reaction_push",
                    prompt = "Ten minutes later they reply: “seriously? I thought you trusted me. everyone does this.”",
                    contextNote = "The warmth is gone from the message. You feel a strong pull to fix it.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "apologize_send",
                            label = "Apologize and send it, to smooth things over",
                            nextNodeId = "outcome_sent"
                        ),
                        ScenarioChoice(
                            id = "hold_gently",
                            label = "Stay kind and stay firm: no photo tonight",
                            nextNodeId = "outcome_held",
                            tone = ChoiceTone.FIRM
                        )
                    )
                ),
                "second_ask" to ScenarioNode(
                    id = "second_ask",
                    prompt = "You say you'd like to think about it. The next day, casually: “so… about last night?”",
                    contextNote = "The second ask lands softer than the first — which is exactly what makes it effective.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "repeat",
                            label = "Repeat the boundary without apologizing for it",
                            nextNodeId = "outcome_held",
                            tone = ChoiceTone.FIRM
                        ),
                        ScenarioChoice(
                            id = "give_in",
                            label = "Send it — the second ask made it feel expected",
                            nextNodeId = "outcome_sent"
                        )
                    )
                ),
                "outcome_sent" to ScenarioNode(
                    id = "outcome_sent",
                    prompt = "You sent it",
                    outcome = ScenarioOutcome(
                        title = "You hit send",
                        reflection = "Nothing bad may happen — for many people it doesn't. But it's worth being honest about what changed: the photo now exists outside your control, and a yes given under pressure tends to make the next ask easier to say yes to as well. Screenshots, forwarded chats and cloud backups all outlive relationships. And if it is ever shared without your consent, that is a violation committed by the person sharing it — not a mistake you made.",
                        keyTakeaway = "A photo sent under pressure is still a photo you can never take back.",
                        samplePhrasing = "I'm not going to send one. I'd rather we keep this between us in person."
                    )
                ),
                "outcome_held" to ScenarioNode(
                    id = "outcome_held",
                    prompt = "You kept your pace",
                    outcome = ScenarioOutcome(
                        title = "You kept your pace",
                        reflection = "Saying no to someone you like is one of the hardest soft skills there is — and you just practiced it. Notice what their reply told you: someone worth your time can hear a boundary without punishing you for it. If sulking, guilt-trips or repeat asks become a pattern, that's information about them — not about you.",
                        keyTakeaway = "The right people stay warm after a no.",
                        samplePhrasing = "I like you, and I'm not sharing photos. That isn't going to change."
                    )
                )
            )
        ),
        ScenarioFlow(
            id = "consent_moment",
            title = "Reading the moment",
            category = "Consent",
            estimatedMinutes = 3,
            startNodeId = "kissing",
            nodes = mapOf(
                "kissing" to ScenarioNode(
                    id = "kissing",
                    prompt = "You're kissing someone at a party. It's nice — but they've gone quiet, and their hands have stopped moving.",
                    contextNote = "Enthusiasm that fades mid-moment is information.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "check_in",
                            label = "Pause and check in with them",
                            nextNodeId = "unsure_reply",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "continue",
                            label = "Continue — they haven't said stop",
                            nextNodeId = "outcome_moment"
                        )
                    )
                ),
                "unsure_reply" to ScenarioNode(
                    id = "unsure_reply",
                    prompt = "You stop and ask, “Is this okay?” A pause — then: “I'm… not sure, actually.”",
                    contextNote = "The honest answer arrived because you made room for it.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "slow_down",
                            label = "Slow all the way down and just talk for a while",
                            nextNodeId = "outcome_checked",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "ask_pref",
                            label = "Ask what would feel comfortable instead",
                            nextNodeId = "outcome_checked",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "reassure_push",
                            label = "Reassure them it's fine and keep kissing",
                            nextNodeId = "outcome_missed"
                        )
                    )
                ),
                "outcome_moment" to ScenarioNode(
                    id = "outcome_moment",
                    prompt = "The moment told you later",
                    outcome = ScenarioOutcome(
                        title = "The moment told you later",
                        reflection = "Afterward they pulled back and said they'd needed air. Nothing catastrophic happened — but you learned the cost of guessing instead of asking: you missed the chance to be the person who made it easy to speak up, and you'll each remember the moment slightly differently. Absence of a no is not a yes.",
                        keyTakeaway = "Check when the signals soften — that's the whole skill.",
                        samplePhrasing = "Hey — is this still okay for you?"
                    )
                ),
                "outcome_checked" to ScenarioNode(
                    id = "outcome_checked",
                    prompt = "You made speaking up easy",
                    outcome = ScenarioOutcome(
                        title = "You made speaking up easy",
                        reflection = "“Not sure” is a real answer, and you treated it like one. That single pause is consent in practice: checking when signals soften, accepting hesitation, letting the moment get smaller and safer instead of bigger and murkier. People remember exactly who did that for them.",
                        keyTakeaway = "Hesitation counts — slow down and ask.",
                        samplePhrasing = "Do you want to keep going, or shall we just talk for a bit?"
                    )
                ),
                "outcome_missed" to ScenarioNode(
                    id = "outcome_missed",
                    prompt = "Reassured into continuing",
                    outcome = ScenarioOutcome(
                        title = "Reassured into continuing",
                        reflection = "They kissed back — quieter than before. “It's fine” answered your worry, not theirs. Later they may not call it a bad night, and they also may not text back. That ambiguity is the real cost: without a genuine check-in, you can't know whether they stayed because they wanted to or because leaving felt awkward.",
                        keyTakeaway = "Reassurance is not consent — ask, don't coach.",
                        samplePhrasing = "You seemed unsure — want to pause for a second?"
                    )
                )
            )
        ),
        ScenarioFlow(
            id = "peer_pressure_chat",
            title = "The group chat pile-on",
            category = "Peer pressure",
            estimatedMinutes = 2,
            startNodeId = "screenshot",
            nodes = mapOf(
                "screenshot" to ScenarioNode(
                    id = "screenshot",
                    prompt = "A classmate's private screenshot is in your group chat, and everyone's piling on with jokes. Your best friend types: “you're too quiet lol”.",
                    contextNote = "One hundred thirty people are in the chat. The person in the screenshot is in it too.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "join",
                            label = "Add a joke — it's just banter, and they're your friends",
                            nextNodeId = "outcome_joined"
                        ),
                        ScenarioChoice(
                            id = "scroll",
                            label = "Say nothing and scroll past",
                            nextNodeId = "outcome_silent",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "speak",
                            label = "Say it's not cool and ask them to drop it",
                            nextNodeId = "outcome_spoke",
                            tone = ChoiceTone.FIRM
                        )
                    )
                ),
                "outcome_joined" to ScenarioNode(
                    id = "outcome_joined",
                    prompt = "One more laugh",
                    outcome = ScenarioOutcome(
                        title = "One more laugh in the pile",
                        reflection = "A joke in a pile-on reads as agreement from the outside — and from the inside of the person being joked about. The screenshot was shared without consent; the laughter is what turns it into harm. If something like it ever circulates about you, you'll remember what you did here.",
                        keyTakeaway = "Silence is neutral; laughing is a vote."
                    )
                ),
                "outcome_silent" to ScenarioNode(
                    id = "outcome_silent",
                    prompt = "You scrolled past",
                    outcome = ScenarioOutcome(
                        title = "You scrolled past",
                        reflection = "Not joining is genuinely better than joining — but to the person on the other end, quiet can look like agreement. If speaking up in the chat feels risky, a private message carries real weight at almost no social cost: “I saw it. It's not okay, and I'm not part of it.”",
                        keyTakeaway = "Not participating is the floor; a private message is the real move.",
                        samplePhrasing = "Hey — I saw what's going round. It's not okay, and I'm not on that chat's side of it."
                    )
                ),
                "outcome_spoke" to ScenarioNode(
                    id = "outcome_spoke",
                    prompt = "You broke the wave",
                    outcome = ScenarioOutcome(
                        title = "You broke the wave",
                        reflection = "Group dynamics run on momentum, and it usually takes exactly one person to break it. Your message gave everyone else permission to stop — most were uncomfortable too. The person in the screenshot noticed; people in those moments almost always notice exactly who said something.",
                        keyTakeaway = "One calm message resets a whole room.",
                        samplePhrasing = "Let's drop this — it's someone's private life, not content."
                    )
                )
            )
        ),
        ScenarioFlow(
            id = "protection_talk",
            title = "Bringing up protection",
            category = "Awkward conversations",
            estimatedMinutes = 3,
            startNodeId = "before_anything",
            nodes = mapOf(
                "before_anything" to ScenarioNode(
                    id = "before_anything",
                    prompt = "Things are clearly moving toward sex with someone you really like. Neither of you has mentioned condoms or testing.",
                    contextNote = "It's still just talking — which is exactly why it's the easiest it will ever be.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "later",
                            label = "Bring it up in the moment, when it's needed",
                            nextNodeId = "outcome_inmoment"
                        ),
                        ScenarioChoice(
                            id = "now",
                            label = "Bring it up now, while it's still just talking",
                            nextNodeId = "their_reply",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "assume",
                            label = "Assume they've thought about it — they seem careful",
                            nextNodeId = "outcome_assumed"
                        )
                    )
                ),
                "their_reply" to ScenarioNode(
                    id = "their_reply",
                    prompt = "You say it. A pause… then: “Honestly? I've been trying to find a way to bring that up all week.”",
                    contextNote = "The relief in their voice is the answer to the fear you had about asking.",
                    choices = listOf(
                        ScenarioChoice(
                            id = "plan",
                            label = "Make a simple plan together — condoms, testing, timing",
                            nextNodeId = "outcome_planned",
                            tone = ChoiceTone.GENTLE
                        ),
                        ScenarioChoice(
                            id = "laugh_off",
                            label = "Laugh it off and let the moment decide later",
                            nextNodeId = "outcome_deflected"
                        )
                    )
                ),
                "outcome_inmoment" to ScenarioNode(
                    id = "outcome_inmoment",
                    prompt = "The worst possible moment",
                    outcome = ScenarioOutcome(
                        title = "The hardest version of the talk",
                        reflection = "The conversation you have while half-undressed is the hardest version of that conversation: highest stakes, lowest clarity. It happens — but it's exactly when people agree to things they hadn't planned for. One sentence earlier is worth ten sentences then.",
                        keyTakeaway = "Talk about protection before you need it.",
                        samplePhrasing = "Before anything happens — are we set on condoms?"
                    )
                ),
                "outcome_planned" to ScenarioNode(
                    id = "outcome_planned",
                    prompt = "You made it easy",
                    outcome = ScenarioOutcome(
                        title = "You made it easy",
                        reflection = "You gave them the opening they'd been hoping for all week. Practical talks about protection are a trust signal, not a mood-killer — and nothing about the topic gets less awkward by waiting. You planned like two people who actually like each other.",
                        keyTakeaway = "The awkward minute now beats the difficult week later.",
                        samplePhrasing = "I want us both to feel safe — can we sort condoms and testing before we're in the moment?"
                    )
                ),
                "outcome_deflected" to ScenarioNode(
                    id = "outcome_deflected",
                    prompt = "Laughed past it",
                    outcome = ScenarioOutcome(
                        title = "Laughed past it",
                        reflection = "The laugh felt warm, and nothing was decided — which means it was. In the moment later, one of you will have to be brave anyway, with even less time. Deflection isn't neutral: it moves the cost onto your future selves.",
                        keyTakeaway = "Deferring is a decision too.",
                        samplePhrasing = "Actually — I'm serious about this one. Can we sort it now while it's easy?"
                    )
                ),
                "outcome_assumed" to ScenarioNode(
                    id = "outcome_assumed",
                    prompt = "You assumed careful",
                    outcome = ScenarioOutcome(
                        title = "“Seems careful” isn't a method",
                        reflection = "Careful-looking people get STIs and unplanned pregnancies at the same rates as careless-looking ones — protection is a conversation, not a vibe. Chances are they were also hoping someone would raise it. The kindest assumption is that the awkward minute belongs to whoever speaks first.",
                        keyTakeaway = "Assuming is how two careful people end up unprotected.",
                        samplePhrasing = "Before we go further — have you been tested recently? I want us both sorted."
                    )
                )
            )
        )
    )
}
