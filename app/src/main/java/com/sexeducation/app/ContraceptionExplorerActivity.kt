package com.sexeducation.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * Interactive contraception explorer — the View-system sibling of the
 * spec'd Compose section: a judgment-free comparison of methods as
 * filterable cards with animated effectiveness bars.
 *
 *  - Filter strip: category chips (multi-select; none checked = all) plus
 *    Hormone-free and STI-protection toggles, each with a selection tick.
 *  - Mode segmented control: Typical use / Perfect use / Side-by-side
 *    bars. Switching re-animates the bars in place (payload change).
 *  - Cards list: stable DiffUtil moves (the animateItem equivalent), a
 *    footer with the clinician-guidance disclaimer.
 *  - Compare: two methods max; a third attempt gets a calm toast; with
 *    two selected a Compare(2) bar opens the side-by-side sheet.
 *  - State (filters, mode, compares) survives rotation.
 */
class ContraceptionExplorerActivity : AppCompatActivity() {

    private lateinit var filterChips: ChipGroup
    private lateinit var modeToggle: MaterialButtonToggleGroup
    private lateinit var methodsList: RecyclerView
    private lateinit var methodsEmpty: TextView
    private lateinit var compareBar: MaterialButton
    private lateinit var adapter: MethodCardsAdapter
    private var compareSheet: ContraceptionCompareSheet? = null

    private var state = ExplorerUiState()
    private val dataset get() = ContraceptionDataset.methods

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_contraception_explorer)

        state = savedInstanceState?.let(::restoreState) ?: ExplorerUiState()

        filterChips = findViewById(R.id.filterChips)
        modeToggle = findViewById(R.id.modeToggle)
        methodsList = findViewById(R.id.methodsList)
        methodsEmpty = findViewById(R.id.methodsEmpty)
        compareBar = findViewById(R.id.compareBar)

        findViewById<ImageButton>(R.id.explorerBack).setOnClickListener { finish() }

        buildFilterChips()
        applyModeToToggle()

        modeToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.modePerfect -> EffectivenessMode.PERFECT_USE
                R.id.modeBoth -> EffectivenessMode.BOTH
                else -> EffectivenessMode.TYPICAL_USE
            }
            state = state.copy(useMode = mode)
            AppHaptics.selectionTick(modeToggle)
            adapter.setMode(mode)
        }

        adapter = MethodCardsAdapter(
            onCompareToggled = ::onCompareToggled
        )
        methodsList.layoutManager = LinearLayoutManager(this)
        methodsList.adapter = adapter

        compareBar.setOnClickListener {
            val a = dataset.firstOrNull { it.id == state.comparedMethodIds.getOrNull(0) }
            val b = dataset.firstOrNull { it.id == state.comparedMethodIds.getOrNull(1) }
            if (a != null && b != null) {
                if (compareSheet == null) {
                    compareSheet = ContraceptionCompareSheet(this)
                }
                compareSheet?.show(a, b, compareBar)
            }
        }

        rebuild()
    }

    // --- filters -----------------------------------------------------------

    private fun buildFilterChips() {
        filterChips.removeAllViews()
        for (category in MethodCategory.values()) {
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = getString(category.labelRes)
                isCheckable = true
                textSize = 12f
                tag = category
                isChecked = category in state.selectedCategories
                contentDescription = getString(R.string.filter_category_desc, getString(category.labelRes))
            }
            chip.setOnCheckedChangeListener { _, _ -> onFilterChipChanged() }
            filterChips.addView(chip)
        }
        for (toggle in listOf(
            getString(R.string.filter_hormone_free) to TAG_HORMONE_FREE,
            getString(R.string.filter_sti_protective) to TAG_STI_PROTECTIVE
        )) {
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = toggle.first
                isCheckable = true
                textSize = 12f
                tag = toggle.second
                isChecked = when (toggle.second) {
                    TAG_HORMONE_FREE -> state.hormoneFreeOnly
                    else -> state.stiProtectiveOnly
                }
                chipIcon = null
            }
            chip.setOnCheckedChangeListener { _, _ -> onFilterChipChanged() }
            filterChips.addView(chip)
        }
    }

    private fun onFilterChipChanged() {
        val categories = LinkedHashSet<MethodCategory>()
        var hormoneFree = false
        var stiProtective = false
        for (i in 0 until filterChips.childCount) {
            val chip = filterChips.getChildAt(i) as? Chip ?: continue
            if (!chip.isChecked) continue
            val tag = chip.tag
            when (tag) {
                is MethodCategory -> categories.add(tag)
                TAG_HORMONE_FREE -> hormoneFree = true
                TAG_STI_PROTECTIVE -> stiProtective = true
            }
        }
        AppHaptics.selectionTick(filterChips)
        // Comparisons survive filters; methods that no longer match simply
        // stay selected for the sheet.
        state = state.copy(
            selectedCategories = categories,
            hormoneFreeOnly = hormoneFree,
            stiProtectiveOnly = stiProtective
        )
        rebuild()
    }

    private fun applyModeToToggle() {
        val id = when (state.useMode) {
            EffectivenessMode.TYPICAL_USE -> R.id.modeTypical
            EffectivenessMode.PERFECT_USE -> R.id.modePerfect
            EffectivenessMode.BOTH -> R.id.modeBoth
        }
        modeToggle.check(id)
    }

    // --- compare ------------------------------------------------------------

    private fun onCompareToggled(method: ContraceptionMethod, checked: Boolean) {
        if (checked && !state.canCompare(method.id)) {
            // Calm cap message instead of a hard rejection.
            AnimatedToast.show(this, R.string.compare_cap, AnimatedToast.Type.NEUTRAL)
            adapter.paintCompareStates(state)
            return
        }
        state = state.withToggledCompare(method.id)
        adapter.paintCompareStates(state)
        paintCompareBar()
    }

    private fun paintCompareBar() {
        compareBar.visibility =
            if (state.comparedMethodIds.size == 2) View.VISIBLE else View.GONE
    }

    private fun rebuild() {
        adapter.submit(state, dataset)
        val visible = state.visibleMethods(dataset)
        methodsEmpty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        paintCompareBar()
    }

    // --- rotation ----------------------------------------------------------

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_CATEGORIES, ArrayList(
            state.selectedCategories.map { it.name }
        ))
        outState.putBoolean(KEY_HORMONE, state.hormoneFreeOnly)
        outState.putBoolean(KEY_STI, state.stiProtectiveOnly)
        outState.putStringArrayList(KEY_COMPARES, ArrayList(state.comparedMethodIds))
        outState.putInt(KEY_MODE, state.useMode.ordinal)
    }

    private fun restoreState(saved: Bundle): ExplorerUiState = ExplorerUiState(
        selectedCategories = saved.getStringArrayList(KEY_CATEGORIES)
            ?.mapNotNull { name -> MethodCategory.values().firstOrNull { it.name == name } }
            ?.toSet() ?: emptySet(),
        hormoneFreeOnly = saved.getBoolean(KEY_HORMONE),
        stiProtectiveOnly = saved.getBoolean(KEY_STI),
        comparedMethodIds = saved.getStringArrayList(KEY_COMPARES) ?: emptyList(),
        useMode = EffectivenessMode.values().getOrElse(saved.getInt(KEY_MODE)) {
            EffectivenessMode.TYPICAL_USE
        }
    )

    // Pop with the Z-depth pair, like the other hierarchical sub-screens.
    override fun finish() {
        super.finish()
        ZDepthTransitions.popAfterFinish(this)
    }

    private companion object {
        const val TAG_HORMONE_FREE = "hormone_free"
        const val TAG_STI_PROTECTIVE = "sti_protective"
        const val KEY_CATEGORIES = "explorer_categories"
        const val KEY_HORMONE = "explorer_hormone"
        const val KEY_STI = "explorer_sti"
        const val KEY_COMPARES = "explorer_compares"
        const val KEY_MODE = "explorer_mode"

        // Adapter view types and payload keys.
        const val TYPE_METHOD = 0
        const val TYPE_FOOTER = 1
        const val PAYLOAD_MODE = "payload_mode"
        const val PAYLOAD_COMPARE = "payload_compare"
    }

    // --- cards adapter -----------------------------------------------------

    private inner class MethodCardsAdapter(
        private val onCompareToggled: (ContraceptionMethod, Boolean) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var items: List<ContraceptionMethod> = emptyList()
        private var mode: EffectivenessMode = EffectivenessMode.TYPICAL_USE
        private var comparedIds: List<String> = emptyList()
        private var suppressChip = false

        fun submit(next: ExplorerUiState, dataset: List<ContraceptionMethod>) {
            val newList = next.visibleMethods(dataset)
            val oldList = items
            val oldCompared = comparedIds.toSet()
            val newCompared = next.comparedMethodIds.toSet()
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = oldList.size
                override fun getNewListSize() = newList.size
                override fun areItemsTheSame(old: Int, new: Int) =
                    oldList[old].id == newList[new].id
                override fun areContentsTheSame(old: Int, new: Int) =
                    oldList[old] == newList[new] &&
                        (oldList[old].id in oldCompared) == (newList[new].id in newCompared)
            })
            items = newList
            comparedIds = next.comparedMethodIds
            mode = next.useMode
            diff.dispatchUpdatesTo(this)
        }

        /** Bars re-animate in place when the mode changes (payload). */
        fun setMode(next: EffectivenessMode) {
            if (next == mode) return
            mode = next
            notifyItemRangeChanged(0, items.size, PAYLOAD_MODE)
        }

        /** Repaints compare chips after selection state changes. */
        fun paintCompareStates(next: ExplorerUiState) {
            comparedIds = next.comparedMethodIds
            notifyItemRangeChanged(0, items.size, PAYLOAD_COMPARE)
        }

        override fun getItemViewType(position: Int) =
            if (position == items.size) TYPE_FOOTER else TYPE_METHOD

        override fun getItemCount() = items.size + 1 // + disclaimer footer

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_FOOTER) {
                FooterHolder(
                    inflater.inflate(R.layout.item_method_footer, parent, false)
                )
            } else {
                MethodHolder(inflater.inflate(R.layout.item_method_card, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is MethodHolder) {
                holder.bind(items[position], mode, comparedIds, animateBars = true)
            }
        }

        override fun onBindViewHolder(
            holder: RecyclerView.ViewHolder,
            position: Int,
            payloads: List<Any>
        ) {
            if (holder is MethodHolder && position < items.size) {
                val method = items[position]
                if (payloads.isEmpty()) {
                    holder.bind(method, mode, comparedIds, animateBars = true)
                    return
                }
                if (payloads.contains(PAYLOAD_COMPARE)) {
                    holder.paintCompare(method, comparedIds)
                }
                if (payloads.contains(PAYLOAD_MODE)) {
                    holder.paintMode(mode)
                }
            }
        }

        private inner class MethodHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val name: TextView = view.findViewById(R.id.methodName)
            private val duration: TextView = view.findViewById(R.id.methodDuration)
            private val notes: TextView = view.findViewById(R.id.methodNotes)
            private val stiBadge: TextView = view.findViewById(R.id.methodStiBadge)
            private val stiReminder: TextView = view.findViewById(R.id.methodStiReminder)
            private val barsBox: ViewGroup = view.findViewById(R.id.methodBars)
            private val category: TextView = view.findViewById(R.id.methodCategory)
            private val compareChip: Chip = view.findViewById(R.id.methodCompareChip)

            private lateinit var typicalRow: View
            private lateinit var perfectRow: View

            init {
                val inflater = LayoutInflater.from(view.context)
                typicalRow = inflater.inflate(R.layout.item_effectiveness_row, barsBox, false)
                perfectRow = inflater.inflate(R.layout.item_effectiveness_row, barsBox, false)
                barsBox.addView(typicalRow)
                barsBox.addView(perfectRow)
            }

            fun bind(
                method: ContraceptionMethod,
                mode: EffectivenessMode,
                comparedIds: List<String>,
                animateBars: Boolean
            ) {
                name.text = method.name
                name.contentDescription = method.name
                duration.text = method.durationLabel
                notes.text = method.notes
                category.text = getString(method.category.labelRes)
                paintStiBadge(method)
                paintCompare(method, comparedIds)
                paintMode(mode)

                compareChip.setOnCheckedChangeListener { _, checked ->
                    if (suppressChip) return@setOnCheckedChangeListener
                    onCompareToggled(method, checked)
                }
                typicalRow.findViewById<TextView>(R.id.barLabel).text =
                    getString(R.string.mode_typical_use)
                perfectRow.findViewById<TextView>(R.id.barLabel).text =
                    getString(R.string.mode_perfect_use)
                setBar(typicalRow, method.typicalEffectivenessPercent, R.string.mode_typical_use, animateBars)
                setBar(perfectRow, method.perfectEffectivenessPercent, R.string.mode_perfect_use, animateBars)
            }

            fun paintCompare(method: ContraceptionMethod, comparedIds: List<String>) {
                suppressChip = true
                compareChip.isChecked = method.id in comparedIds
                androidx.core.view.ViewCompat.setStateDescription(
                    compareChip,
                    if (compareChip.isChecked) {
                        getString(R.string.compare_selected_state)
                    } else {
                        getString(R.string.compare_unselected_state)
                    }
                )
                suppressChip = false
            }

            fun paintMode(mode: EffectivenessMode) {
                typicalRow.visibility = when (mode) {
                    EffectivenessMode.PERFECT_USE -> View.GONE
                    else -> View.VISIBLE
                }
                perfectRow.visibility = when (mode) {
                    EffectivenessMode.TYPICAL_USE -> View.GONE
                    else -> View.VISIBLE
                }
            }

            private fun paintStiBadge(method: ContraceptionMethod) {
                val label = getString(method.stiProtectionLevel.labelRes)
                stiBadge.text = getString(R.string.sti_badge, label)
                val (bg, fg) = when (method.stiProtectionLevel) {
                    StiProtection.HIGH -> 0x296B8F71 to 0xFF2F5B41.toInt()
                    StiProtection.MODERATE -> 0x295B7B9A to 0xFF2C4A66.toInt()
                    StiProtection.LOW -> 0x29B08968 to 0xFF6E4A2C.toInt()
                    StiProtection.NONE -> 0x1479747E to 0xFF544E58.toInt()
                }
                stiBadge.background = badgeBackground(bg)
                stiBadge.setTextColor(fg)
                stiBadge.contentDescription =
                    getString(R.string.sti_badge_a11y, label)
                // The reminder only matters when there's no real coverage.
                stiReminder.visibility =
                    if (method.stiProtectionLevel == StiProtection.NONE) View.VISIBLE else View.GONE
            }

            private fun setBar(
                row: View,
                percent: Float,
                labelRes: Int,
                animate: Boolean
            ) {
                val shown = percent.toInt()
                row.findViewById<TextView>(R.id.barPercent).text = "$shown%"
                val bar = row.findViewById<EffectivenessBarView>(R.id.barFill)
                bar.setPercent(percent, animate)
                bar.contentDescription = getString(R.string.bar_a11y, getString(labelRes), shown)
            }

            private fun badgeBackground(color: Int) =
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 12 * resources.displayMetrics.density
                    setColor(color)
                }
        }

        private inner class FooterHolder(view: View) :
            RecyclerView.ViewHolder(view)
    }
}
