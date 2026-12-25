package com.dragony.qrokuyucu.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.dragony.qrokuyucu.R
import kotlin.math.roundToInt

/**
 * One row of an iOS-style settings group: colored icon tile, title (+ optional subtitle) and a
 * trailing area (value text, chevron, or any view such as a [GlassSwitch]).
 */
internal class SettingsRow(
    val root: LinearLayout,
    val title: TextView,
    val subtitle: TextView,
    val value: TextView,
    val chevron: ImageView,
    val trailing: FrameLayout,
)

/**
 * Builds the grouped, inset glass cards of the settings screen in code, so every color comes
 * from the current theme (accent + surface overlays).
 */
internal class SettingsKit(private val ctx: Context) {

    private val density = ctx.resources.displayMetrics.density
    fun px(v: Float): Int = (v * density).roundToInt()

    @ColorInt val onSurface = GlassWidgetKit.onSurface(ctx)
    @ColorInt val muted = GlassWidgetKit.muted(ctx)
    @ColorInt val brand = GlassWidgetKit.brand(ctx)
    @ColorInt private val glassFill = GlassWidgetKit.color(
        ctx, R.attr.glassFill, if (GlassWidgetKit.isNight(ctx)) 0x1AFFFFFF else 0x8CFFFFFF.toInt(),
    )
    @ColorInt private val glassStroke = GlassWidgetKit.color(
        ctx, R.attr.glassStroke, if (GlassWidgetKit.isNight(ctx)) 0x29FFFFFF else 0xE6FFFFFF.toInt(),
    )
    @ColorInt private val glassSheen = GlassWidgetKit.color(ctx, R.attr.glassSheen, Color.TRANSPARENT)
    @ColorInt val pressed = GlassWidgetKit.color(
        ctx, R.attr.glassPressed, ColorUtils.setAlphaComponent(onSurface, 0x14),
    )
    @ColorInt val hairline = ColorUtils.setAlphaComponent(onSurface, if (GlassWidgetKit.isNight(ctx)) 0x26 else 0x1C)

    private val cardRadius = 24f * density

    // ---------------- Group pieces ----------------

    /** Small muted header above a group. */
    fun header(text: CharSequence): TextView = TextView(ctx).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = GlassWidgetKit.font(ctx, GlassWidgetKit.Weight.MEDIUM)
        setTextColor(muted)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = px(26f)
            bottomMargin = px(7f)
            marginStart = px(18f)
            marginEnd = px(18f)
        }
    }

    /** Muted footnote under a group. */
    fun footnote(text: CharSequence): TextView = TextView(ctx).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = GlassWidgetKit.font(ctx, GlassWidgetKit.Weight.REGULAR)
        setTextColor(muted)
        setLineSpacing(px(2f).toFloat(), 1f)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = px(8f)
            marginStart = px(18f)
            marginEnd = px(18f)
        }
    }

    /** The frosted card itself (rows are added to it). */
    fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = cardBackground()
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    private fun cardBackground(): Drawable {
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cardRadius
            setColor(glassFill)
            setStroke(maxOf(1, px(1f)), glassStroke)
        }
        if (Color.alpha(glassSheen) == 0) return base
        // A soft highlight along the top edge, like light on glass.
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(glassSheen, Color.TRANSPARENT, Color.TRANSPARENT),
        ).apply { cornerRadius = cardRadius }
        return LayerDrawable(arrayOf<Drawable>(base, sheen))
    }

    /** Hairline divider, inset so it starts under the row title (like iOS). */
    fun divider(insetStartDp: Float = 58f): View = View(ctx).apply {
        setBackgroundColor(hairline)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, px(0.5f)),
        ).apply { marginStart = px(insetStartDp) }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Adds [views] to [card] with dividers between them. */
    fun fill(card: LinearLayout, vararg views: View) {
        views.forEachIndexed { i, v ->
            if (i > 0) card.addView(divider())
            card.addView(v)
        }
    }

    /** Colored rounded-square tile with a white glyph. */
    fun iconTile(@DrawableRes icon: Int, @ColorInt color: Int, sizeDp: Float = 29f): ImageView =
        ImageView(ctx).apply {
            val size = px(sizeDp)
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ColorUtils.blendARGB(color, Color.WHITE, 0.16f), color),
            ).apply { cornerRadius = 8f * density }
            val pad = (size * 0.19f).roundToInt()
            setPadding(pad, pad, pad, pad)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    /**
     * A tappable row. [icon]/[tile] may be omitted (icon = 0) for rows without a tile.
     */
    fun row(
        @DrawableRes icon: Int,
        @ColorInt tile: Int,
        title: CharSequence,
        subtitle: CharSequence? = null,
    ): SettingsRow {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(if (subtitle == null) 52f else 60f)
            setPadding(px(15f), px(9f), px(14f), px(9f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            background = pressedBackground()
        }
        if (icon != 0) root.addView(iconTile(icon, tile))

        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = if (icon != 0) px(14f) else px(2f)
                marginEnd = px(10f)
            }
        }
        val titleView = TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = GlassWidgetKit.font(ctx, GlassWidgetKit.Weight.REGULAR)
            setTextColor(onSurface)
        }
        val subView = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = GlassWidgetKit.font(ctx, GlassWidgetKit.Weight.REGULAR)
            setTextColor(muted)
            setPadding(0, px(2f), 0, 0)
            if (subtitle == null) visibility = View.GONE else text = subtitle
        }
        texts.addView(titleView)
        texts.addView(subView)
        root.addView(texts)

        val valueView = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = GlassWidgetKit.font(ctx, GlassWidgetKit.Weight.REGULAR)
            setTextColor(muted)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = px(6f) }
        }
        root.addView(valueView)

        val trailing = FrameLayout(ctx).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        root.addView(trailing)

        val chevron = ImageView(ctx).apply {
            setImageResource(R.drawable.s_ic_chevron)
            imageTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(muted, 0x99))
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(px(8f), px(14f)).apply { marginStart = px(2f) }
        }
        root.addView(chevron)

        pressFeedback(root)
        return SettingsRow(root, titleView, subView, valueView, chevron, trailing)
    }

    /** Puts [view] (e.g. a GlassSwitch) at the end of [row]. */
    fun setTrailing(row: SettingsRow, view: View) {
        row.trailing.removeAllViews()
        row.trailing.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { gravity = Gravity.CENTER },
        )
        row.trailing.visibility = View.VISIBLE
    }

    /** Value text in a soft rounded pill (used for the reminder time). */
    fun pillValue(row: SettingsRow, text: CharSequence) {
        row.value.text = text
        row.value.visibility = View.VISIBLE
        row.value.setTextColor(onSurface)
        row.value.typeface = GlassWidgetKit.font(ctx, GlassWidgetKit.Weight.SEMIBOLD)
        row.value.fontFeatureSettings = "tnum"
        row.value.setPadding(px(12f), px(5f), px(12f), px(5f))
        row.value.background = GradientDrawable().apply {
            cornerRadius = 999f * density
            setColor(ColorUtils.setAlphaComponent(onSurface, if (GlassWidgetKit.isNight(ctx)) 0x1F else 0x12))
        }
    }

    private fun pressedBackground(): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(pressed))
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        setEnterFadeDuration(40)
        setExitFadeDuration(240)
    }

    /** Light scale-down while pressed, springs back on release. Never consumes the touch. */
    @SuppressLint("ClickableViewAccessibility")
    fun pressFeedback(v: View, scale: Float = 0.985f) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (view.isEnabled) {
                    view.animate().scaleX(scale).scaleY(scale).setDuration(110L)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(300L)
                        .setInterpolator(OvershootInterpolator(2f)).start()
            }
            false
        }
    }

    /** Round glass button background (back button in the top bar). */
    fun roundGlass(): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(
            GlassWidgetKit.color(
                ctx, R.attr.glassFillStrong, if (GlassWidgetKit.isNight(ctx)) 0x2BFFFFFF else 0xC7FFFFFF.toInt(),
            )
        )
        setStroke(maxOf(1, px(1f)), glassStroke)
    }

    fun drawable(@DrawableRes id: Int): Drawable? = ContextCompat.getDrawable(ctx, id)
}
