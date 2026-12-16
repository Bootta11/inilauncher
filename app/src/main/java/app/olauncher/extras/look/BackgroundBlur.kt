package app.olauncher.extras.look

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.navigation.NavController
import app.olauncher.R
import app.olauncher.extras.ExtrasKeys
import app.olauncher.extras.ExtrasPrefs
import app.olauncher.helper.Motion
import app.olauncher.helper.animationsOn
import app.olauncher.helper.isEinkDisplay
import java.util.WeakHashMap

/**
 * Blurs the wallpaper behind the app list and the settings screens (Android 12+).
 * The home screen keeps the sharp wallpaper. Off on e-ink and when the system
 * turns cross-window blur off (battery saver, developer option, weak hardware).
 *
 * Android draws a window's background blur only when the window's theme is
 * translucent (DecorView checks the theme, not the activity's current state), so
 * AppTheme is translucent on Android 12+ (`launcher_window_translucent`).
 * Don't switch it with Activity.setTranslucent: turning the window opaque while
 * a settings screen is open drops the wallpaper from behind it, and the screen
 * then keeps every old frame.
 */
object BackgroundBlur {

    private class State {
        var radius = 0
        var animator: ValueAnimator? = null
    }

    private val states = WeakHashMap<Activity, State>()

    fun isSupported(activity: Activity): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !activity.isEinkDisplay()

    /** Called from MainActivity.onCreate once the NavController exists. */
    fun attach(activity: Activity, navController: NavController) {
        if (!isSupported(activity)) return
        navController.addOnDestinationChangedListener { _, destination, _ ->
            apply(activity, destination.id != R.id.mainFragment)
        }
    }

    /** Re-applies after the setting changes while a settings screen is open. */
    fun refresh(activity: Activity) {
        if (isSupported(activity)) apply(activity, blurred = true)
    }

    private fun apply(activity: Activity, blurred: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val on = blurred && ExtrasPrefs(activity).bool(ExtrasKeys.BLUR) &&
                activity.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
        val target = if (on) activity.resources.getDimensionPixelSize(R.dimen.extras_background_blur_radius) else 0
        val state = states.getOrPut(activity) { State() }
        animateTo(activity, state, target)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun animateTo(activity: Activity, state: State, target: Int) {
        state.animator?.cancel()
        state.animator = null
        if (state.radius == target) return
        if (!activity.animationsOn()) {
            setRadius(activity, state, target)
            return
        }
        state.animator = ValueAnimator.ofInt(state.radius, target).apply {
            duration = Motion.medium(activity)
            interpolator = Motion.easing
            addUpdateListener { setRadius(activity, state, it.animatedValue as Int) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) state.animator = null
                }
            })
            start()
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun setRadius(activity: Activity, state: State, radius: Int) {
        state.radius = radius
        activity.window.setBackgroundBlurRadius(radius)
    }
}
