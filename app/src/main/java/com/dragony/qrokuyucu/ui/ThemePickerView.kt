package com.dragony.qrokuyucu.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Appearance picker for the settings screen:
 *  - five mini phone previews (System / Light / Dark / Pure black / Pure white), drawn in code
 *    with each mode's own colors and the chosen accent, with a ring around the selected one;
 *  - a row of six accent swatches (ThemeManager.Accent primary→secondary gradient).
 *
 * API: [mode], [accent] (setting them in code doesn't call the listeners),
 * [setOnModeSelectedListener], [setOnAccentSelectedListener].
 */
class ThemePickerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun px(v: Float): Int = (v * density).roundToInt()

    private val modes: Array<ThemeManager.Mode> = ThemeManager.Mode.values()
    private val accents: Array<ThemeManager.Accent> = ThemeManager.Accent.values()

    private val modeItems = ArrayList<LinearLayout>()
    private val modePreviews = ArrayList<ModePreviewView>()
    private val modeLabels = ArrayList<TextView>()
    private val swatches = ArrayList<SwatchView>()
    private val accentName: TextView

    private var currentMode: ThemeManager.Mode = ThemeManager.Mode.SYSTEM
    private var currentAccent: ThemeManager.Accent = ThemeManager.Accent.VIOLET

    private var modeListener: ((ThemeManager.Mode) -> Unit)? = null
    private var accentListener: ((ThemeManager.Accent) -> Unit)? = null

    private val onSurface = GlassWidgetKit.onSurface(context)
    private val muted = GlassWidgetKit.muted(context)

    var mode: ThemeManager.Mode
        get() = currentMode
        set(value) {
            currentMode = value
            refreshModes(animate = isAttachedToWindow)
        }

    var accent: ThemeManager.Accent
        get() = currentAccent
        set(value) {
            currentAccent = value
            refreshAccents(animate = isAttachedToWindow)
        }

    init {
        orientation = VERTICAL

        // ----- Appearance modes -----
        val modesRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.TOP
        }
        for (m in modes) {
            val preview = ModePreviewView(context, m)
            val label = TextView(context).apply {
                text = context.getString(ThemeManager.modeLabelRes(m))
                gravity = Gravity.CENTER
                maxLines = 2
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = GlassWidgetKit.font(context, GlassWidgetKit.Weight.MEDIUM)
                setTextColor(muted)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val item = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                contentDescription = label.text
                setPadding(px(1f), 0, px(1f), px(2f))
                addView(preview, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                addView(
                    label,
                    LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = px(6f) },
                )
                setOnClickListener { userPickMode(m) }
            }
            radioSemantics(item)
            pressScale(item, 0.94f)
            modesRow.addView(item, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            modeItems.add(item)
            modePreviews.add(preview)
            modeLabels.add(label)
        }
        addView(modesRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // ----- Hairline -----
        val line = View(context).apply { setBackgroundColor(ColorUtils.setAlphaComponent(onSurface, 0x1F)) }
        addView(
            line,
            LayoutParams(LayoutParams.MATCH_PARENT, maxOf(1, px(0.5f))).apply {
                topMargin = px(16f)
                bottomMargin = px(12f)
            },
        )

        // ----- Accent header: "Color" ··· current name -----
        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            setText(com.dragony.qrokuyucu.R.string.s_accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = GlassWidgetKit.font(context, GlassWidgetKit.Weight.REGULAR)
            setTextColor(onSurface)
        }
        accentName = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = GlassWidgetKit.font(context, GlassWidgetKit.Weight.REGULAR)
            setTextColor(muted)
        }
        header.addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(accentName, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // ----- Accent swatches -----
        val swatchRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (a in accents) {
            val sw = SwatchView(context, a).apply {
                isClickable = true
                isFocusable = true
                contentDescription = context.getString(a.labelRes)
                setOnClickListener { userPickAccent(a) }
            }
            radioSemantics(sw)
            pressScale(sw, 0.88f)
            swatchRow.addView(sw, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            swatches.add(sw)
        }
        addView(
            swatchRow,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = px(10f) },
        )

        if (!isInEditMode) {
            currentMode = ThemeManager.mode(context)
            currentAccent = ThemeManager.accent(context)
        }
        refreshModes(animate = false)
        refreshAccents(animate = false)
    }

    // ---------------- Public API ----------------

    fun setOnModeSelectedListener(l: ((ThemeManager.Mode) -> Unit)?) {
        modeListener = l
    }

    fun setOnAccentSelectedListener(l: ((ThemeManager.Accent) -> Unit)?) {
        accentListener = l
    }

    // ---------------- Selection ----------------

    private fun userPickMode(m: ThemeManager.Mode) {
        if (m == currentMode) return
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        currentMode = m
        refreshModes(animate = true)
        modeListener?.invoke(m)
    }

    private fun userPickAccent(a: ThemeManager.Accent) {
        if (a == currentAccent) return
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        currentAccent = a
        refreshAccents(animate = true)
        accentListener?.invoke(a)
    }

    private fun refreshModes(animate: Boolean) {
        val ring = currentAccent.primary
        val medium = GlassWidgetKit.font(context, GlassWidgetKit.Weight.MEDIUM)
        val semibold = GlassWidgetKit.font(context, GlassWidgetKit.Weight.SEMIBOLD)
        for (i in modes.indices) {
            val on = modes[i] == currentMode
            modeItems[i].isSelected = on
            modePreviews[i].setSelectedState(on, animate)
            modePreviews[i].ringColor = ring
            modeLabels[i].typeface = if (on) semibold else medium
            modeLabels[i].setTextColor(if (on) onSurface else muted)
        }
    }

    private fun refreshAccents(animate: Boolean) {
        for (i in accents.indices) {
            val on = accents[i] == currentAccent
            swatches[i].isSelected = on
            swatches[i].setSelectedState(on, animate)
        }
        accentName.text = context.getString(currentAccent.labelRes)
        for (p in modePreviews) {
            p.accentPrimary = currentAccent.primary
            p.accentSecondary = currentAccent.secondary
            p.ringColor = currentAccent.primary
            p.invalidate()
        }
    }

    // ---------------- Helpers ----------------

    private fun radioSemantics(v: View) {
        ViewCompat.setAccessibilityDelegate(v, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = RadioButton::class.java.name
                info.isCheckable = true
                info.isChecked = host.isSelected
            }
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun pressScale(v: View, scale: Float) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(scale).scaleY(scale)
                    .setDuration(110L).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f)
                    .setDuration(320L).setInterpolator(OvershootInterpolator(2.2f)).start()
            }
            false
        }
    }

    /** Animates a 0..1 "selected" fraction for a child view. */
    private class SelectAnim(private val target: View) {
        var value = 0f
            private set
        private var animator: ValueAnimator? = null

        fun set(on: Boolean, animate: Boolean) {
            val to = if (on) 1f else 0f
            animator?.cancel()
            if (!animate) {
                value = to
                target.invalidate()
                return
            }
            animator = ValueAnimator.ofFloat(value, to).apply {
                duration = 260L
                interpolator = DecelerateInterpolator(1.5f)
                addUpdateListener {
                    value = it.animatedValue as Float
                    target.invalidate()
                }
                start()
            }
        }

        fun cancel() {
            animator?.cancel()
            animator = null
        }
    }

    // ---------------- Mini phone preview ----------------

    private class Palette(
        val bgTop: Int,
        val bgBottom: Int,
        val blobs: Boolean,
        val card: Int,
        val cardStroke: Int,
        val line: Int,
        val notch: Int,
        val blobAlpha: Int,
    )

    private class ModePreviewView(context: Context, private val mode: ThemeManager.Mode) : View(context) {
        private val density = resources.displayMetrics.density
        private val sel = SelectAnim(this)

        var accentPrimary: Int = 0xFF7C3AED.toInt()
        var accentSecondary: Int = 0xFF4F46E5.toInt()
        var ringColor: Int = 0xFF7C3AED.toInt()
            set(value) {
                field = value
                invalidate()
            }

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val phone = RectF()
        private val tmp = RectF()
        private val path = Path()
        private val half = Path()

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            outline.color = ColorUtils.setAlphaComponent(GlassWidgetKit.onSurface(context), 0x24)
            outline.strokeWidth = 0.75f * density
        }

        fun setSelectedState(on: Boolean, animate: Boolean) = sel.set(on, animate)

        override fun onDetachedFromWindow() {
            sel.cancel()
            super.onDetachedFromWindow()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxW = (66f * density).roundToInt()
            val avail = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                maxW
            } else {
                MeasureSpec.getSize(widthMeasureSpec)
            }
            val w = min(avail, maxW)
            val h = (w * 1.6f).roundToInt()
            setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
        }

        private fun palette(m: ThemeManager.Mode): Palette = when (m) {
            ThemeManager.Mode.DARK -> Palette(
                bgTop = ColorUtils.blendARGB(0xFF15121F.toInt(), accentPrimary, 0.22f),
                bgBottom = 0xFF0B0A12.toInt(),
                blobs = true,
                card = 0x26FFFFFF,
                cardStroke = 0x33FFFFFF,
                line = 0x4DFFFFFF,
                notch = Color.BLACK,
                blobAlpha = 0x8C,
            )
            ThemeManager.Mode.BLACK -> Palette(
                bgTop = Color.BLACK,
                bgBottom = Color.BLACK,
                blobs = false,
                card = 0xFF0E0E10.toInt(),
                cardStroke = 0xFF1F1F23.toInt(),
                line = 0x4DFFFFFF,
                notch = 0xFF1F1F23.toInt(),
                blobAlpha = 0,
            )
            ThemeManager.Mode.WHITE -> Palette(
                bgTop = Color.WHITE,
                bgBottom = Color.WHITE,
                blobs = false,
                card = 0xFFF2F2F7.toInt(),
                cardStroke = 0xFFE5E5EA.toInt(),
                line = 0x21000000,
                notch = 0xFF1C1C1E.toInt(),
                blobAlpha = 0,
            )
            // LIGHT (SYSTEM draws LIGHT and DARK halves)
            else -> Palette(
                bgTop = ColorUtils.blendARGB(0xFFF7F6FB.toInt(), accentPrimary, 0.10f),
                bgBottom = ColorUtils.blendARGB(0xFFFFF7EF.toInt(), accentSecondary, 0.05f),
                blobs = true,
                card = 0xB8FFFFFF.toInt(),
                cardStroke = 0xF2FFFFFF.toInt(),
                line = 0x2917132B,
                notch = 0xFF1C1C1E.toInt(),
                blobAlpha = 0x80,
            )
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val ringW = 2f * density
            val gap = 2.5f * density
            val m = ringW + gap
            phone.set(m, m, w - m, h - m)
            val pr = phone.width() * 0.22f

            // Selection ring
            val s = sel.value
            if (s > 0.01f) {
                ringPaint.strokeWidth = ringW
                ringPaint.color = ringColor
                ringPaint.alpha = (255 * s).roundToInt()
                tmp.set(phone)
                val o = gap + ringW / 2f
                tmp.inset(-o, -o)
                canvas.drawRoundRect(tmp, pr + o, pr + o, ringPaint)
            }

            path.reset()
            path.addRoundRect(phone, pr, pr, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(path)
            if (mode == ThemeManager.Mode.SYSTEM) {
                // Light on the upper-left, dark on the lower-right, split diagonally.
                half.reset()
                half.moveTo(phone.left, phone.top)
                half.lineTo(phone.right, phone.top)
                half.lineTo(phone.left, phone.bottom)
                half.close()
                canvas.save()
                canvas.clipPath(half)
                drawScene(canvas, palette(ThemeManager.Mode.LIGHT))
                canvas.restore()
                half.reset()
                half.moveTo(phone.right, phone.top)
                half.lineTo(phone.right, phone.bottom)
                half.lineTo(phone.left, phone.bottom)
                half.close()
                canvas.save()
                canvas.clipPath(half)
                drawScene(canvas, palette(ThemeManager.Mode.DARK))
                canvas.restore()
            } else {
                drawScene(canvas, palette(mode))
            }
            canvas.restore()
            canvas.drawRoundRect(phone, pr, pr, outline)
        }

        private fun drawScene(c: Canvas, p: Palette) {
            val l = phone.left
            val t = phone.top
            val pw = phone.width()
            val ph = phone.height()

            // Background
            fill.shader = LinearGradient(0f, t, 0f, phone.bottom, p.bgTop, p.bgBottom, Shader.TileMode.CLAMP)
            c.drawRect(phone, fill)
            fill.shader = null

            // Soft blobs in the accent colors
            if (p.blobs) {
                blob(c, l + pw * 0.15f, t + ph * 0.22f, pw * 0.75f, ColorUtils.setAlphaComponent(accentPrimary, p.blobAlpha))
                blob(c, l + pw * 0.95f, t + ph * 0.62f, pw * 0.7f, ColorUtils.setAlphaComponent(accentSecondary, p.blobAlpha))
                blob(c, l + pw * 0.2f, t + ph * 0.95f, pw * 0.55f, ColorUtils.setAlphaComponent(0xFFF59E0B.toInt(), p.blobAlpha / 2))
            }

            // Dynamic-island style notch
            fill.color = p.notch
            tmp.set(l + pw * 0.36f, t + ph * 0.045f, l + pw * 0.64f, t + ph * 0.085f)
            c.drawRoundRect(tmp, tmp.height() / 2f, tmp.height() / 2f, fill)

            // Big card with a little ring + two text lines
            val cardR = pw * 0.12f
            tmp.set(l + pw * 0.11f, t + ph * 0.16f, phone.right - pw * 0.11f, t + ph * 0.46f)
            card(c, tmp, cardR, p)
            val cx = tmp.left + tmp.width() * 0.26f
            val cy = tmp.centerY()
            val rr = tmp.height() * 0.24f
            stroke.strokeWidth = rr * 0.42f
            stroke.color = p.line
            c.drawCircle(cx, cy, rr, stroke)
            stroke.color = accentPrimary
            c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, -90f, 240f, false, stroke)
            bar(c, tmp.left + tmp.width() * 0.5f, cy - tmp.height() * 0.14f, tmp.right - tmp.width() * 0.1f, tmp.height() * 0.11f, p.line)
            bar(c, tmp.left + tmp.width() * 0.5f, cy + tmp.height() * 0.12f, tmp.right - tmp.width() * 0.26f, tmp.height() * 0.11f, p.line)

            // Small card with two lines
            tmp.set(l + pw * 0.11f, t + ph * 0.51f, phone.right - pw * 0.11f, t + ph * 0.67f)
            card(c, tmp, cardR, p)
            bar(c, tmp.left + tmp.width() * 0.12f, tmp.centerY() - tmp.height() * 0.17f, tmp.right - tmp.width() * 0.3f, tmp.height() * 0.17f, p.line)
            bar(c, tmp.left + tmp.width() * 0.12f, tmp.centerY() + tmp.height() * 0.14f, tmp.right - tmp.width() * 0.5f, tmp.height() * 0.17f, p.line)

            // Accent pill button
            val bx = phone.centerX()
            tmp.set(bx - pw * 0.24f, t + ph * 0.77f, bx + pw * 0.24f, t + ph * 0.855f)
            fill.shader = LinearGradient(tmp.left, 0f, tmp.right, 0f, accentPrimary, accentSecondary, Shader.TileMode.CLAMP)
            c.drawRoundRect(tmp, tmp.height() / 2f, tmp.height() / 2f, fill)
            fill.shader = null
        }

        private fun blob(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
            fill.shader = RadialGradient(x, y, r, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, fill)
            fill.shader = null
        }

        private fun card(c: Canvas, r: RectF, radius: Float, p: Palette) {
            fill.color = p.card
            c.drawRoundRect(r, radius, radius, fill)
            stroke.strokeWidth = 0.75f * density
            stroke.color = p.cardStroke
            c.drawRoundRect(r, radius, radius, stroke)
        }

        private fun bar(c: Canvas, left: Float, cy: Float, right: Float, height: Float, color: Int) {
            fill.color = color
            val rr = RectF(left, cy - height / 2f, right, cy + height / 2f)
            c.drawRoundRect(rr, height / 2f, height / 2f, fill)
        }
    }

    // ---------------- Accent swatch ----------------

    private class SwatchView(context: Context, private val accent: ThemeManager.Accent) : View(context) {
        private val density = resources.displayMetrics.density
        private val sel = SelectAnim(this)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val check = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val checkPath = Path()
        private var shaderSize = -1f

        fun setSelectedState(on: Boolean, animate: Boolean) = sel.set(on, animate)

        override fun onDetachedFromWindow() {
            sel.cancel()
            super.onDetachedFromWindow()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxD = (46f * density).roundToInt()
            val avail = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                maxD
            } else {
                MeasureSpec.getSize(widthMeasureSpec)
            }
            val d = min(avail, maxD)
            setMeasuredDimension(resolveSize(d, widthMeasureSpec), resolveSize(d, heightMeasureSpec))
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val d = min(w, h)
            if (d <= 0f) return
            val cx = w / 2f
            val cy = h / 2f
            val s = sel.value

            if (shaderSize != d) {
                shaderSize = d
                fill.shader = LinearGradient(
                    cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f,
                    accent.primary, accent.secondary, Shader.TileMode.CLAMP,
                )
            }

            // Inner disc shrinks a little when selected, making room for the ring (iOS style).
            val outer = d / 2f
            val ringW = 2.2f * density
            val discR = outer - (3f + 3.5f * s) * density
            canvas.drawCircle(cx, cy, discR, fill)

            if (s > 0.01f) {
                ring.strokeWidth = ringW
                ring.color = accent.primary
                ring.alpha = (255 * s).roundToInt()
                canvas.drawCircle(cx, cy, outer - ringW / 2f - 0.5f * density, ring)

                // White check mark
                check.strokeWidth = 2.2f * density
                check.alpha = (255 * s).roundToInt()
                val k = discR * 0.5f * (0.6f + 0.4f * s)
                checkPath.reset()
                checkPath.moveTo(cx - k * 0.9f, cy + k * 0.02f)
                checkPath.lineTo(cx - k * 0.25f, cy + k * 0.65f)
                checkPath.lineTo(cx + k * 0.95f, cy - k * 0.6f)
                canvas.drawPath(checkPath, check)
            }
        }
    }
}
