package com.dragony.qrokuyucu.ui

import android.app.Activity
import android.content.Context
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatDelegate
import com.dragony.qrokuyucu.R

/**
 * Theme choice: appearance [Mode] (system / light / dark / pure black / pure white) and an [Accent] color.
 *
 * Stored in the "settings" SharedPreferences (keys theme_mode, theme_accent). Night mode is handled by
 * AppCompatDelegate; accent and the plain black/white surfaces are theme overlays that [apply] adds to
 * every activity's theme before its views are inflated (see [ThemedActivity]).
 */
object ThemeManager {

    enum class Mode { SYSTEM, LIGHT, DARK, BLACK, WHITE }

    /** [primary] / [secondary] are ARGB colors for the preview swatch (gradient primary → secondary). */
    enum class Accent(@ColorInt val primary: Int, @ColorInt val secondary: Int, @StringRes val labelRes: Int) {
        VIOLET(0xFF7C3AED.toInt(), 0xFF4F46E5.toInt(), R.string.theme_accent_violet),
        OCEAN(0xFF2563EB.toInt(), 0xFF06B6D4.toInt(), R.string.theme_accent_ocean),
        MINT(0xFF059669.toInt(), 0xFF14B8A6.toInt(), R.string.theme_accent_mint),
        SUNSET(0xFFEA580C.toInt(), 0xFFDB2777.toInt(), R.string.theme_accent_sunset),
        ROSE(0xFFE11D48.toInt(), 0xFFC026D3.toInt(), R.string.theme_accent_rose),
        GRAPHITE(0xFF3F3F46.toInt(), 0xFFA1A1AA.toInt(), R.string.theme_accent_graphite),
    }

    private const val PREFS = "settings"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_ACCENT = "theme_accent"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(ctx: Context): Mode {
        val name = prefs(ctx).getString(KEY_MODE, null) ?: return Mode.SYSTEM
        return Mode.values().firstOrNull { it.name == name } ?: Mode.SYSTEM
    }

    /** Saves the mode and updates AppCompat's night mode (AppCompat recreates started activities if it changed). */
    fun setMode(ctx: Context, mode: Mode) {
        prefs(ctx).edit().putString(KEY_MODE, mode.name).apply()
        AppCompatDelegate.setDefaultNightMode(nightModeFor(mode))
    }

    fun accent(ctx: Context): Accent {
        val name = prefs(ctx).getString(KEY_ACCENT, null) ?: return Accent.OCEAN
        return Accent.values().firstOrNull { it.name == name } ?: Accent.OCEAN
    }

    /** Saves only; the caller recreates the visible activity. Other [ThemedActivity]s recreate on resume. */
    fun setAccent(ctx: Context, accent: Accent) {
        prefs(ctx).edit().putString(KEY_ACCENT, accent.name).apply()
    }

    /** Call from Application.onCreate. */
    fun applyNightMode(ctx: Context) {
        AppCompatDelegate.setDefaultNightMode(nightModeFor(mode(ctx)))
    }

    /**
     * Applies the accent overlay and, for the plain modes, the surface overlay to [activity]'s theme.
     * Call in Activity.onCreate BEFORE super.onCreate / setContentView.
     */
    fun apply(activity: Activity) {
        val theme = activity.theme
        theme.applyStyle(accentStyle(accent(activity)), true)
        when (mode(activity)) {
            Mode.BLACK -> theme.applyStyle(R.style.ThemeOverlay_Qr_Surface_Black, true)
            Mode.WHITE -> theme.applyStyle(R.style.ThemeOverlay_Qr_Surface_White, true)
            Mode.SYSTEM, Mode.LIGHT, Mode.DARK -> Unit
        }
    }

    @StringRes
    fun modeLabelRes(mode: Mode): Int = when (mode) {
        Mode.SYSTEM -> R.string.theme_mode_system
        Mode.LIGHT -> R.string.theme_mode_light
        Mode.DARK -> R.string.theme_mode_dark
        Mode.BLACK -> R.string.theme_mode_black
        Mode.WHITE -> R.string.theme_mode_white
    }

    /** Changes whenever the saved mode or accent changes; [ThemedActivity] compares it to recreate itself. */
    fun stamp(ctx: Context): String = mode(ctx).name + "/" + accent(ctx).name

    /** True when the plain black / white surfaces are in use (solid cards, no blobs). */
    fun isPlain(ctx: Context): Boolean = mode(ctx).let { it == Mode.BLACK || it == Mode.WHITE }

    private fun nightModeFor(mode: Mode): Int = when (mode) {
        Mode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        Mode.LIGHT, Mode.WHITE -> AppCompatDelegate.MODE_NIGHT_NO
        Mode.DARK, Mode.BLACK -> AppCompatDelegate.MODE_NIGHT_YES
    }

    @StyleRes
    private fun accentStyle(accent: Accent): Int = when (accent) {
        Accent.VIOLET -> R.style.ThemeOverlay_Qr_Accent_Violet
        Accent.OCEAN -> R.style.ThemeOverlay_Qr_Accent_Ocean
        Accent.MINT -> R.style.ThemeOverlay_Qr_Accent_Mint
        Accent.SUNSET -> R.style.ThemeOverlay_Qr_Accent_Sunset
        Accent.ROSE -> R.style.ThemeOverlay_Qr_Accent_Rose
        Accent.GRAPHITE -> R.style.ThemeOverlay_Qr_Accent_Graphite
    }
}
