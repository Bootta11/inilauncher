package app.olauncher.extras.labels

import android.animation.LayoutTransition
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentAppDrawerBinding
import app.olauncher.helper.Motion
import app.olauncher.helper.animateChanges
import app.olauncher.helper.animationsOn
import app.olauncher.helper.fadeTo
import app.olauncher.helper.fadeVisible

/**
 * The row of label chips above the app list (All · AI · Games…). A tap shows only that label's
 * apps; [refilter] re-runs the list's search and calls back once the new list is on screen.
 * Hidden while there are no labels or during a `#` search.
 */
class LabelChips(
    private val fragment: Fragment,
    private val binding: FragmentAppDrawerBinding,
    private val refilter: (onShown: () -> Unit) -> Unit,
) {
    private val context get() = fragment.requireContext()
    private val scroll get() = binding.extrasLabelChips
    private val row get() = binding.extrasLabelChipRow
    /** The labels the chips were built for (id + name), so an unchanged list isn't rebuilt. */
    private var built: List<Pair<String, String>>? = null
    private var labelSearch = false

    fun attach() {
        Labels.selected = null // every visit to the list starts at All
        row.gravity = Prefs(context).appLabelAlignment or Gravity.CENTER_VERTICAL
        // In place on the first frame: built before the row gets its transitions, shown without one
        update(instant = true)
        row.animateChanges()
        var seen = Labels.changes.value
        Labels.changes.observe(fragment.viewLifecycleOwner) { version ->
            if (fragment.view == null || version == seen) return@observe
            seen = version
            update(instant = false)
            // The shown apps can change (a label lost an app, a "#" search gained an other name): fade, as
            // for a chip tap; otherwise nothing on screen changes
            if (Labels.selected != null || labelSearch) swapList() else refilter {}
        }
    }

    fun onQuery(query: String) {
        val search = LabelMatch.isLabelQuery(query)
        if (search == labelSearch) return
        labelSearch = search
        showRow()
    }

    private fun update(instant: Boolean) {
        val labels = LabelStore(context).all()
        if (Labels.selected != null && labels.none { it.id == Labels.selected }) Labels.selected = null
        val wanted = labels.map { it.id to it.name }
        if (wanted != built) {
            build(wanted, instant)
            built = wanted
        }
        if (instant) showRowNow() else showRow()
    }

    private val rowWanted get() = built.orEmpty().isNotEmpty() && !labelSearch

    private fun showRow() = scroll.fadeVisible(rowWanted)

    /** The drawer opening: the row is there (or not) at once, and doesn't push the list down. */
    private fun showRowNow() {
        val transition = (scroll.parent as? ViewGroup)?.layoutTransition
        val types = listOf(LayoutTransition.APPEARING, LayoutTransition.CHANGE_APPEARING)
        val enabled = types.filter { transition?.isTransitionTypeEnabled(it) == true }
        enabled.forEach { transition?.disableTransitionType(it) }
        scroll.alpha = 1f
        scroll.isVisible = rowWanted
        enabled.forEach { transition?.enableTransitionType(it) }
    }

    private fun build(labels: List<Pair<String, String>>, instant: Boolean) {
        // Keep chips that stay (no blink), drop the gone ones, add new ones in order
        val ids = listOf<String?>(null) + labels.map { it.first }
        val tags = ids.map { it ?: ALL }.toSet()
        (row.childCount - 1 downTo 0).forEach { i ->
            if (row.getChildAt(i).getTag(R.id.extras_label_chip) !in tags) row.removeViewAt(i)
        }
        ids.forEachIndexed { index, id ->
            val name = if (id == null) context.getString(R.string.labels_all) else labels.first { it.first == id }.second
            val existing = (0 until row.childCount).map { row.getChildAt(it) }.firstOrNull { it.getTag(R.id.extras_label_chip) == (id ?: ALL) }
            val chip = (existing as? TextView) ?: chip(id).also {
                // Added hidden with no appear transition (it would end fully opaque, and even a hidden
                // child gets one); paint() then fades it in to its own alpha. On the first build it's
                // just there.
                if (!instant) it.visibility = View.GONE
                val transition = row.layoutTransition
                transition?.disableTransitionType(LayoutTransition.APPEARING)
                row.addView(it, index.coerceAtMost(row.childCount))
                transition?.enableTransitionType(LayoutTransition.APPEARING)
            }
            if (chip.text != name) chip.text = name
            chip.contentDescription = if (id == null) name else context.getString(R.string.labels_chip_description, name)
            if (row.indexOfChild(chip) != index) { row.removeView(chip); row.addView(chip, index) }
        }
        paint(animate = false)
    }

    /**
     * Swaps the list's content smoothly: fades it out, filters, and fades it back in once the new list
     * is on screen (filtering runs in the background). Instant when animations are off.
     */
    private fun swapList() {
        val list = binding.recyclerView
        if (!context.animationsOn()) { refilter {}; return }
        fun fadeIn() {
            if (list.alpha < 1f) list.animate().alpha(1f).setDuration(Motion.SHORT).setInterpolator(Motion.easing).start()
        }
        list.animate().cancel()
        list.animate().alpha(0f).setDuration(Motion.SHORT).setInterpolator(Motion.easing).withEndAction {
            if (fragment.view == null) return@withEndAction
            var shown = false
            refilter { shown = true; fadeIn() }
            // Never left invisible if the list doesn't report back (another search took the callback)
            list.postDelayed({ if (!shown) fadeIn() }, SAFETY_MS)
        }.start()
    }

    private fun chip(id: String?) = TextView(context, null, 0, R.style.TextSmall).apply {
        setTag(R.id.extras_label_chip, id ?: ALL)
        val pad = (12 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 2)
        maxLines = 1
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        setOnClickListener { select(id) }
        // Hold a label to rename it, give it other names, change its apps or delete it, right here
        if (id != null) {
            setOnLongClickListener { LabelUi.edit(context, id); true }
            ViewCompat.addAccessibilityAction(this, context.getString(R.string.labels_edit_action)) { _, _ -> LabelUi.edit(context, id); true }
        }
    }

    private fun select(id: String?) {
        if (Labels.selected == id) return
        Labels.selected = id
        paint(animate = true)
        swapList()
    }

    /** The selected chip at full strength, the others dimmed. */
    private fun paint(animate: Boolean) {
        val on = Labels.selected ?: ALL
        (0 until row.childCount).map { row.getChildAt(it) }.forEach { chip ->
            val target = if (chip.getTag(R.id.extras_label_chip) == on) 1f else DIM
            when {
                chip.visibility == View.GONE -> chip.fadeVisible(true, target)
                animate -> chip.fadeTo(target)
                else -> { chip.animate().cancel(); chip.alpha = target }
            }
            chip.isSelected = target == 1f
        }
    }

    private companion object {
        const val ALL = "inilauncher.all"
        const val DIM = 0.45f
        const val SAFETY_MS = 700L
    }
}
