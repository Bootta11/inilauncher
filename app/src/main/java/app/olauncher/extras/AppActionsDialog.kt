package app.olauncher.extras

import android.content.Context
import android.content.pm.LauncherApps
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.extras.folders.FolderUi
import app.olauncher.extras.folders.Folders
import app.olauncher.extras.labels.LabelStore
import app.olauncher.extras.labels.LabelUi
import app.olauncher.extras.labels.Labels
import app.olauncher.extras.sublist.SubListActions
import app.olauncher.extras.sublist.SubListStore

/**
 * Long-press on an app in the app list (or the hidden-apps list): every action as a full-width row
 * with its whole name, instead of a row of buttons that runs out of room. Upstream's own actions
 * (rename, hide, info, uninstall) go through upstream's listeners, so they behave as before.
 */
object AppActionsDialog {

    /** Upstream's listeners for this app. [hide] asks for the row's position when tapped. */
    class Actions(
        val rename: (String) -> Unit,
        val hide: () -> Unit,
        val info: () -> Unit,
        val delete: () -> Unit,
    )

    fun show(context: Context, flag: Int, appModel: AppModel, actions: Actions) {
        val (dialog, binding) = FolderUi.baseDialog(context, appModel.appLabel)
        val ui = dialog.context // rows in the dialog's own colours, like its title
        val launching = flag == Constants.FLAG_LAUNCH_APP
        val hiddenList = flag == Constants.FLAG_HIDDEN_APPS
        val shortcut = appModel is AppModel.PinnedShortcut
        val rows = FolderUi.column(ui)
        fun row(text: String, value: String? = null, action: () -> Unit) {
            rows.addView(valueRow(ui, text, value).apply {
                setOnClickListener { dialog.dismiss(); action() }
            })
        }

        if (!hiddenList) row(context.getString(R.string.rename)) { rename(context, appModel, actions.rename) }
        if (!shortcut) row(context.getString(if (hiddenList) R.string.adapter_show else R.string.adapter_hide)) { actions.hide() }
        if (launching && appModel is AppModel.App && !Folders.isFolder(appModel.appPackage) && !InternalEntries.isInternal(appModel.appPackage))
            row(context.getString(R.string.app_actions_folder)) { FolderUi.addToFolder(context, appModel) }
        if (launching && Labels.canLabel(appModel)) {
            val current = LabelStore(context).labelsOf(Labels.labelAppOf(context, appModel)).joinToString(", ") { it.name }
            row(context.getString(R.string.app_actions_labels), current.ifEmpty { null }) { LabelUi.pickFor(context, appModel) }
        }
        if (launching && SubListActions.canAdd(context, appModel)) {
            val inList = SubListStore(context).contains(Folders.folderAppOf(context, appModel as AppModel.App))
            row(context.getString(if (inList) R.string.app_actions_sublist_remove else R.string.app_actions_sublist_add)) {
                SubListActions.toggle(context, appModel)
            }
        }
        if (!shortcut) row(context.getString(R.string.app_actions_info)) { actions.info() }
        row(context.getString(if (shortcut) R.string.remove else R.string.delete)) { actions.delete() }

        binding.contentContainer.addView(rows)
        binding.contentContainer.isVisible = true
        binding.tvAction.isVisible = false // every row is an action; ✕ closes it
        dialog.showRespectingStatusBar()
    }

    /** Rename: a name field with Save, and Reset back to the app's own name (as upstream's empty rename). */
    private fun rename(context: Context, appModel: AppModel, save: (String) -> Unit) {
        val (dialog, binding) = FolderUi.baseDialog(context, context.getString(R.string.rename))
        val ui = dialog.context
        val input = FolderUi.nameInput(ui, appModel.appLabel).apply {
            hint = originalName(context, appModel)
            filters = arrayOf() // app names may be longer than a folder name
            selectAll()
        }
        binding.contentContainer.addView(input)
        binding.contentContainer.isVisible = true
        binding.tvNeutral.setText(R.string.app_actions_reset_name)
        binding.tvNeutral.isVisible = true
        binding.tvNeutral.setOnClickListener {
            save(originalName(context, appModel))
            dialog.dismiss()
        }
        binding.tvAction.setText(R.string.save)
        binding.tvAction.setOnClickListener {
            val name = input.text.toString().trim()
            save(name.ifEmpty { originalName(context, appModel) })
            dialog.dismiss()
        }
        FolderUi.showWithKeyboard(dialog)
        // Renaming is all this dialog does: open the keyboard on the name at once
        input.requestFocus()
        dialog.window?.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
        )
    }

    /** The name the app gives itself (upstream's rename reset uses the same). */
    private fun originalName(context: Context, appModel: AppModel): String {
        val launcher = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        return try {
            val activities = launcher.getActivityList(appModel.appPackage, appModel.user)
            if (activities.isNotEmpty()) activities.first().label.toString()
            else context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(appModel.appPackage, 0)).toString()
        } catch (e: Exception) {
            appModel.appLabel
        }
    }

    /** "Labels…   Work, Docs": the action on the left, a dimmed value on the right. */
    private fun valueRow(context: Context, text: String, value: String?) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        addView(FolderUi.text(context, R.style.TextSmall, text).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (value != null) addView(TextView(context, null, 0, R.style.TextSmallLight).apply {
            this.text = value
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = (context.resources.displayMetrics.widthPixels * 0.4f).toInt()
            setPadding(FolderUi.dp(context, 12), 0, 0, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        contentDescription = if (value != null) "$text, $value" else text
    }
}
