package com.kkonouz.store

import android.app.Activity
import android.app.ActivityOptions
import android.os.Build
import android.content.Intent
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.floatingactionbutton.FloatingActionButton

/**
 * The same bottom bar as the shopping screen, for the native screens (categories, search, account...), so it
 * never disappears. Tabs on the website (home, authors) go back to the shopping WebView; native tabs open their
 * screen and replace the current one, so switching tabs does not pile up screens.
 */
object NavBar {

    /** @param selected the tab that represents this screen (highlighted in gold) */
    fun setup(activity: Activity, selected: Int) {
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav) ?: return

        // Set before the listeners exist, so highlighting a tab does not navigate.
        nav.selectedItemId = selected
        nav.setOnItemSelectedListener { item ->
            go(activity, item.itemId)
            false // keep the highlight on this screen's own tab
        }
        nav.setOnItemReselectedListener { item -> go(activity, item.itemId) }

        activity.findViewById<FloatingActionButton>(R.id.fabSearch)?.setOnClickListener { go(activity, R.id.nav_search) }
    }

    private fun go(activity: Activity, itemId: Int) {
        when (itemId) {
            R.id.nav_home -> shop(activity, AppUrls.HOME)
            R.id.nav_authors -> screen(activity, AuthorsActivity::class.java)
            R.id.nav_categories -> screen(activity, CategoriesActivity::class.java)
            R.id.nav_search -> screen(activity, CatalogActivity::class.java)
            R.id.nav_account -> screen(activity, AccountActivity::class.java)
        }
    }

    private fun shop(activity: Activity, url: String) {
        // MainActivity is below in the stack: CLEAR_TOP closes the native screens above it.
        open(
            activity,
            Intent(activity, MainActivity::class.java)
                .putExtra("url", url)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    private fun screen(activity: Activity, target: Class<*>) {
        // The login/register screen belongs to the account tab: tapping it again does nothing.
        if (activity is AuthWebActivity && target == AccountActivity::class.java) return
        // Already here (a search screen opened for one category does not count: its tab is "categories").
        // A single author's page is not the authors list: its tab opens the list.
        if (activity.javaClass == target && !(activity is CatalogActivity && activity.isCategoryView)) return

        open(activity, Intent(activity, target))
        activity.finish()
        noAnimation(activity)
    }

    /**
     * Opens a tab's screen with no slide/fade animation. Each tab is its own screen with its own copy of the bar,
     * so with the default animation the bar slides along with the page; with none, the bar looks fixed in place.
     */
    fun open(activity: Activity, intent: Intent) {
        activity.startActivity(intent, ActivityOptions.makeCustomAnimation(activity, 0, 0).toBundle())
        noAnimation(activity)
    }

    private fun noAnimation(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 34) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(0, 0)
        }
    }
}
