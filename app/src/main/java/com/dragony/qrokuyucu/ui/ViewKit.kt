package com.dragony.qrokuyucu.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.Settings

/** Ekranlarda ortak küçük parçalar. */
object ViewKit {

    fun copy(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("value", text))
        // Android 13+ kopyalamayı kendisi gösterir
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(ctx, ctx.getString(R.string.app_copied, text), Toast.LENGTH_SHORT).show()
        }
    }

    fun tick(v: View) {
        if (Settings.haptics(v.context)) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** Renkli yuvarlak köşeli kutu içinde beyaz ikon (iOS ayarları gibi). */
    fun iconTile(ctx: Context, @DrawableRes icon: Int, color: Int, sizeDp: Int = 34): ImageView = ImageView(ctx).apply {
        val size = ctx.dp(sizeDp)
        layoutParams = LinearLayout.LayoutParams(size, size)
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(ColorUtils.blendARGB(color, Color.WHITE, 0.18f), color),
        ).apply { cornerRadius = ctx.dpf(sizeDp * 0.3f) }
        val pad = (size * 0.2f).toInt()
        setPadding(pad, pad, pad, pad)
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Kart içinde bir liste satırı: [lead] ikon/rozet, başlık + alt yazı, sağda değer. */
    class Row(val root: LinearLayout, val title: TextView, val subtitle: TextView, val value: TextView)

    fun row(ctx: Context, lead: View?, title: String, subtitle: String?, value: String?): Row {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.dp(58)
            setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
            background = ctx.getDrawable(R.drawable.bg_row_pressed)
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        if (lead != null) root.addView(lead)
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val t = TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = ctx.inter(InterWeight.MEDIUM)
            setTextColor(ctx.attrColor(com.google.android.material.R.attr.colorOnSurface))
            maxLines = 2
        }
        val s = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = ctx.inter(InterWeight.REGULAR)
            setTextColor(ctx.attrColor(R.attr.textMuted))
            if (subtitle.isNullOrEmpty()) visibility = View.GONE else text = subtitle
        }
        texts.addView(t)
        texts.addView(s)
        root.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = if (lead != null) ctx.dp(14) else 0
            marginEnd = ctx.dp(10)
        })
        val v = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = ctx.inter(InterWeight.SEMIBOLD)
            setTextColor(ctx.attrColor(com.google.android.material.R.attr.colorOnSurface))
            fontFeatureSettings = "tnum"
            gravity = Gravity.END
            maxWidth = ctx.dp(190)
            if (value.isNullOrEmpty()) visibility = View.GONE else text = value
        }
        root.addView(v)
        root.pressable(0.985f)
        return Row(root, t, s, v)
    }

    fun divider(ctx: Context, insetStartDp: Int = 16): View = View(ctx).apply {
        val on = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
        setBackgroundColor(ColorUtils.setAlphaComponent(on, 0x1C))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, ctx.dp(1) / 2)).apply {
            marginStart = ctx.dp(insetStartDp)
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Hap şeklinde seçim düğmesi (kategori çubuğu). */
    fun chip(ctx: Context, @DrawableRes icon: Int, label: String): TextView = TextView(ctx).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = ctx.inter(InterWeight.SEMIBOLD)
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        setPadding(ctx.dp(12), ctx.dp(9), ctx.dp(16), ctx.dp(9))
        compoundDrawablePadding = ctx.dp(8)
        val d = ctx.getDrawable(icon)?.mutate()
        d?.setBounds(0, 0, ctx.dp(18), ctx.dp(18))
        setCompoundDrawablesRelative(d, null, null, null)
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginEnd = ctx.dp(8) }
        pressable(0.94f)
    }

    fun styleChip(chip: TextView, selected: Boolean) {
        val ctx = chip.context
        val brand = ctx.attrColor(R.attr.brandColor)
        val onBrand = ctx.attrColor(R.attr.onBrand)
        val on = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
        chip.background = if (selected) {
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(brand, ctx.attrColor(R.attr.brandColor2)),
            ).apply { cornerRadius = ctx.dpf(999f) }
        } else {
            Glass.shape(ctx)
        }
        val fg = if (selected) onBrand else on
        chip.setTextColor(fg)
        chip.compoundDrawablesRelative[0]?.setTint(if (selected) onBrand else brand)
        chip.isSelected = selected
    }
}
