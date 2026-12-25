package com.dragony.qrokuyucu.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.dragony.qrokuyucu.R
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * iOS-style segmented control: a rounded pill track with a raised "thumb" that slides between
 * segments (tap a segment, or drag the thumb). Labels use Inter Medium (selected: SemiBold).
 *
 * API: [setSegments], [selectedIndex] (setting it in code animates but does NOT call the
 * listener), [setSelectedIndex] with an animate flag, [setOnSegmentSelectedListener] (called only
 * when the user picks a different segment). XML: app:seg_entries (string-array),
 * app:seg_selectedIndex.
 */
class GlassSegmentedControl @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val labels = ArrayList<String>()
    private var selected = 0

    /** Thumb position in segment units (0 = first segment). */
    private var thumbPos = 0f

    /** 0..1: thumb shrinks slightly while pressed. */
    private var press = 0f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fakeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val separatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val thumbRect = RectF()

    private val textColor: Int
    private val textColorIdle: Int

    private var moveAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null
    private var listener: ((Int) -> Unit)? = null

    // Touch state for dragging the thumb
    private var downX = 0f
    private var downOnThumb = false
    private var dragging = false

    var selectedIndex: Int
        get() = selected
        set(value) = setSelectedIndex(value, animate = isLaidOut && isAttachedToWindow)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setWillNotDraw(false)
        val pad = (3f * density).roundToInt()
        setPadding(pad, pad, pad, pad)
        minimumHeight = (40f * density).roundToInt()

        val onSurface = GlassWidgetKit.onSurface(context)
        val night = GlassWidgetKit.isNight(context)
        textColor = onSurface
        textColorIdle = ColorUtils.setAlphaComponent(onSurface, 0xC8)

        val glassFill = GlassWidgetKit.color(context, R.attr.glassFill, Color.TRANSPARENT)
        val stroke = GlassWidgetKit.color(context, R.attr.glassStroke, Color.TRANSPARENT)
        val fillStrong = GlassWidgetKit.color(
            context,
            R.attr.glassFillStrong,
            if (night) 0x2BFFFFFF else 0xC7FFFFFF.toInt(),
        )
        // Track: the glass fill, a touch darker so it reads as a recessed groove.
        trackPaint.color = ColorUtils.compositeColors(
            ColorUtils.setAlphaComponent(onSurface, if (night) 0x1A else 0x12),
            glassFill,
        )
        trackStrokePaint.style = Paint.Style.STROKE
        trackStrokePaint.strokeWidth = 1f * density
        trackStrokePaint.color = stroke
        // Thumb: white on light themes, a lifted glass gray on dark ones.
        thumbPaint.color = if (night) {
            ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(onSurface, 0x2E),
                // Yarı saydam cam rengini koyu bir zemin üstünde opak yap (alfa'yı 0xFF yapmak beyaz veriyordu)
                ColorUtils.compositeColors(fillStrong, 0xFF26242E.toInt()),
            )
        } else {
            Color.WHITE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            thumbPaint.setShadowLayer(4f * density, 0f, 1.5f * density, if (night) 0x55000000 else 0x24000000)
        }
        fakeShadowPaint.color = if (night) 0x33000000 else 0x14000000
        thumbEdgePaint.style = Paint.Style.STROKE
        thumbEdgePaint.strokeWidth = 0.5f * density
        thumbEdgePaint.color = if (night) 0x1FFFFFFF else 0x0F000000
        separatorPaint.color = ColorUtils.setAlphaComponent(onSurface, 0x26)
        separatorPaint.strokeWidth = 1f * density

        val a = context.obtainStyledAttributes(attrs, R.styleable.GlassSegmentedControl, defStyleAttr, 0)
        val entries = a.getTextArray(R.styleable.GlassSegmentedControl_seg_entries)
        val initial = a.getInt(R.styleable.GlassSegmentedControl_seg_selectedIndex, 0)
        a.recycle()
        if (entries != null && entries.isNotEmpty()) {
            setSegments(entries.map { it.toString() })
            setSelectedIndex(initial, animate = false)
        }
    }

    // ---------------- Public API ----------------

    fun setSegments(labels: List<String>) {
        this.labels.clear()
        this.labels.addAll(labels)
        removeAllViews()
        labels.forEachIndexed { i, label ->
            val tv = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                includeFontPadding = false
                val h = (8f * density).roundToInt()
                setPadding(h, 0, h, 0)
                minHeight = (34f * density).roundToInt()
                isClickable = true
                isFocusable = true
                background = null
                setOnClickListener { userSelect(i) }
            }
            ViewCompat.setAccessibilityDelegate(tv, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = host.isSelected
                }
            })
            addView(tv, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        selected = selected.coerceIn(0, maxOf(0, labels.size - 1))
        thumbPos = selected.toFloat()
        refreshLabels()
        requestLayout()
        invalidate()
    }

    /** Selects [index]; [animate] slides the thumb. Doesn't call the listener. */
    fun setSelectedIndex(index: Int, animate: Boolean) {
        if (labels.isEmpty()) {
            selected = index.coerceAtLeast(0)
            return
        }
        val i = index.coerceIn(0, labels.size - 1)
        selected = i
        refreshLabels()
        if (animate) animateThumbTo(i) else {
            moveAnimator?.cancel()
            thumbPos = i.toFloat()
            invalidate()
        }
    }

    /** Called with the new index when the user picks a different segment. */
    fun setOnSegmentSelectedListener(l: ((Int) -> Unit)?) {
        listener = l
    }

    // ---------------- Selection ----------------

    private fun userSelect(index: Int) {
        if (!isEnabled) return
        if (index == selected) {
            animateThumbTo(index)
            return
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        setSelectedIndex(index, animate = true)
        listener?.invoke(index)
    }

    private fun refreshLabels() {
        val medium = GlassWidgetKit.font(context, GlassWidgetKit.Weight.MEDIUM)
        val semibold = GlassWidgetKit.font(context, GlassWidgetKit.Weight.SEMIBOLD)
        for (i in 0 until childCount) {
            val tv = getChildAt(i) as? TextView ?: continue
            val on = i == selected
            tv.isSelected = on
            tv.typeface = if (on) semibold else medium
            tv.setTextColor(if (on) textColor else textColorIdle)
        }
    }

    // ---------------- Animation ----------------

    private fun animateThumbTo(index: Int) {
        moveAnimator?.cancel()
        val target = index.toFloat()
        if (thumbPos == target) {
            invalidate()
            return
        }
        val distance = abs(target - thumbPos)
        moveAnimator = ValueAnimator.ofFloat(thumbPos, target).apply {
            duration = (220 + 60 * distance).toLong().coerceAtMost(380L)
            interpolator = PathInterpolator(0.25f, 0.9f, 0.3f, 1f)
            addUpdateListener {
                thumbPos = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animatePress(down: Boolean) {
        val target = if (down) 1f else 0f
        if (press == target && pressAnimator == null) return
        pressAnimator?.cancel()
        pressAnimator = ValueAnimator.ofFloat(press, target).apply {
            duration = if (down) 120L else 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                press = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        moveAnimator?.cancel()
        pressAnimator?.cancel()
        moveAnimator = null
        pressAnimator = null
        press = 0f
        thumbPos = selected.toFloat()
        super.onDetachedFromWindow()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        for (i in 0 until childCount) getChildAt(i).isEnabled = enabled
        alpha = if (enabled) 1f else 0.45f
    }

    // ---------------- Drawing ----------------

    /** Left/right of the thumb for a fractional position, following the real child bounds (RTL-safe). */
    private fun thumbBounds(pos: Float, out: RectF) {
        val n = childCount
        if (n == 0) {
            out.setEmpty()
            return
        }
        val p = pos.coerceIn(0f, (n - 1).toFloat())
        val i = floor(p).toInt().coerceIn(0, n - 1)
        val f = p - i
        val a = getChildAt(i)
        val b = getChildAt((i + 1).coerceAtMost(n - 1))
        val l = a.left + (b.left - a.left) * f
        val r = a.right + (b.right - a.right) * f
        out.set(l, paddingTop.toFloat(), r, (height - paddingBottom).toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Track
        rect.set(0f, 0f, w, h)
        val r = h / 2f
        canvas.drawRoundRect(rect, r, r, trackPaint)
        val half = trackStrokePaint.strokeWidth / 2f
        rect.inset(half, half)
        canvas.drawRoundRect(rect, r - half, r - half, trackStrokePaint)

        val n = childCount
        if (n == 0) return

        // Hairline separators between segments, faded out next to the thumb (like iOS).
        for (i in 0 until n - 1) {
            val a = getChildAt(i)
            val b = getChildAt(i + 1)
            val x = (minOf(a.right, b.right) + maxOf(a.left, b.left)) / 2f
            val near = minOf(abs(thumbPos - i), abs(thumbPos - (i + 1)))
            val alpha = near.coerceIn(0f, 1f)
            if (alpha <= 0.01f) continue
            val base = separatorPaint.color
            separatorPaint.alpha = (Color.alpha(base) * alpha).roundToInt().coerceIn(0, 255)
            canvas.drawLine(x, h * 0.28f, x, h * 0.72f, separatorPaint)
            separatorPaint.color = base
        }

        // Thumb
        thumbBounds(thumbPos, thumbRect)
        val shrink = press * 0.04f
        val dx = thumbRect.width() * shrink / 2f
        val dy = thumbRect.height() * shrink / 2f
        thumbRect.inset(dx, dy)
        val tr = thumbRect.height() / 2f
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            thumbRect.offset(0f, 1f * density)
            canvas.drawRoundRect(thumbRect, tr, tr, fakeShadowPaint)
            thumbRect.offset(0f, -1f * density)
        }
        canvas.drawRoundRect(thumbRect, tr, tr, thumbPaint)
        canvas.drawRoundRect(thumbRect, tr, tr, thumbEdgePaint)
    }

    // ---------------- Touch (dragging the thumb) ----------------

    private fun indexAt(x: Float): Int {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (x >= c.left && x < c.right) return i
        }
        return -1
    }

    /** Fractional segment position whose centre is under [x]. */
    private fun positionAt(x: Float): Float {
        val n = childCount
        if (n == 0) return 0f
        val first = getChildAt(0)
        val last = getChildAt(n - 1)
        val c0 = (first.left + first.right) / 2f
        val c1 = (last.left + last.right) / 2f
        if (n == 1 || c1 == c0) return 0f
        return ((x - c0) / (c1 - c0) * (n - 1)).coerceIn(0f, (n - 1).toFloat())
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                dragging = false
                downOnThumb = indexAt(ev.x) == selected
                if (downOnThumb) animatePress(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (downOnThumb && !dragging && abs(ev.x - downX) > touchSlop) {
                    dragging = true
                    moveAnimator?.cancel()
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (downOnThumb) animatePress(false)
                downOnThumb = false
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                thumbPos = positionAt(event.x)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                downOnThumb = false
                animatePress(false)
                val idx = thumbPos.roundToInt().coerceIn(0, maxOf(0, childCount - 1))
                if (idx != selected) userSelect(idx) else animateThumbTo(idx)
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                downOnThumb = false
                animatePress(false)
                animateThumbTo(selected)
            }
        }
        return true
    }
}
