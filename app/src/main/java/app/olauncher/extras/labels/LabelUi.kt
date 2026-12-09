package app.olauncher.extras.labels

import android.content.Context
import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.extras.drag.DragColumn
import app.olauncher.extras.drag.DragSession
import app.olauncher.extras.drag.HoldDrag
import app.olauncher.extras.folders.FolderApp
import app.olauncher.extras.folders.FolderUi
import app.olauncher.extras.picker.AppPickerScreen
import app.olauncher.extras.picker.InstalledApps
import app.olauncher.helper.animateChanges
import app.olauncher.helper.fadeTo
import app.olauncher.helper.showToast
import java.util.concurrent.Executors

/** Dialogs for labels: tick an app's labels, manage the list, and take suggestions. */
object LabelUi {

    private val loader = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Long-press → Labels: tick the app's labels on and off, or type a new one. Each tick saves at once. */
    fun pickFor(context: Context, appModel: AppModel) {
        if (!Labels.canLabel(appModel)) return
        val store = LabelStore(context)
        val app = Labels.labelAppOf(context, appModel)
        val (dialog, binding) = FolderUi.baseDialog(context, context.getString(R.string.labels_for, appModel.appLabel))
        val ui = dialog.context // rows in the dialog's own colours, like its title
        var changed = false
        dialog.setOnDismissListener { if (changed) Labels.notifyChanged() }

        val list = FolderUi.column(ui)
        val rows = FolderUi.column(ui).apply { setPadding(0, 0, 0, 0) }
        fun addRow(label: Label, on: Boolean) {
            // Hold a label to rename it or give it other names; this dialog comes back afterwards
            val editLabel = {
                dialog.dismiss()
                edit(context, label.id) { pickFor(context, appModel) }
            }
            rows.addView(tickRow(ui, label.name, on, editLabel) { check ->
                // Asked from the store: typing a label's name also ticks it
                val ticked = app !in store.get(label.id)?.apps.orEmpty()
                store.setApp(label.id, app, ticked)
                changed = true
                check.fadeTo(if (ticked) 1f else 0f)
            })
        }
        store.all().forEach { addRow(it, app in it.apps) }
        list.addView(rows)
        rows.animateChanges()

        val input = FolderUi.nameInput(ui, "").apply { setHint(R.string.labels_new_hint); imeOptions = EditorInfo.IME_ACTION_DONE }
        val add = FolderUi.text(ui, R.style.TextSmall, context.getString(R.string.labels_add)).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(FolderUi.dp(context, 16), paddingTop, 0, paddingBottom)
        }
        fun addNew() {
            val name = input.text.toString().trim()
            if (name.isEmpty()) return context.showToast(context.getString(R.string.labels_name_needed))
            val existing = store.named(name)
            val label = store.create(name)
            store.setApp(label.id, app, true)
            changed = true
            input.setText("")
            if (existing == null) addRow(store.get(label.id) ?: label, true)
            else (0 until rows.childCount).map { rows.getChildAt(it) }.firstOrNull { it.tag == existing.name }
                ?.let { (it as LinearLayout).getChildAt(1).fadeTo(1f) }
        }
        add.setOnClickListener { addNew() }
        // A hardware keyboard sends Enter down and up: act once
        input.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_DONE || event == null || event.action == KeyEvent.ACTION_DOWN) addNew()
            true
        }
        list.addView(LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(add)
        })

        binding.contentContainer.addView(list)
        binding.contentContainer.isVisible = true
        binding.tvAction.setText(R.string.app_picker_done)
        binding.tvAction.setOnClickListener { dialog.dismiss() }
        FolderUi.showWithKeyboard(dialog)
    }

    /** A name with a ✓ that fades in and out (the row keeps its size). [onTap] gets the ✓. */
    private fun tickRow(context: Context, name: String, on: Boolean, onLongPress: (() -> Unit)? = null, onTap: (View) -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        tag = name
        val check = TextView(context, null, 0, R.style.TextMedium).apply {
            text = "✓"
            alpha = if (on) 1f else 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addView(FolderUi.text(context, R.style.TextMedium, name).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(check)
        isClickable = true
        setOnClickListener { onTap(check) }
        if (onLongPress != null) {
            setOnLongClickListener { onLongPress(); true }
            ViewCompat.addAccessibilityAction(this, context.getString(R.string.labels_edit_action)) { _, _ -> onLongPress(); true }
        }
    }

    // ---- Manage (Extras → App list → Labels) ----

    /** Every label with its app count: tap for rename / apps / delete, hold and drag to reorder. */
    fun manage(context: Context, onChanged: () -> Unit) {
        val store = LabelStore(context)
        val (dialog, binding) = FolderUi.baseDialog(context, context.getString(R.string.labels_manage))
        val ui = dialog.context // rows in the dialog's own colours, like its title
        var changed = false
        dialog.setOnDismissListener { if (changed) { Labels.notifyChanged(); onChanged() } }
        val list = DragColumn(ui).apply { setPadding(0, FolderUi.dp(context, 8), 0, 0) }
        val labels = store.all()
        if (labels.isEmpty()) list.addView(FolderUi.text(ui, R.style.TextSmallLight, context.getString(R.string.labels_none_yet)))
        fun move(from: Int, to: Int) {
            val row = list.getChildAt(from) ?: return
            list.moveChild(from, to)
            store.move(row.tag as String, to)
            changed = true
        }
        fun moveBy(row: View, by: Int): Boolean {
            val from = list.indexOfChild(row)
            if (from < 0 || from + by !in 0 until list.childCount || DragSession.of(list) != null) return false
            move(from, from + by)
            return true
        }
        labels.forEach { label ->
            val count = context.resources.getQuantityString(R.plurals.label_app_count, label.apps.size, label.apps.size)
            list.addView(FolderUi.text(ui, R.style.TextMedium, context.getString(R.string.labels_list_line, displayName(context, label), count)).apply {
                tag = label.id
                fun menu() {
                    dialog.setOnDismissListener(null)
                    dialog.dismiss()
                    if (changed) Labels.notifyChanged()
                    edit(context, label.id) { onChanged(); manage(context, onChanged) }
                }
                setOnClickListener { menu() }
                setOnTouchListener(HoldDrag({ FolderUi.startDrag(list, it, ::move) }, { menu() }))
                ViewCompat.addAccessibilityAction(this, context.getString(R.string.folder_move_up)) { row, _ -> moveBy(row, -1) }
                ViewCompat.addAccessibilityAction(this, context.getString(R.string.folder_move_down)) { row, _ -> moveBy(row, 1) }
            })
        }
        binding.contentContainer.addView(list)
        binding.contentContainer.isVisible = true
        binding.tvNeutral.setText(R.string.labels_suggest)
        binding.tvNeutral.isVisible = true
        binding.tvNeutral.setOnClickListener {
            dialog.dismiss()
            suggest(context, onChanged)
        }
        binding.tvAction.setText(R.string.okay)
        binding.tvAction.setOnClickListener { dialog.dismiss() }
        dialog.showRespectingStatusBar()
    }

    private tailrec fun Context.activity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.activity()
        else -> null
    }

    /** A small dimmed caption above a field in a label dialog. */
    private fun caption(context: Context, text: Int) = TextView(context, null, 0, R.style.TextSmallLight).apply {
        setText(text)
        textSize = 12f
        setPadding(0, FolderUi.dp(context, 8), 0, 0)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO // the fields carry their own names
    }

    /** "Games (igre, play)": the name with its aliases. */
    private fun displayName(context: Context, label: Label) =
        if (label.aliases.isEmpty()) label.name else context.getString(R.string.labels_with_aliases, label.name, label.aliases.joinToString(", "))

    /**
     * Rename, set other names for, choose the apps of, or delete one label. Opened from Extras, a
     * long-pressed chip or the app's Labels dialog; [onDone] runs once it closes (any way), so each
     * caller goes back to where it was.
     */
    fun edit(context: Context, labelId: String, onDone: () -> Unit = {}) {
        val store = LabelStore(context)
        val label = store.get(labelId) ?: return onDone()
        val (dialog, binding) = FolderUi.baseDialog(context, label.name)
        var handedOff = false // the app picker takes over and calls onDone itself
        dialog.setOnDismissListener { if (!handedOff) onDone() }
        val ui = dialog.context // rows in the dialog's own colours, like its title
        val list = FolderUi.column(ui)
        val input = FolderUi.nameInput(ui, label.name).apply { setHint(R.string.labels_new_hint); contentDescription = context.getString(R.string.labels_name_caption) }
        // Small captions, so a filled-in field still says what it is
        list.addView(caption(ui, R.string.labels_name_caption))
        list.addView(input)
        list.addView(caption(ui, R.string.labels_aliases))
        // Other names for "#" search, comma-separated
        val aliasInput = FolderUi.nameInput(ui, label.aliases.joinToString(", ")).apply {
            setHint(R.string.labels_aliases_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(Label.MAX_ALIASES * (Label.MAX_NAME + 2)))
            contentDescription = context.getString(R.string.labels_aliases)
        }
        list.addView(aliasInput)
        list.addView(FolderUi.text(ui, R.style.TextSmall, context.getString(R.string.labels_apps)).apply {
            setOnClickListener {
                handedOff = true
                dialog.dismiss()
                chooseApps(context, labelId) { Labels.notifyChanged(); onDone() }
            }
        })
        binding.contentContainer.addView(list)
        binding.contentContainer.isVisible = true
        binding.tvNeutral.setText(R.string.labels_delete)
        binding.tvNeutral.isVisible = true
        binding.tvNeutral.setOnClickListener {
            store.delete(labelId)
            if (Labels.selected == labelId) Labels.selected = null
            Labels.notifyChanged()
            dialog.dismiss()
        }
        binding.tvAction.setText(R.string.save)
        binding.tvAction.setOnClickListener {
            val name = input.text.toString().trim().ifEmpty { label.name }
            val aliases = Label.splitAliases(aliasInput.text.toString())
            val clash = store.named(name)?.takeIf { it.id != labelId }
            if (clash != null) {
                // The name of (or an alias of) another label: merge into that one
                store.setAliases(labelId, aliases)
                store.merge(labelId, clash.id)
                context.showToast(context.getString(R.string.labels_merged, label.name, clash.name))
            } else {
                if (name != label.name) store.rename(labelId, name)
                store.setAliases(labelId, aliases)
                // An alias that is another label's name or alias stays: it just finds both labels in "#" search
            }
            if (store.get(labelId) != label) Labels.notifyChanged()
            dialog.dismiss()
        }
        FolderUi.showWithKeyboard(dialog)
    }

    /** The full-screen app picker (search, A–Z) with the label's apps ticked. */
    private fun chooseApps(context: Context, labelId: String, onDone: () -> Unit) {
        val store = LabelStore(context)
        val label = store.get(labelId) ?: return
        val selected = label.apps.map { FolderApp(it.packageName, it.packageName, null, it.userSerial) }
        AppPickerScreen.pickMany(
            context, context.getString(R.string.labels_apps_title, label.name), selected,
            onToggle = { app, on -> store.setApp(labelId, LabelApp(app.packageName, app.userSerial), on) },
            onDone = onDone,
        )
    }

    // ---- Suggestions ----

    /** Offers labels from app categories and the AI list; nothing changes until Add. */
    fun suggest(context: Context, onChanged: () -> Unit) {
        val app = context.applicationContext
        loader.execute {
            val suggestions = try { AutoLabels.suggest(candidates(app), LabelStore(app).all()) } catch (e: Exception) { emptyList() }
            main.post {
                // The screen may have gone (rotation, theme change) while the apps loaded
                val activity = context.activity()
                if (activity == null || activity.isFinishing || activity.isDestroyed) return@post
                showSuggestions(context, suggestions, onChanged)
            }
        }
    }

    /** Installed apps (hidden ones stay out while locked) with their Android category. Slow: off the main thread. */
    private fun candidates(context: Context): List<AutoLabels.Candidate> {
        val pm = context.packageManager
        return InstalledApps.all(context).distinctBy { InstalledApps.key(it) }.map { app ->
            val info = try { pm.getApplicationInfo(app.packageName, 0) } catch (e: PackageManager.NameNotFoundException) { null }
            AutoLabels.Candidate(LabelApp(app.packageName, app.userSerial), categoryOf(info))
        }
    }

    private fun categoryOf(info: ApplicationInfo?): Int = when {
        info == null -> ApplicationInfo.CATEGORY_UNDEFINED
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> info.category
        @Suppress("DEPRECATION") (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0 -> ApplicationInfo.CATEGORY_GAME
        else -> ApplicationInfo.CATEGORY_UNDEFINED
    }

    private fun showSuggestions(context: Context, suggestions: List<Pair<String, List<LabelApp>>>, onChanged: () -> Unit) {
        val (dialog, binding) = FolderUi.baseDialog(context, context.getString(R.string.labels_suggest_title))
        val ui = dialog.context // rows in the dialog's own colours, like its title
        val list = FolderUi.column(ui)
        val chosen = suggestions.map { it.first }.toMutableSet()
        if (suggestions.isEmpty()) list.addView(FolderUi.text(ui, R.style.TextSmallLight, context.getString(R.string.labels_suggest_none)))
        suggestions.forEach { (name, apps) ->
            val count = context.resources.getQuantityString(R.plurals.label_app_count, apps.size, apps.size)
            list.addView(tickRow(ui, context.getString(R.string.labels_suggest_line, name, count), true) { check ->
                val on = name !in chosen
                if (on) chosen += name else chosen -= name
                check.fadeTo(if (on) 1f else 0f)
            })
        }
        binding.contentContainer.addView(list)
        binding.contentContainer.isVisible = true
        if (suggestions.isEmpty()) {
            binding.tvAction.setText(R.string.okay)
            binding.tvAction.setOnClickListener { dialog.dismiss() }
        } else {
            binding.tvAction.setText(R.string.labels_add)
            binding.tvAction.setOnClickListener {
                val store = LabelStore(context)
                suggestions.filter { it.first in chosen }.forEach { (name, apps) -> store.addAll(name, apps, AutoLabels.ALIASES[name].orEmpty()) }
                if (chosen.isNotEmpty()) {
                    Labels.notifyChanged()
                    onChanged()
                    context.showToast(context.getString(R.string.labels_suggested_added))
                }
                dialog.dismiss()
            }
        }
        dialog.showRespectingStatusBar()
    }
}
