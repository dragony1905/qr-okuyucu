package com.dragony.qrokuyucu.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Switch
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import com.dragony.qrokuyucu.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * iOS-style toggle: a 51×31dp pill track (brand color when on, soft gray when off) with a white
 * thumb that slides with a smooth color crossfade. Tap or drag the thumb; the thumb stretches
 * a little while pressed, like on iOS.
 *
 * API: [isChecked] (setting it notifies the listener when the value changes, like a
 * CompoundButton), [setChecked] with an explicit animate flag, [toggle], and
 * [setOnCheckedChangeListener]. XML: app:gs_checked, app:gs_onColor.
 */
class GlassSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var checked = false

    /** 0 = off position, 1 = on position (visual). */
    private var progress = 0f

    /** 0..1, how much the thumb is stretched by a press. */
    private var press = 0f

    private var onColor: Int
    private var offColor: Int
    private val thumbColor = Color.WHITE

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fakeShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val thumbRect = RectF()

    private var moveAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null

    private var listener: ((GlassSwitch, Boolean) -> Unit)? = null
    private var broadcasting = false

    // Touch state
    private var downX = 0f
    private var dragging = false
    private var dragStartProgress = 0f

    var isChecked: Boolean
        get() = checked
        set(value) = setChecked(value, animate = isLaidOut && isAttachedToWindow)

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.GlassSwitch, defStyleAttr, 0)
        checked = a.getBoolean(R.styleable.GlassSwitch_gs_checked, false)
        val customOn = if (a.hasValue(R.styleable.GlassSwitch_gs_onColor)) {
            a.getColor(R.styleable.GlassSwitch_gs_onColor, 0)
        } else {
            null
        }
        a.recycle()

        val onSurface = GlassWidgetKit.onSurface(context)
        val night = GlassWidgetKit.isNight(context)
        onColor = customOn ?: GlassWidgetKit.brand(context)
        // Soft gray, tinted by the glass stroke so it sits nicely on frosted cards.
        val stroke = GlassWidgetKit.color(context, R.attr.glassStroke, Color.TRANSPARENT)
        val gray = ColorUtils.setAlphaComponent(onSurface, if (night) 0x3D else 0x29)
        offColor = ColorUtils.compositeColors(gray, ColorUtils.setAlphaComponent(stroke, 0x40))

        thumbPaint.color = thumbColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Hardware-accelerated shadows on shapes work from Android 9.
            thumbPaint.setShadowLayer(3f * density, 0f, 1.5f * density, 0x33000000)
        }
        fakeShadowPaint.color = 0x1F000000
        thumbEdgePaint.style = Paint.Style.STROKE
        thumbEdgePaint.strokeWidth = 0.5f * density
        thumbEdgePaint.color = 0x14000000

        progress = if (checked) 1f else 0f
        isClickable = true
        isFocusable = true
        updateStateDescription()
    }

    /** Listener is called whenever the value changes (by the user or in code). */
    fun setOnCheckedChangeListener(l: ((GlassSwitch, Boolean) -> Unit)?) {
        listener = l
    }

    /** Sets the value; [animate] slides the thumb instead of jumping. */
    fun setChecked(value: Boolean, animate: Boolean) {
        if (checked == value) {
            // Make sure the thumb rests in the right place (e.g. after a cancelled drag).
            if (animate) animateTo(value) else snapTo(value)
            return
        }
        checked = value
        if (animate) animateTo(value) else snapTo(value)
        updateStateDescription()
        if (broadcasting) return
        broadcasting = true
        try {
            listener?.invoke(this, value)
        } finally {
            broadcasting = false
        }
    }

    /** Flips the value with animation and a light haptic tick, like a user tap. */
    fun toggle() {
        userSet(!checked)
    }

    private fun userSet(value: Boolean) {
        if (value != checked) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        setChecked(value, animate = isLaidOut && isAttachedToWindow)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        invalidate()
    }

    // ---------------- Measuring & drawing ----------------

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (51f * density).roundToInt() + paddingLeft + paddingRight
        val h = (31f * density).roundToInt() + paddingTop + paddingBottom
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    private fun isRtl(): Boolean = layoutDirection == View.LAYOUT_DIRECTION_RTL

    override fun onDraw(canvas: Canvas) {
        val cw = (width - paddingLeft - paddingRight).toFloat()
        val ch = (height - paddingTop - paddingBottom).toFloat()
        if (cw <= 0f || ch <= 0f) return
        // Keep the iOS proportions inside whatever box we're given.
        val th = min(ch, cw * 31f / 51f)
        val tw = th * 51f / 31f
        val left = paddingLeft + (cw - tw) / 2f
        val top = paddingTop + (ch - th) / 2f
        trackRect.set(left, top, left + tw, top + th)

        val saved = if (!isEnabled) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), 115) else -1

        val p = progress.coerceIn(0f, 1f)
        trackPaint.color = ColorUtils.blendARGB(offColor, onColor, p)
        val r = th / 2f
        canvas.drawRoundRect(trackRect, r, r, trackPaint)

        val inset = th * 2f / 31f
        val thumbD = th - inset * 2f
        val thumbW = thumbD + press * thumbD * 0.24f
        val travel = tw - inset * 2f - thumbW
        val pos = if (isRtl()) 1f - p else p
        val tl = left + inset + travel * pos
        thumbRect.set(tl, top + inset, tl + thumbW, top + inset + thumbD)
        val tr = thumbD / 2f

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            // Simple soft shadow for older versions.
            thumbRect.offset(0f, 1.2f * density)
            canvas.drawRoundRect(thumbRect, tr, tr, fakeShadowPaint)
            thumbRect.offset(0f, -1.2f * density)
        }
        canvas.drawRoundRect(thumbRect, tr, tr, thumbPaint)
        canvas.drawRoundRect(thumbRect, tr, tr, thumbEdgePaint)

        if (saved >= 0) canvas.restoreToCount(saved)
    }

    // ---------------- Animation ----------------

    private fun snapTo(value: Boolean) {
        moveAnimator?.cancel()
        progress = if (value) 1f else 0f
        invalidate()
    }

    private fun animateTo(value: Boolean) {
        val target = if (value) 1f else 0f
        moveAnimator?.cancel()
        if (progress == target) {
            invalidate()
            return
        }
        val distance = abs(target - progress)
        moveAnimator = ValueAnimator.ofFloat(progress, target).apply {
            duration = (140 + 160 * distance).toLong()
            interpolator = PathInterpolator(0.3f, 0.9f, 0.3f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animatePress(down: Boolean) {
        val target = if (down) 1f else 0f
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
        progress = if (checked) 1f else 0f
        super.onDetachedFromWindow()
    }

    // ---------------- Touch ----------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                dragging = false
                dragStartProgress = progress
                isPressed = true
                animatePress(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.x - downX) > touchSlop) {
                    dragging = true
                    moveAnimator?.cancel()
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val th = min(
                        (height - paddingTop - paddingBottom).toFloat(),
                        (width - paddingLeft - paddingRight) * 31f / 51f,
                    )
                    val tw = th * 51f / 31f
                    // Thumb travel = track width minus thumb diameter minus both insets = tw - th.
                    val travel = max(1f, tw - th)
                    var delta = (event.x - downX) / travel
                    if (isRtl()) delta = -delta
                    progress = (dragStartProgress + delta).coerceIn(0f, 1f)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                animatePress(false)
                if (dragging) {
                    dragging = false
                    userSet(progress >= 0.5f)
                } else {
                    performClick()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                animatePress(false)
                if (dragging) {
                    dragging = false
                    animateTo(checked)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        toggle()
        return super.performClick()
    }

    // ---------------- Accessibility ----------------

    private fun updateStateDescription() {
        ViewCompat.setStateDescription(
            this,
            context.getString(if (checked) R.string.s_switch_on else R.string.s_switch_off),
        )
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true
        info.isChecked = checked
    }

    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.isChecked = checked
    }
}
