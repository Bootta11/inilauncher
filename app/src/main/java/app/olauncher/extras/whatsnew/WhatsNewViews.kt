package app.olauncher.extras.whatsnew

import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatImageView
import app.olauncher.R
import app.olauncher.helper.getColorFromAttr

/**
 * A screenshot that keeps its picture's shape: as wide as the page, unless that would make it taller
 * than [maxHeightPx], then narrower. Its size is known from [aspect] before the bitmap loads, so the
 * dialog can size every page up front. Rounded corners with a thin outline, so a dark screenshot
 * still reads on a dark dialog.
 */
class ScreenshotView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AppCompatImageView(context, attrs) {

    /** Height / width of the picture; 0 = no picture. */
    var aspect = 0f
        set(value) { if (field != value) { field = value; requestLayout() } }
    var maxHeightPx = Int.MAX_VALUE

    private val radius = 12 * resources.displayMetrics.density

    init {
        scaleType = ScaleType.FIT_XY
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
        }
        clipToOutline = true
        foreground = GradientDrawable().apply {
            cornerRadius = radius
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), context.getColorFromAttr(R.attr.primaryColorTrans50))
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (aspect <= 0f) return setMeasuredDimension(0, 0)
        var w = MeasureSpec.getSize(widthMeasureSpec)
        var h = (w * aspect).toInt()
        if (h > maxHeightPx) {
            h = maxHeightPx
            w = (h / aspect).toInt()
        }
        setMeasuredDimension(w, h)
    }
}

/**
 * Holds the page pager and makes it as tall as the tallest page (pages can't wrap their own height
 * in a ViewPager2), so swiping never resizes the dialog. It leaves room for the views below it (dots,
 * buttons), so on a short screen they stay whole. [tallest] measures the pages at a width and gets
 * the most height they may take, so it can shrink the screenshots to fit.
 */
class TallestPageFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    var tallest: ((width: Int, limit: Int) -> Int)? = null
    private var cachedWidth = -1
    private var cachedLimit = -1
    private var cachedHeight = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val measure = tallest ?: return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val vertical = paddingTop + paddingBottom
        val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
        else (MeasureSpec.getSize(heightMeasureSpec) - spaceBelow(width) - vertical).coerceAtLeast(0)
        if (width != cachedWidth || limit != cachedLimit) {
            cachedWidth = width
            cachedLimit = limit
            cachedHeight = measure(width - paddingLeft - paddingRight, limit).coerceAtMost(limit) + vertical
        }
        val exactW = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val exactH = MeasureSpec.makeMeasureSpec(cachedHeight, MeasureSpec.EXACTLY)
        super.onMeasure(exactW, exactH)
    }

    /** Height the visible views after this one in its parent take, margins included. */
    private fun spaceBelow(width: Int): Int {
        val parent = parent as? ViewGroup ?: return 0
        val own = layoutParams as? MarginLayoutParams
        val parentWidth = width + (own?.marginStart ?: 0) + (own?.marginEnd ?: 0)
        var sum = 0
        for (i in parent.indexOfChild(this) + 1 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.visibility == View.GONE) continue
            child.measure(
                MeasureSpec.makeMeasureSpec(parentWidth, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            )
            val lp = child.layoutParams as? MarginLayoutParams
            sum += child.measuredHeight + (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
        }
        return sum
    }
}
