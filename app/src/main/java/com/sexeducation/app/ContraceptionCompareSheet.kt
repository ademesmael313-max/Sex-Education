package com.sexeducation.app

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors

/**
 * Side-by-side "Compare two" sheet — opened from the explorer's Compare(2)
 * action bar. Mirrors the app's organic sheet conventions (glossary sheet):
 * BottomSheetDialog with half detent, drag-dismiss, soft scrim, bottom
 * inset for the gesture bar, 48dp close target, focus back to the trigger.
 *
 * Layout is built from the two methods: a three-column rhythm (label +
 * method A + method B) for the scannable facts, animated effectiveness
 * bars for each method, and per-method clinician questions. TalkBack reads
 * it in top-to-bottom order with section headings.
 */
class ContraceptionCompareSheet(private val context: Context) {

    private var dialog: BottomSheetDialog? = null
    private val density = context.resources.displayMetrics.density

    fun show(a: ContraceptionMethod, b: ContraceptionMethod, anchor: View) {
        val sheet = dialog ?: createDialog().also { dialog = it }
        render(sheet, a, b)
        if (!sheet.isShowing) {
            sheet.show()
            sheet.window?.setDimAmount(0.36f)
        }
        anchorView = anchor
    }

    private var anchorView: View? = null

    private fun createDialog(): BottomSheetDialog =
        BottomSheetDialog(context).apply {
            setContentView(R.layout.sheet_contraception_compare)
            dismissWithAnimation = true
            behavior.skipCollapsed = false
            behavior.isHideable = true
            setOnDismissListener {
                anchorView?.let { a -> a.post { a.requestFocus() } }
            }
            findViewById<ImageButton>(R.id.compareSheetClose)
                ?.also { Springy.on(it, pressScale = 0.85f) }
                ?.setOnClickListener { dismiss() }
            applyWindowInsets(this)
        }

    private fun applyWindowInsets(sheet: BottomSheetDialog) {
        val root = sheet.findViewById<View>(R.id.compareSheetRoot) ?: return
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, nav)
            WindowInsetsCompat.CONSUMED
        }
    }

    // --- rendering ------------------------------------------------------------

    private fun render(sheet: BottomSheetDialog, a: ContraceptionMethod, b: ContraceptionMethod) {
        val content = sheet.findViewById<LinearLayout>(R.id.compareSheetContent) ?: return
        content.removeAllViews()

        // Names header: the two methods, side by side.
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(2))
        }
        headerRow.addView(headerSpacer())
        headerRow.addView(nameColumn(a))
        headerRow.addView(nameColumn(b))
        content.addView(headerRow)

        // Effectiveness bars: each method's typical + perfect rows,
        // labeled and numeric — the same bar component as the cards.
        content.addView(sectionHeading(R.string.methods_sheet_effectiveness))
        content.addView(methodBarsBlock(a))
        content.addView(methodBarsBlock(b))

        // Scannable fact rows.
        content.addView(sectionHeading(R.string.methods_sheet_facts))
        addFactRow(content, R.string.methods_sheet_reversibility,
            a.reversibilitySummary, b.reversibilitySummary)
        addFactRow(content, R.string.methods_sheet_hormones,
            hormonesValue(a), hormonesValue(b))
        addFactRow(content, R.string.filter_sti_protective,
            context.getString(a.stiProtectionLevel.labelRes),
            context.getString(b.stiProtectionLevel.labelRes))
        addFactRow(content, R.string.methods_sheet_duration,
            a.durationLabel, b.durationLabel)

        // Clinician questions per method.
        content.addView(sectionHeading(R.string.methods_sheet_questions))
        content.addView(questionBlock(a))
        content.addView(questionBlock(b))

        // Footer reminder.
        content.addView(footerReminder())
    }

    // --- building blocks --------------------------------------------------------

    private fun headerSpacer(): View =
        View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(96), 1)
        }

    private fun nameColumn(method: ContraceptionMethod): TextView =
        TextView(context).apply {
            text = method.name
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(MaterialColors.getColor(this, android.R.attr.colorOnSurface, 0xFF000000.toInt()))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
            ViewCompat.setAccessibilityHeading(this, true)
        }

    private fun sectionHeading(res: Int): TextView =
        TextView(context).apply {
            text = context.getString(res)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(
                MaterialColors.getColor(
                    this, android.R.attr.colorPrimary, 0xFF52707A.toInt()
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(14), 0, dp(4)) }
            ViewCompat.setAccessibilityHeading(this, true)
        }

    private fun methodBarsBlock(method: ContraceptionMethod): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), 0, dp(4), dp(6))
            addView(barRow(R.string.mode_typical_use, method.typicalEffectivenessPercent, method))
            addView(barRow(R.string.mode_perfect_use, method.perfectEffectivenessPercent, method))
        }

    private fun barRow(labelRes: Int, percent: Float, method: ContraceptionMethod): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(3))
        }
        row.addView(TextView(context).apply {
            text = "${method.name}: ${context.getString(labelRes)}"
            textSize = 11f
            setTextColor(
                MaterialColors.getColor(
                    this, android.R.attr.colorOnSurfaceVariant, 0xFF79747E.toInt()
                )
            )
            layoutParams = LinearLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        val bar = EffectivenessBarView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(10), 1f).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        row.addView(bar)
        val shown = percent.toInt()
        row.addView(TextView(context).apply {
            text = "$shown%"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(
                MaterialColors.getColor(this, android.R.attr.colorOnSurface, 0xFF000000.toInt())
            )
            contentDescription = context.getString(R.string.bar_a11y, context.getString(labelRes), shown)
        })
        // Animate after attach: measure happens at add time for the sheet.
        bar.post { bar.setPercent(percent, animate = true) }
        return row
    }

    private fun addFactRow(
        content: LinearLayout,
        labelRes: Int,
        valueA: String,
        valueB: String
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(TextView(context).apply {
            text = context.getString(labelRes)
            textSize = 12f
            setTextColor(
                MaterialColors.getColor(
                    this, android.R.attr.colorOnSurfaceVariant, 0xFF79747E.toInt()
                )
            )
            layoutParams = LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        for (value in listOf(valueA, valueB)) {
            row.addView(TextView(context).apply {
                text = value
                textSize = 13f
                setTextColor(
                    MaterialColors.getColor(
                        this, android.R.attr.colorOnSurface, 0xFF000000.toInt()
                    )
                )
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginStart = dp(8) }
            })
        }
        content.addView(row)
    }

    private fun questionBlock(method: ContraceptionMethod): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
            addView(TextView(context).apply {
                text = method.name
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(
                    MaterialColors.getColor(
                        this, android.R.attr.colorOnSurface, 0xFF000000.toInt()
                    )
                )
                setPadding(0, dp(2), 0, dp(2))
            })
            for (question in method.clinicianQuestions) {
                addView(TextView(context).apply {
                    text = "• $question"
                    textSize = 13f
                    setTextColor(
                        MaterialColors.getColor(
                            this, android.R.attr.colorOnSurfaceVariant, 0xFF79747E.toInt()
                        )
                    )
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                })
            }
        }

    private fun footerReminder(): TextView =
        TextView(context).apply {
            text = context.getString(R.string.methods_sheet_footer)
            textSize = 11f
            setTextColor(
                MaterialColors.getColor(
                    this, android.R.attr.colorOnSurfaceVariant, 0xFF79747E.toInt()
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(10), 0, 0) }
            background = GradientDrawable().apply {
                cornerRadius = 12 * density
                setColor(0x1479747E)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            lineSpacingExtra = 2f
        }

    private fun hormonesValue(method: ContraceptionMethod): String =
        if (method.hormoneFree) {
            context.getString(R.string.filter_hormone_free)
        } else {
            context.getString(R.string.methods_sheet_hormonal_value)
        }

    private fun dp(value: Int): Int = (value * density).toInt()
}
