package com.dragony.qrokuyucu.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.dragony.qrokuyucu.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Cam alt sayfalar: onay, eylem listesi, metin girişi. Varsayılan AlertDialog yerine kullanılır. */
object Sheets {

    class Action(@DrawableRes val icon: Int, val label: String, val destructive: Boolean = false, val run: () -> Unit)

    private fun dialog(ctx: Context, content: View): BottomSheetDialog {
        val d = BottomSheetDialog(ctx)
        d.setContentView(content)
        d.setOnShowListener {
            val sheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
            d.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            d.behavior.skipCollapsed = true
        }
        return d
    }

    private fun base(ctx: Context, title: String?, message: String?): LinearLayout {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(ctx.dp(20), ctx.dp(10), ctx.dp(20), ctx.dp(22))
        }
        root.addView(View(ctx).apply {
            setBackgroundResource(R.drawable.bg_sheet_handle)
            alpha = 0.45f
            layoutParams = LinearLayout.LayoutParams(ctx.dp(38), ctx.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        })
        if (!title.isNullOrEmpty()) root.addView(TextView(ctx).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = ctx.inter(InterWeight.BOLD)
            setTextColor(ctx.attrColor(com.google.android.material.R.attr.colorOnSurface))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(16) }
        })
        if (!message.isNullOrEmpty()) root.addView(TextView(ctx).apply {
            text = message
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = ctx.inter(InterWeight.REGULAR)
            setTextColor(ctx.attrColor(R.attr.textMuted))
            setLineSpacing(ctx.dpf(2f), 1f)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(8) }
        })
        return root
    }

    /** Hap şeklinde büyük buton. [primary] dolgu marka rengi, değilse cam; [destructive] kırmızı. */
    fun pillButton(ctx: Context, label: String, primary: Boolean, destructive: Boolean = false): TextView = TextView(ctx).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = ctx.inter(InterWeight.SEMIBOLD)
        minHeight = ctx.dp(52)
        setPadding(ctx.dp(18), 0, ctx.dp(18), 0)
        isClickable = true
        isFocusable = true
        val red = 0xFFFF3B30.toInt()
        if (primary) {
            val c1 = if (destructive) red else ctx.attrColor(R.attr.brandColor)
            val c2 = if (destructive) 0xFFE5283A.toInt() else ctx.attrColor(R.attr.brandColor2)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2)).apply { cornerRadius = ctx.dpf(999f) }
            setTextColor(if (destructive) 0xFFFFFFFF.toInt() else ctx.attrColor(R.attr.onBrand))
        } else {
            background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassFillStrong))
            setTextColor(if (destructive) red else ctx.attrColor(com.google.android.material.R.attr.colorOnSurface))
        }
        pressable(0.97f)
    }

    fun confirm(
        ctx: Context, title: String, message: String?, confirmText: String,
        destructive: Boolean = true, cancelText: String = ctx.getString(R.string.b_cancel), onConfirm: () -> Unit,
    ): BottomSheetDialog {
        val root = base(ctx, title, message)
        lateinit var d: BottomSheetDialog
        val ok = pillButton(ctx, confirmText, primary = true, destructive = destructive)
        ok.setOnClickListener { d.dismiss(); onConfirm() }
        val cancel = pillButton(ctx, cancelText, primary = false)
        cancel.setOnClickListener { d.dismiss() }
        root.addView(ok, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(22) })
        root.addView(cancel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(10) })
        d = dialog(ctx, root)
        d.show()
        return d
    }

    /** iOS eylem sayfası gibi: cam kart içinde ikonlu satırlar + Vazgeç. */
    fun actions(ctx: Context, title: String?, actions: List<Action>, message: String? = null): BottomSheetDialog {
        val root = base(ctx, title, message)
        lateinit var d: BottomSheetDialog
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.shape(ctx, radiusPx = ctx.dpf(22f))
            clipToOutline = true
        }
        val onSurface = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
        val brand = ctx.attrColor(R.attr.brandColor)
        val red = 0xFFFF3B30.toInt()
        actions.forEachIndexed { i, a ->
            if (i > 0) card.addView(View(ctx).apply {
                setBackgroundColor(ColorUtils.setAlphaComponent(onSurface, 0x1C))
                layoutParams = LinearLayout.LayoutParams(-1, maxOf(1, ctx.dp(1) / 2)).apply { marginStart = ctx.dp(54) }
            })
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = ctx.dp(54)
                setPadding(ctx.dp(16), 0, ctx.dp(16), 0)
                setBackgroundResource(R.drawable.bg_row_pressed)
                isClickable = true
                isFocusable = true
            }
            row.addView(ImageView(ctx).apply {
                setImageResource(a.icon)
                imageTintList = ColorStateList.valueOf(if (a.destructive) red else brand)
                layoutParams = LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22))
            })
            row.addView(TextView(ctx).apply {
                text = a.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = ctx.inter(InterWeight.MEDIUM)
                setTextColor(if (a.destructive) red else onSurface)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ctx.dp(16) }
            })
            row.setOnClickListener { d.dismiss(); a.run() }
            row.pressable(0.985f)
            card.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(16) })
        val cancel = pillButton(ctx, ctx.getString(R.string.b_cancel), primary = false)
        cancel.setOnClickListener { d.dismiss() }
        root.addView(cancel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(12) })
        d = dialog(ctx, root)
        d.show()
        return d
    }

    /** Tek satırlık metin girişi (EditText XML'den: res/layout/sheet_input.xml). */
    fun input(
        ctx: Context, title: String, initial: String, hint: String, okText: String = ctx.getString(R.string.b_save),
        onDone: (String) -> Unit,
    ): BottomSheetDialog {
        val view = LayoutInflater.from(ctx).inflate(R.layout.sheet_input, null, false)
        view.findViewById<TextView>(R.id.si_title).text = title
        val field = view.findViewById<EditText>(R.id.si_field)
        field.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassField), radiusPx = ctx.dpf(16f))
        field.hint = hint
        field.setText(initial)
        field.setSelection(field.text.length)
        lateinit var d: BottomSheetDialog
        val buttons = view.findViewById<LinearLayout>(R.id.si_buttons)
        val ok = pillButton(ctx, okText, primary = true)
        val cancel = pillButton(ctx, ctx.getString(R.string.b_cancel), primary = false)
        buttons.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ctx.dp(6) })
        buttons.addView(ok, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ctx.dp(6) })
        fun done() { d.dismiss(); onDone(field.text.toString().trim()) }
        ok.setOnClickListener { done() }
        cancel.setOnClickListener { d.dismiss() }
        field.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { done(); true } else false }
        d = dialog(ctx, view)
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.setOnShowListener {
            val sheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
            d.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            d.behavior.skipCollapsed = true
            field.requestFocus()
        }
        d.show()
        return d
    }
}
