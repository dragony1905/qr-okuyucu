package com.dragony.qrokuyucu.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.content.res.ResourcesCompat
import com.dragony.qrokuyucu.R
import com.google.android.material.color.MaterialColors

/**
 * Small shared helpers for the settings screen and the glass widgets (GlassSwitch,
 * GlassSegmentedControl, ThemePickerView). Kept in its own object so nothing clashes
 * with the helpers in Ui.kt.
 */
internal object GlassWidgetKit {

    enum class Weight { REGULAR, MEDIUM, SEMIBOLD, BOLD }

    private val fonts = HashMap<Weight, Typeface>()

    /** Resolves a theme color attribute, or [fallback] when the theme doesn't define it. */
    @ColorInt
    fun color(ctx: Context, @AttrRes attr: Int, @ColorInt fallback: Int): Int =
        MaterialColors.getColor(ctx, attr, fallback)

    @ColorInt
    fun onSurface(ctx: Context): Int =
        color(ctx, com.google.android.material.R.attr.colorOnSurface, if (isNight(ctx)) 0xFFECE9F7.toInt() else 0xFF17132B.toInt())

    @ColorInt
    fun muted(ctx: Context): Int =
        color(ctx, R.attr.textMuted, if (isNight(ctx)) 0xFFA39DBA.toInt() else 0xFF6B6684.toInt())

    @ColorInt
    fun brand(ctx: Context): Int =
        color(ctx, R.attr.brandColor, color(ctx, androidx.appcompat.R.attr.colorPrimary, 0xFF7C3AED.toInt()))

    fun isNight(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /** Inter in the given weight (falls back to the system font if it can't be loaded). */
    fun font(ctx: Context, weight: Weight): Typeface {
        fonts[weight]?.let { return it }
        val res = when (weight) {
            Weight.REGULAR -> R.font.inter_regular
            Weight.MEDIUM -> R.font.inter_medium
            Weight.SEMIBOLD -> R.font.inter_semibold
            Weight.BOLD -> R.font.inter_bold
        }
        val tf = try {
            ResourcesCompat.getFont(ctx, res)
        } catch (e: Exception) {
            null
        } ?: if (weight == Weight.BOLD || weight == Weight.SEMIBOLD) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        fonts[weight] = tf
        return tf
    }
}
