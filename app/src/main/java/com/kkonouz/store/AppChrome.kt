package com.kkonouz.store

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

/**
 * Two things every screen needs, done once for all of them:
 *
 * 1. The design is right-to-left (Arabic). On a phone set to another language (English...) the layout would run
 *    left-to-right while the Arabic text stays right-to-left, so the screens would look broken. The direction is
 *    therefore forced to right-to-left, except on French phones, where the French texts get the normal direction.
 *
 * 2. Android 15+ draws apps edge to edge and ignores the status/navigation bar colours: the strips behind the clock
 *    and the three buttons would show each screen's own background (light), making their white icons unreadable.
 *    Navy strips are drawn behind the system bars instead, like the navy bars older phones get from the theme.
 */
object AppChrome : Application.ActivityLifecycleCallbacks {

    private const val STRIP_TAG = "kk-system-strip"

    fun install(app: Application) = app.registerActivityLifecycleCallbacks(this)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (Locale.getDefault().language != "fr") {
            activity.window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
    }

    override fun onActivityStarted(activity: Activity) {
        // The splash video is full screen and draws its own bars.
        if (Build.VERSION.SDK_INT >= 35 && activity !is SplashActivity) paintSystemBars(activity)
    }

    private fun paintSystemBars(activity: Activity) {
        val decor = activity.window.decorView as? FrameLayout ?: return
        if (decor.findViewWithTag<View>(STRIP_TAG) != null) return

        fun strip(gravity: Int, color: Int): View {
            val view = View(activity).apply {
                tag = STRIP_TAG
                setBackgroundColor(color)
            }
            val params = if (gravity == Gravity.TOP || gravity == Gravity.BOTTOM) {
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, gravity)
            } else {
                FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, gravity)
            }
            decor.addView(view, params)
            return view
        }

        val statusColor = ContextCompat.getColor(activity, R.color.nav_bar)
        val systemColor = ContextCompat.getColor(activity, R.color.nav_system)
        val top = strip(Gravity.TOP, statusColor)
        val bottom = strip(Gravity.BOTTOM, systemColor)
        val left = strip(Gravity.LEFT, systemColor)
        val right = strip(Gravity.RIGHT, systemColor)

        // White icons on the navy strips.
        WindowCompat.getInsetsController(activity.window, decor).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val content = activity.findViewById<View>(android.R.id.content) ?: return

        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())

            fun size(view: View, width: Int, height: Int) {
                view.layoutParams = view.layoutParams.apply {
                    if (width >= 0) this.width = width
                    if (height >= 0) this.height = height
                }
            }

            size(top, -1, bars.top)
            size(bottom, -1, bars.bottom)
            size(left, bars.left, -1)
            size(right, bars.right, -1)

            insets // not consumed: the screens' own fitsSystemWindows padding still applies
        }

        ViewCompat.requestApplyInsets(content)
    }

    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
