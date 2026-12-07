package app.olauncher.extras

import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.children
import androidx.core.view.ViewCompat
import app.olauncher.R
import app.olauncher.extras.settingssearch.SettingsIndex
import app.olauncher.extras.settingssearch.SettingsScreen
import app.olauncher.helper.Motion
import app.olauncher.helper.animationsOn
import app.olauncher.helper.expandVisible
import app.olauncher.helper.fadeText
import app.olauncher.helper.fadeVisible
import app.olauncher.helper.showNow
import app.olauncher.helper.targetText

/**
 * The Extras screen's cards: each one folds to its title and a one-line summary of what's on, and
 * opens on a tap. One card is open at a time; the last one opened is remembered.
 */
class ExtrasSections(
    private val scrollView: ScrollView,
    column: LinearLayout,
    insertAt: Int,
    @StringRes titles: List<Int>,
    private val prefs: ExtrasPrefs,
) {
    class Card(@StringRes val title: Int, val card: LinearLayout, val body: LinearLayout, val summary: TextView, val chevron: TextView)

    val cards: List<Card>
    private var open: Int = 0

    init {
        val context = column.context
        val dp = context.resources.displayMetrics.density
        cards = titles.mapIndexed { i, title ->
            val card = LinearLayout(context, null, 0, R.style.ExtrasCard).apply {
                orientation = LinearLayout.VERTICAL
                // Fold the card's own vertical padding into the header, so a closed card is just its header
                setPadding(paddingLeft, 0, paddingRight, 0)
                // The header's ripple reaches the card's edge: keep it inside the rounded corners
                clipToOutline = true
            }
            val ripple = TypedValue().also { context.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true) }
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (12 * dp).toInt(), 0, (12 * dp).toInt())
                setBackgroundResource(ripple.resourceId)
            }
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(context, null, 0, R.style.ExtrasSectionTitle).apply {
                setText(title)
                textSize = 24f // smaller than a screen title: nine of these are always on screen
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (8 * dp).toInt(); topMargin = (4 * dp).toInt() })
            val summary = TextView(context, null, 0, R.style.ExtrasRowHint).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            texts.addView(summary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = (8 * dp).toInt(); marginEnd = (8 * dp).toInt() })
            header.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val chevron = TextView(context, null, 0, R.style.ExtrasRowValue).apply {
                text = "›"
                textSize = 24f
                rotation = CLOSED
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            header.addView(chevron, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = (4 * dp).toInt() })
            card.addView(header)
            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, (16 * dp).toInt())
                visibility = View.GONE
            }
            card.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // Layout margins in a style aren't applied to views created in code
            column.addView(card, insertAt + i, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                val side = (12 * dp).toInt()
                setMargins(side, side, side, 0)
            })
            Card(title, card, body, summary, chevron).also { c -> header.setOnClickListener { toggle(c) } }
        }
        val saved = prefs.string(ExtrasKeys.EXTRAS_OPEN_SECTION)
        cards.firstOrNull { context.resources.getResourceEntryName(it.title) == saved }?.let { setOpen(it, true, animate = false) }
        updateA11y()
    }

    fun body(@StringRes title: Int): LinearLayout = cards.first { it.title == title }.body

    /** Section title → card, for the settings search's focus. */
    fun byTitle(): Map<Int, ViewGroup> = cards.associate { it.title to it.card }

    /** Opens the card for [title] at once (and closes the others), e.g. before jumping to one of its rows. */
    fun openNow(@StringRes title: Int) {
        cards.forEach { setOpen(it, it.title == title, animate = false) }
        remember()
    }

    private fun toggle(card: Card) {
        val opening = open != card.title
        val anchor = if (opening) card.card else null
        // Keep the tapped header where it is while a card above it folds away
        anchor?.let { keepInPlace(it) }
        cards.forEach { setOpen(it, opening && it === card, animate = true) }
        remember()
    }

    private fun setOpen(card: Card, isOpen: Boolean, animate: Boolean) {
        if (isOpen) open = card.title else if (open == card.title) open = 0
        val target = if (isOpen) OPEN else CLOSED
        if (animate && card.card.context.animationsOn()) {
            card.body.expandVisible(isOpen)
            if (card.chevron.rotation != target) card.chevron.animate().rotation(target)
                .setDuration(Motion.medium(card.card.context)).setInterpolator(Motion.easing).start()
        } else {
            card.body.showNow(isOpen)
            card.chevron.animate().cancel()
            card.chevron.rotation = target
        }
        updateA11y()
    }

    /** Screen readers: the header reads as "title, summary" plus whether it's open. */
    private fun updateA11y() = cards.forEach { c ->
        val header = c.card.getChildAt(0)
        val context = header.context
        // The summary may be mid-fade: describe the text it's fading to
        header.contentDescription = listOf(context.getString(c.title), c.summary.targetText.toString())
            .filter { it.isNotEmpty() }.joinToString(", ")
        ViewCompat.setStateDescription(header, context.getString(if (c.title == open) R.string.extras_expanded else R.string.extras_collapsed))
    }

    private fun remember() {
        val context = scrollView.context
        prefs.setString(ExtrasKeys.EXTRAS_OPEN_SECTION, open.takeIf { it != 0 }?.let { context.resources.getResourceEntryName(it) })
    }

    private var keeper: Keeper? = null

    /**
     * Holds [view] still on screen while the cards above it change height, scrolling to match.
     * Also with animations off, where a card above folds at once and would push the header away.
     */
    private fun keepInPlace(view: View) {
        keeper?.stop()
        keeper = Keeper(view).also { it.start() }
    }

    /** One [keepInPlace] at a time; it removes itself when its time is up or the screen is gone. */
    private inner class Keeper(private val view: View) : ViewTreeObserver.OnPreDrawListener {
        private val observer = scrollView.viewTreeObserver
        private val offset = topInScroll(view) - scrollView.scrollY
        private val instant = !view.context.animationsOn()
        private val until = SystemClock.uptimeMillis() + Motion.medium(view.context) + 50

        fun start() {
            observer.addOnPreDrawListener(this)
            scrollView.postDelayed({ stop() }, until - SystemClock.uptimeMillis())
        }

        fun stop() {
            if (observer.isAlive) observer.removeOnPreDrawListener(this)
            if (keeper === this) keeper = null
        }

        override fun onPreDraw(): Boolean {
            if (!scrollView.isAttachedToWindow || SystemClock.uptimeMillis() > until) { stop(); return true }
            val want = topInScroll(view) - offset
            if (want != scrollView.scrollY) scrollView.scrollTo(0, want.coerceAtLeast(0))
            // Instant: the fold is done after the first frame
            if (instant) stop()
            return true
        }
    }

    private fun topInScroll(view: View): Int {
        var top = 0
        var v: View? = view
        while (v != null && v !== scrollView) {
            top += v.top
            v = v.parent as? View
        }
        return top
    }

    /**
     * Each card's summary: the top-level rows that are On ("Weather · Events"), "All off" when a card
     * with on/off rows has none on, or the row names for a card of actions (Backup).
     */
    fun refreshSummaries() {
        val context = scrollView.context
        val on = context.getString(R.string.on)
        val off = context.getString(R.string.off)
        val subRows = SettingsIndex.entries.filter { it.screen == SettingsScreen.EXTRAS && it.fallback != 0 }.map { it.label }.toSet()
        cards.forEach { c ->
            val rows = c.body.children.mapNotNull { row ->
                val label = row.getTag(R.id.settings_label) as? Int ?: return@mapNotNull null
                if (label in subRows) return@mapNotNull null
                val value = ((row as? ViewGroup)?.children?.lastOrNull() as? TextView)?.text?.toString()
                // A choice row (Font, Folders…) counts while it's set away from its default
                val custom = row.getTag(R.id.extras_row_custom) as? Boolean
                Row(label, toggle = value == on || value == off || custom != null, counts = value == on || custom == true)
            }.toList()
            val names = when {
                rows.any { it.toggle } -> rows.filter { it.counts }.map { context.getString(it.label) }
                    .ifEmpty { listOf(context.getString(R.string.extras_summary_all_off)) }
                else -> rows.map { context.getString(it.label) }
            }
            val text = names.joinToString(context.getString(R.string.extras_summary_separator))
            c.summary.fadeText(text)
            // A card with only a note (the showcase's Privacy, Backup) has nothing to summarise
            c.summary.fadeVisible(text.isNotEmpty())
        }
        updateA11y()
    }

    private class Row(@StringRes val label: Int, val toggle: Boolean, val counts: Boolean)

    companion object {
        private const val CLOSED = 90f
        private const val OPEN = -90f
    }
}
