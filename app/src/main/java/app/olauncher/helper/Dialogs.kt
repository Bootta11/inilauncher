package app.olauncher.helper

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.annotation.MenuRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogBaseBinding

/**
 * Shows a popup menu hanging off the end edge of this view.
 * [configure] can add or tweak items before the menu is shown.
 */
fun View.showPopupMenu(
    @MenuRes menuRes: Int = 0,
    configure: (Menu) -> Unit = {},
    onItemClick: (MenuItem) -> Unit,
): PopupMenu {
    val popup = PopupMenu(context, this, Gravity.END)
    if (menuRes != 0) popup.menuInflater.inflate(menuRes, popup.menu)
    configure(popup.menu)
    popup.setOnMenuItemClickListener { item ->
        onItemClick(item)
        true
    }
    popup.show()
    app.olauncher.extras.HomeButton.track(popup) // Inilauncher: Home closes it
    return popup
}

/**
 * App dialog: shows without bringing back a hidden status bar, and blurs the
 * screen behind it on Android 12+, fading blur and dialog out together on dismiss.
 *
 * The rounded card is a view inside a full-height, see-through window (not the window's own
 * background), so when its content grows or shrinks the card resizes smoothly inside the app
 * instead of the system resizing and re-centring the whole window every frame. It opens
 * centred, then its top stays put; only the bottom edge moves. See [DialogFrame].
 */
class OlDialog(context: Context) : AlertDialog(context) {

    private var blur: WindowBlur? = null
    private var cancelOutside = true
    private var frame: DialogFrame? = null

    override fun setView(view: View) {
        val card = FrameLayout(context).apply {
            background = ContextCompat.getDrawable(context, R.drawable.bg_dialog)
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        super.setView(DialogFrame(context, card) { if (cancelOutside && isShowing) cancel() }.also { frame = it })
    }

    override fun setCanceledOnTouchOutside(cancel: Boolean) {
        super.setCanceledOnTouchOutside(cancel)
        cancelOutside = cancel
    }

    override fun show() {
        super.show()
        app.olauncher.extras.HomeButton.track(this) // Inilauncher: Home closes it
    }

    fun showRespectingStatusBar() {
        val window = window
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        // Inilauncher: Android 15+ no longer resizes the window for the keyboard, so the card stayed under
        // it. There the window draws edge to edge and DialogFrame keeps the card clear of the bars and the
        // keyboard itself. Older Android still resizes the window (below), which DialogFrame follows as before.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) window?.let { w ->
            WindowCompat.setDecorFitsSystemWindows(w, false)
            ViewCompat.setOnApplyWindowInsetsListener(w.decorView) { v, insets ->
                frame?.setInsets(insets)
                ViewCompat.onApplyWindowInsets(v, insets)
            }
        }
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (window == null || Prefs(context).showStatusBar) {
            show()
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            show()
            window.hideStatusBar()
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        blur = window?.let { WindowBlur(it).apply { fadeIn() } }
    }

    override fun dismiss() {
        val blur = blur ?: return super.dismiss()
        this.blur = null
        blur.fadeOut { super.dismiss() }
    }
}

/**
 * Fills the dialog window and holds the card: centred when it first opens, then pinned at
 * that top so content changes only move its bottom edge (smoothly, via the content's
 * LayoutTransitions). If the space shrinks (keyboard), the card moves up just enough to fit.
 * A touch outside the card counts as "outside the dialog".
 */
private class DialogFrame(context: Context, private val card: View, private val onOutside: () -> Unit) : FrameLayout(context) {

    private var pinnedTop = -1
    /** The status bar (or cutout) above, and the navigation bar or keyboard below, whichever is taller. */
    private var insetTop = 0
    private var insetBottom = 0

    init {
        addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun setInsets(insets: WindowInsetsCompat) {
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        val top = bars.top
        val bottom = maxOf(bars.bottom, ime.bottom)
        if (top != insetTop || bottom != insetBottom) {
            insetTop = top
            insetBottom = bottom
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Take all the height the window offers, even if asked to wrap
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val spec = if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED && height > 0)
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY) else heightMeasureSpec
        super.onMeasure(widthMeasureSpec, spec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        // The free space between the bars (and above the keyboard)
        val space = (bottom - top - insetTop - insetBottom).coerceAtLeast(0)
        val h = card.measuredHeight
        if (pinnedTop < 0 && h > 0 && space > 0) pinnedTop = ((space - h) / 2).coerceAtLeast(0)
        val y = insetTop + pinnedTop.coerceAtMost(space - h).coerceAtLeast(0)
        card.layout(0, y, right - left, y + h)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            (event.y < card.top || event.y > card.bottom || event.x < card.left || event.x > card.right)
        ) {
            onOutside()
            return true
        }
        return super.onTouchEvent(event)
    }
}

/**
 * Builds a dialog using the app's own layout: a title row with a close icon,
 * an optional [message] or custom [content], and a text [action] at the end.
 * [content] receives the container so the inflated view keeps its XML margins.
 */
fun Context.createDialog(
    @StringRes title: Int,
    @StringRes action: Int,
    @StringRes message: Int = 0,
    @StringRes neutral: Int = 0,
    onNeutral: () -> Unit = {},
    onAction: () -> Unit = {},
    content: ((ViewGroup) -> View)? = null,
): OlDialog {
    val dialog = OlDialog(this)
    val binding = DialogBaseBinding.inflate(LayoutInflater.from(dialog.context))
    binding.tvTitle.setText(title)
    binding.tvAction.setText(action)
    if (message != 0) {
        binding.tvMessage.setText(message)
        binding.tvMessage.isVisible = true
    }
    if (neutral != 0) {
        binding.tvNeutral.setText(neutral)
        binding.tvNeutral.isVisible = true
    }
    content?.let {
        binding.contentContainer.addView(it(binding.contentContainer))
        binding.contentContainer.isVisible = true
    }
    dialog.setView(binding.root)
    binding.ivClose.setOnClickListener { dialog.dismiss() }
    binding.tvNeutral.setOnClickListener {
        onNeutral()
        dialog.dismiss()
    }
    binding.tvAction.setOnClickListener {
        onAction()
        dialog.dismiss()
    }
    return dialog
}

/** Title with a close icon, a message and a single action. */
fun Context.showMessageDialog(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
): OlDialog {
    val dialog = createDialog(title, action, message = message, onAction = onAction)
    dialog.showRespectingStatusBar()
    return dialog
}
