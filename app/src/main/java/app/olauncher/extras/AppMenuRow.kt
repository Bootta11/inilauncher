package app.olauncher.extras

import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.olauncher.R

/**
 * The long-press action row under an app (Uninstall, Rename, Hide, Folder, Labels…). With many
 * buttons their names get cut ("Uni…"), so past [MAX_WITH_TEXT] it shows icons only; each button
 * keeps its name for screen readers and as a long-press tooltip.
 */
object AppMenuRow {

    const val MAX_WITH_TEXT = 6

    /** Call after the buttons' visibility and text are set for this app. */
    fun fit(row: LinearLayout) {
        val buttons = (0 until row.childCount).map { row.getChildAt(it) }.filterIsInstance<TextView>()
        val iconsOnly = buttons.count { it.visibility == View.VISIBLE } > MAX_WITH_TEXT
        buttons.forEach { button ->
            // The row may have just set a fresh text ("Show" in the hidden list); otherwise use the kept one
            val name = button.text?.toString()?.takeIf { it.isNotEmpty() } ?: button.getTag(R.id.extras_menu_name) as? String ?: return@forEach
            button.setTag(R.id.extras_menu_name, name)
            if (iconsOnly) {
                if (button.text.isNotEmpty()) button.text = ""
                button.contentDescription = name
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.tooltipText = name
            } else {
                if (button.text.toString() != name) button.text = name
                button.contentDescription = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.tooltipText = null
            }
        }
    }
}
