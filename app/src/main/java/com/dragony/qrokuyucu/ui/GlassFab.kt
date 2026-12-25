package com.dragony.qrokuyucu.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import androidx.core.graphics.ColorUtils
import com.dragony.qrokuyucu.R
import kotlin.math.min

/**
 * Floating glass "+" button: a circle filled with the accent gradient, a frosted highlight on the
 * upper half, a bright 1dp rim, a soft colored shadow and a white rounded "+" glyph.
 * Presses shrink it to 0.92 and it springs back; [show] / [hide] scale and fade it.
 * Use a fixed size (60dp) in the layout.
 */
class GlassFab @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val brand = context.attrColor(R.attr.brandColor, 0xFF7C3AED.toInt())
    private val brand2 = context.attrColor(R.attr.brandColor2, 0xFF4F46E5.toInt())
    private val brandLight = context.attrColor(R.attr.brandColorLight, 0xFFA78BFA.toInt())
    private val glyphColor = context.attrColor(R.attr.onBrand, Color.WHITE)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(1f)
        color = ColorUtils.setAlphaComponent(Color.WHITE, 0x99)
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(1f)
        color = ColorUtils.setAlphaComponent(Color.BLACK, 0x1A)
    }
    private val plusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(2.5f)
        strokeCap = Paint.Cap.ROUND
        color = glyphColor
    }
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(Color.BLACK, 0x22)
    }
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dpf(2f)
        color = glyphColor
    }

    private val circle = RectF()
    private val sheenRect = RectF()
    private var pressedNow = false
    private var shown = true

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        // Soft colored shadow from an oval outline
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val s = min(view.width, view.height)
                val l = (view.width - s) / 2
                val t = (view.height - s) / 2
                outline.setOval(l, t, l + s, t + s)
            }
        }
        elevation = context.dpf(10f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            outlineSpotShadowColor = brand
            outlineAmbientShadowColor = brand
        }
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val s = min(w, h).toFloat()
        val l = (w - s) / 2f
        val t = (h - s) / 2f
        circle.set(l, t, l + s, t + s)
        fillPaint.shader = LinearGradient(
            circle.left, circle.top, circle.right, circle.bottom,
            intArrayOf(brandLight, brand, brand2), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        // Frosted highlight: white fading out towards the middle
        sheenRect.set(circle.left + s * 0.08f, circle.top + s * 0.04f, circle.right - s * 0.08f, circle.top + s * 0.62f)
        sheenPaint.shader = LinearGradient(
            0f, sheenRect.top, 0f, sheenRect.bottom,
            intArrayOf(ColorUtils.setAlphaComponent(Color.WHITE, 0x66), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        invalidateOutline()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (circle.isEmpty) return
        val cx = circle.centerX()
        val cy = circle.centerY()
        val r = circle.width() / 2f

        canvas.drawCircle(cx, cy, r, fillPaint)
        canvas.drawOval(sheenRect, sheenPaint)
        if (pressedNow) canvas.drawCircle(cx, cy, r, pressPaint)

        // Rim: bright outer edge, faint inner shade
        val half = rimPaint.strokeWidth / 2f
        canvas.drawCircle(cx, cy, r - half, rimPaint)
        canvas.drawCircle(cx, cy, r - half - context.dpf(1f), innerRimPaint)

        // "+" glyph
        val arm = r * 0.36f
        canvas.drawLine(cx - arm, cy, cx + arm, cy, plusPaint)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, plusPaint)

        if (isFocused) canvas.drawCircle(cx, cy, r - context.dpf(4f), focusPaint)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> setPressedLook(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> setPressedLook(false)
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        return super.performClick()
    }

    private fun setPressedLook(down: Boolean) {
        if (pressedNow == down) return
        pressedNow = down
        invalidate()
        if (!ValueAnimator.areAnimatorsEnabled() || !shown) return
        if (down) {
            animate().scaleX(0.92f).scaleY(0.92f).setDuration(120L)
                .setInterpolator(DecelerateInterpolator()).start()
        } else {
            animate().scaleX(1f).scaleY(1f).setDuration(380L)
                .setInterpolator(OvershootInterpolator(3f)).start()
        }
    }

    /** Scales and fades in. */
    fun show() {
        if (shown && visibility == VISIBLE) return
        shown = true
        animate().cancel()
        visibility = VISIBLE
        if (!ValueAnimator.areAnimatorsEnabled()) {
            alpha = 1f; scaleX = 1f; scaleY = 1f
            return
        }
        if (alpha >= 1f) { alpha = 0f; scaleX = 0.4f; scaleY = 0.4f }
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320L)
            .setInterpolator(OvershootInterpolator(1.6f)).start()
    }

    /** Scales and fades out, then becomes GONE. */
    fun hide() {
        if (!shown && visibility != VISIBLE) return
        shown = false
        pressedNow = false
        animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || visibility != VISIBLE) {
            visibility = GONE
            return
        }
        animate().alpha(0f).scaleX(0.4f).scaleY(0.4f).setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { if (!shown) visibility = GONE }
            .start()
    }
}
