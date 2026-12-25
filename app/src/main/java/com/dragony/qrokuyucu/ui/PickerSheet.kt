package com.dragony.qrokuyucu.ui

import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.NestedScrollView
import com.dragony.qrokuyucu.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.text.Normalizer
import java.util.Locale

/** Seçim listesindeki bir satır. [lead] bayrak emojisi ya da kısa simge. */
class PickItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val lead: String,
    val keywords: String = "",
)

/**
 * Aramalı cam alt sayfa: birim ya da para birimi seçmek için. Seçili satırda onay işareti olur.
 */
object PickerSheet {

    fun show(
        ctx: Context,
        title: String,
        items: List<PickItem>,
        selectedId: String?,
        onPick: (PickItem) -> Unit,
    ) {
        val dialog = BottomSheetDialog(ctx)
        val view = LayoutInflater.from(ctx).inflate(R.layout.sheet_picker, null, false)
        dialog.setContentView(view)
        view.findViewById<TextView>(R.id.pk_title).text = title
        val search = view.findViewById<EditText>(R.id.pk_search)
        val list = view.findViewById<LinearLayout>(R.id.pk_list)
        val empty = view.findViewById<TextView>(R.id.pk_empty)
        val clear = view.findViewById<ImageView>(R.id.pk_clear)
        search.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassField), radiusPx = ctx.dpf(16f))

        val onSurface = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
        val muted = ctx.attrColor(R.attr.textMuted)
        val brand = ctx.attrColor(R.attr.brandColor)

        fun render(q: String) {
            list.removeAllViews()
            val nq = norm(q)
            val shown = if (nq.isEmpty()) items else items.filter {
                norm(it.title + " " + it.subtitle + " " + it.id + " " + it.keywords + " " + it.lead).contains(nq)
            }
            empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
            shown.forEachIndexed { i, item ->
                if (i > 0) list.addView(View(ctx).apply {
                    setBackgroundColor(ColorUtils.setAlphaComponent(onSurface, 0x1A))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, ctx.dp(1) / 2))
                        .apply { marginStart = ctx.dp(70) }
                })
                list.addView(row(ctx, item, item.id == selectedId, onSurface, muted, brand) {
                    dialog.dismiss()
                    onPick(item)
                })
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                render(s?.toString() ?: "")
            }
        })
        clear.setOnClickListener { search.setText("") }
        render("")

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundResource(android.R.color.transparent)
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
            // Seçili satıra kaydır
            val scroll = view.findViewById<NestedScrollView>(R.id.pk_scroll)
            val idx = items.indexOfFirst { it.id == selectedId }
            if (idx > 3) scroll.post {
                val child = list.getChildAt(idx * 2)
                if (child != null) scroll.scrollTo(0, (child.top - ctx.dp(80)).coerceAtLeast(0))
            }
        }
        dialog.show()
    }

    private fun row(
        ctx: Context, item: PickItem, selected: Boolean, onSurface: Int, muted: Int, brand: Int, click: () -> Unit,
    ): View {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.dp(60)
            setPadding(ctx.dp(16), ctx.dp(8), ctx.dp(16), ctx.dp(8))
            background = ctx.getDrawable(R.drawable.bg_row_pressed)
            isClickable = true
            isFocusable = true
            setOnClickListener { click() }
        }
        val badge = TextView(ctx).apply {
            text = item.lead
            gravity = Gravity.CENTER
            maxLines = 1
            val emoji = item.lead.codePoints().anyMatch { it > 0x2000 }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (emoji) 24f else if (item.lead.length > 4) 11f else 14f)
            typeface = ctx.inter(InterWeight.SEMIBOLD)
            setTextColor(if (selected) ctx.attrColor(R.attr.onBrand) else brand)
            background = Glass.shape(
                ctx,
                fill = if (selected) brand else ctx.attrColor(R.attr.glassTint),
                stroke = android.graphics.Color.TRANSPARENT,
                radiusPx = ctx.dpf(14f),
            )
        }
        root.addView(badge, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(ctx).apply {
            text = item.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = ctx.inter(if (selected) InterWeight.SEMIBOLD else InterWeight.MEDIUM)
            setTextColor(onSurface)
        })
        if (item.subtitle.isNotEmpty()) texts.addView(TextView(ctx).apply {
            text = item.subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = ctx.inter(InterWeight.REGULAR)
            setTextColor(muted)
        })
        root.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = ctx.dp(14)
        })
        if (selected) root.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_check)
            imageTintList = ColorStateList.valueOf(brand)
        }, LinearLayout.LayoutParams(ctx.dp(22), ctx.dp(22)))
        root.pressable(0.98f)
        return root
    }

    /** Küçük harf, Türkçe karakterler ve aksanlar sadeleşmiş. */
    fun norm(s: String): String {
        val lower = s.lowercase(Locale.ROOT).replace('ı', 'i').replace('İ', 'i')
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()
    }
}
