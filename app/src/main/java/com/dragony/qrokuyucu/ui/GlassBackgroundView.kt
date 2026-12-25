package com.dragony.qrokuyucu.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.dragony.qrokuyucu.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The colourful light behind the glass: four large, soft blobs that drift slowly.
 * On Android 12+ the view blurs itself with RenderEffect for a frosted look;
 * on older versions the radial gradients alone are already soft.
 * Put it as the first, match_parent child of a screen's root.
 *
 * Colors come from the theme (?attr/blob1..blob4). When ?attr/showGlassBlobs is false (the plain
 * black / white surfaces) the view hides itself: nothing is drawn, no animator, no RenderEffect.
 */
class GlassBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private class Blob(
        val color: Int,
        /** Centre as a fraction of width/height. */
        val x: Float,
        val y: Float,
        /** Radius as a fraction of the longer side. */
        val r: Float,
        val phase: Float,
        val driftX: Float,
        val driftY: Float,
    ) {
        var shader: Shader? = null
    }

    /** False on the plain surfaces: the view stays GONE and does no work. */
    private val enabledByTheme: Boolean = context.attrBool(R.attr.showGlassBlobs, true)

    private val blobs = listOf(
        Blob(color(R.attr.blob1), 0.12f, 0.10f, 0.56f, 0.00f, 0.12f, 0.06f),
        Blob(color(R.attr.blob2), 0.92f, 0.32f, 0.50f, 0.27f, 0.10f, 0.08f),
        Blob(color(R.attr.blob3), 0.18f, 0.70f, 0.46f, 0.52f, 0.11f, 0.05f),
        Blob(color(R.attr.blob4), 0.86f, 0.94f, 0.44f, 0.78f, 0.09f, 0.07f),
    )
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private var t = 0f
    private var animator: ValueAnimator? = null
    private val blurred: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
        if (!enabledByTheme) {
            visibility = GONE
            setWillNotDraw(true)
        } else if (blurred) {
            Glass.blur(this, 80f)
        }
    }

    private fun color(attr: Int): Int = context.attrColor(attr, Color.TRANSPARENT)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!enabledByTheme) return
        val size = max(w, h).toFloat()
        blobs.forEach { b ->
            val radius = max(1f, size * b.r)
            val transparent = b.color and 0x00FFFFFF
            // With RenderEffect blur a firmer core reads better; without it keep the falloff long.
            val mid = if (blurred) 0.55f else 0.45f
            b.shader = RadialGradient(
                0f, 0f, radius,
                intArrayOf(b.color, blend(b.color, 0.55f), transparent),
                floatArrayOf(0f, mid, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }

    /** Same colour with its alpha scaled. */
    private fun blend(color: Int, alphaScale: Float): Int {
        val a = ((color ushr 24) * alphaScale).toInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!enabledByTheme) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val size = max(w, h)
        for (b in blobs) {
            val shader = b.shader ?: continue
            val a = (2.0 * PI * (t + b.phase)).toFloat()
            val cx = w * (b.x + b.driftX * sin(a))
            // whole-number frequencies keep the 20 s loop seamless
            val cy = h * (b.y + b.driftY * cos(a + 1.3f))
            val scale = 1f + 0.06f * sin(2f * a)
            paint.shader = shader
            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)
            canvas.drawCircle(0f, 0f, size * b.r, paint)
            canvas.restore()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startDrift()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        val a = animator ?: return
        if (visibility == VISIBLE) {
            if (a.isPaused) a.resume()
        } else if (a.isRunning) {
            a.pause()
        }
    }

    private fun startDrift() {
        if (!enabledByTheme || animator != null) return
        // Respects "Remove animations" / animator duration scale 0
        if (!ValueAnimator.areAnimatorsEnabled()) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 20_000L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener {
                t = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }
}
