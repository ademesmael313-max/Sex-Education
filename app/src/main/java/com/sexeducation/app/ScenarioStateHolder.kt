package com.sexeducation.app

/**
 * Lightweight state holder for the scenario player: an immutable flow
 * plus a history stack of visited node ids, the choice remembered per
 * node (so rewinding restores what the learner picked), and the direction
 * flag driving forward/backward transitions.
 *
 * All mutations go through [choose], [stepBack] and [restart] — the
 * player renders from `currentNode` after each call.
 */
class ScenarioStateHolder(val flow: ScenarioFlow) {

    /** Visited node ids; index 0 is the start node. */
    val history = mutableListOf(flow.startNodeId)

    /** nodeId -> remembered choiceId, restored when the learner rewinds. */
    val selectedChoiceByNode = mutableMapOf<String, String>()

    /** True after [choose], false after [stepBack] — picks the animation. */
    var isForward: Boolean = true
        private set

    /** The node the player should render right now. */
    val currentNode: ScenarioNode
        get() = flow.nodes[history.last()] ?: deadEndNode()

    /** Longest start-to-outcome path (breadcrumb "Step X of Y"). */
    val totalSteps: Int get() = flow.deepestPath.coerceAtLeast(1)

    /** The remembered choice id for a node, if the learner already picked. */
    fun rememberedChoiceId(node: ScenarioNode): String? =
        selectedChoiceByNode[node.id]

    /** True while a node swap animation is running (double-tap guard). */
    var transitioning = false

    /**
     * Follows [choice]: records the pick, pushes the next node, marks the
     * direction forward. Guarded against a re-entrant call during a
     * transition.
     */
    fun choose(choice: ScenarioChoice): Boolean {
        if (transitioning) return false
        val current = currentNode
        if (choice !in current.choices) return false
        val nextId = choice.nextNodeId
        if (nextId !in flow.nodes) return false // sanitized data — extra guard
        selectedChoiceByNode[current.id] = choice.id
        history.add(nextId)
        isForward = true
        return true
    }

    /** Pops one step; false when already at the start node. */
    fun stepBack(): Boolean {
        if (transitioning || history.size <= 1) return false
        history.removeAt(history.lastIndex)
        isForward = false
        return true
    }

    /** Back to the very beginning, remembered picks cleared. */
    fun restart() {
        history.clear()
        history.add(flow.startNodeId)
        selectedChoiceByNode.clear()
        isForward = true
    }

    private fun deadEndNode(): ScenarioNode =
        ScenarioNode(
            id = "dead_end",
            prompt = ScenarioDeck.fallbackOutcome.title,
            outcome = ScenarioDeck.fallbackOutcome
        )
}
