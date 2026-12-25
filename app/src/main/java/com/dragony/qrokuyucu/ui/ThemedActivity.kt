package com.dragony.qrokuyucu.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * Base class for every screen: applies the chosen accent / surface overlays before the views are
 * inflated, and recreates itself when the theme was changed elsewhere (e.g. in Settings) while it
 * was in the back stack.
 */
open class ThemedActivity : AppCompatActivity() {

    private var themeStamp: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        themeStamp = ThemeManager.stamp(this)
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        val now = ThemeManager.stamp(this)
        if (themeStamp != null && themeStamp != now) {
            themeStamp = now
            recreate()
        }
    }
}
