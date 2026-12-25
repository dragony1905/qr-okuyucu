package com.dragony.qrokuyucu.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import com.dragony.qrokuyucu.R

/**
 * Kamera önizlemesinin üstündeki tarama çerçevesi: dışarısı karartılır, ortada yuvarlak köşeli
 * bir pencere, dört beyaz köşe ve yukarı-aşağı süzülen yumuşak bir tarama çizgisi.
 * [success] köşeleri kısa süre yeşile boyar, [showFocus] dokunulan yerde odak halkası gösterir.
 * Dokunmaları tüketmez (altındaki PreviewView'a geçer).
 */
class ScanOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x99000000.toInt()
    }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0x40FFFFFF
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val successPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        color = FOCUS_COLOR
    }

    private val window = RectF()
    private val drawRect = RectF()
    private val arcRect = RectF()
    private val dimPath = Path()
    private val clipPath = Path()
    private val cornerPath = Path()

    private val lineColor: Int = ColorUtils.blendARGB(
        Color.WHITE,
        context.attrColor(R.attr.brandColorLight, Color.WHITE),
        0.45f,
    )

    /** Tarama çizgisinin konumu (0 üst, 1 alt) ve yönü (1 aşağı, -1 yukarı). */
    private var linePos = 0.5f
    private var lineDir = 1f
    private var trail = 0f

    /** 0..1: başarı vurgusu (yeşil köşeler, hafif büyüme). */
    private var successT = 0f

    /** 0..1 odak halkası animasyonu; 1 = gizli. */
    private var focusT = 1f
    private var focusX = 0f
    private var focusY = 0f

    private var scanAnimator: ValueAnimator? = null
    private var successAnimator: ValueAnimator? = null
    private var focusAnimator: ValueAnimator? = null

    /** Alttan ayrılacak alan (kontroller + yüzen menü); pencere kalan alanın ortasına yerleşir. */
    var reserveBottom: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                computeWindow()
                invalidate()
            }
        }

    /** Pencere konumu değişince çağrılır (ipucu yazısını altına yerleştirmek için). */
    var onWindowChanged: ((RectF) -> Unit)? = null
        set(value) {
            field = value
            if (value != null && !window.isEmpty) value(RectF(window))
        }

    /** true iken tarama çizgisi hareket eder (animasyonlar açıksa ve görünüm bağlıysa). */
    var scanning: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateScanAnimator()
            }
        }

    init {
        isClickable = false
        isFocusable = false
    }

    /** Pencerenin şu anki konumu (görünüm koordinatlarında). */
    fun windowRect(): RectF = RectF(window)

    /** Kod bulununca köşeleri kısa süre yeşile boyar ve hafifçe büyütür. */
    fun success() {
        successAnimator?.cancel()
        successAnimator = null
        if (!ValueAnimator.areAnimatorsEnabled()) {
            successT = 1f
            invalidate()
            postDelayed({
                successT = 0f
                invalidate()
            }, 700L)
            return
        }
        successAnimator = ValueAnimator.ofFloat(0f, 1f, 1f, 0f).apply {
            duration = 950L
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                successT = a.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Başarı vurgusunu hemen kaldırır. */
    fun reset() {
        successAnimator?.cancel()
        successAnimator = null
        successT = 0f
        invalidate()
    }

    /** Dokunarak odaklanmada küçük bir halka gösterir. */
    fun showFocus(x: Float, y: Float) {
        focusX = x
        focusY = y
        focusAnimator?.cancel()
        focusAnimator = null
        if (!ValueAnimator.areAnimatorsEnabled()) return
        focusAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750L
            addUpdateListener { a ->
                focusT = a.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateScanAnimator()
    }

    override fun onDetachedFromWindow() {
        scanAnimator?.cancel()
        scanAnimator = null
        successAnimator?.cancel()
        successAnimator = null
        focusAnimator?.cancel()
        focusAnimator = null
        successT = 0f
        focusT = 1f
        super.onDetachedFromWindow()
    }

    private fun updateScanAnimator() {
        val want = scanning && isAttachedToWindow && ValueAnimator.areAnimatorsEnabled()
        if (want) {
            if (scanAnimator != null) return
            scanAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1900L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { a ->
                    val v = a.animatedValue as Float
                    if (v != linePos) lineDir = if (v > linePos) 1f else -1f
                    linePos = v
                    invalidate()
                }
                start()
            }
        } else {
            scanAnimator?.cancel()
            scanAnimator = null
            linePos = 0.5f
            invalidate()
        }
    }

    private fun computeWindow() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val availH = (h - reserveBottom).coerceAtLeast(h * 0.45f)
        val size = minOf(minOf(w, availH) * 0.7f, 300f * density)
        val cx = w / 2f
        val cy = (availH / 2f).coerceAtLeast(size / 2f + 12f * density)
        window.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)

        val inset = size * 0.07f
        linePaint.shader = LinearGradient(
            window.left + inset, 0f, window.right - inset, 0f,
            intArrayOf(ColorUtils.setAlphaComponent(lineColor, 0), lineColor, ColorUtils.setAlphaComponent(lineColor, 0)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        trail = size * 0.22f
        glowPaint.shader = LinearGradient(
            0f, -trail, 0f, 0f,
            ColorUtils.setAlphaComponent(lineColor, 0),
            ColorUtils.setAlphaComponent(lineColor, 0x3C),
            Shader.TileMode.CLAMP,
        )
        onWindowChanged?.invoke(RectF(window))
    }

    private fun cornerRadius(): Float =
        (window.width() * 0.08f).coerceIn(14f * density, 26f * density)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (window.isEmpty) return
        val r = cornerRadius()

        // Dışarısını karart
        dimPath.reset()
        dimPath.fillType = Path.FillType.EVEN_ODD
        dimPath.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        dimPath.addRoundRect(window, r, r, Path.Direction.CW)
        canvas.drawPath(dimPath, dimPaint)
        canvas.drawRoundRect(window, r, r, edgePaint)

        // Başarı dolgusu
        if (successT > 0f) {
            successPaint.color = ColorUtils.setAlphaComponent(SUCCESS_COLOR, (0x3A * successT).toInt().coerceIn(0, 255))
            canvas.drawRoundRect(window, r, r, successPaint)
        }

        // Tarama çizgisi (pencereye kırpılmış)
        val lineAlpha = 1f - successT
        if (lineAlpha > 0.02f) {
            val save = canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(window, r, r, Path.Direction.CW)
            canvas.clipPath(clipPath)
            val inset = window.height() * 0.07f
            val y = window.top + inset + (window.height() - 2f * inset) * linePos
            val a = (255 * lineAlpha).toInt().coerceIn(0, 255)
            glowPaint.alpha = a
            linePaint.alpha = a
            canvas.translate(0f, y)
            if (scanAnimator != null) {
                // İz, hareketin tersine düşer
                canvas.save()
                canvas.scale(1f, lineDir)
                canvas.drawRect(window.left, -trail, window.right, 0f, glowPaint)
                canvas.restore()
            }
            val half = 1.1f * density
            canvas.drawRoundRect(window.left + inset, -half, window.right - inset, half, half, half, linePaint)
            canvas.restoreToCount(save)
        }

        // Köşeler
        val grow = successT * 6f * density
        drawRect.set(window.left - grow, window.top - grow, window.right + grow, window.bottom + grow)
        cornerPaint.color = ColorUtils.blendARGB(Color.WHITE, SUCCESS_COLOR, successT)
        drawCorners(canvas, drawRect, r + grow)

        // Odak halkası
        if (focusT < 1f) {
            val t = focusT
            val grow01 = minOf(1f, t * 3f)
            val radius = (44f - 12f * grow01) * density
            val alpha = if (t < 0.7f) 1f else (1f - (t - 0.7f) / 0.3f)
            focusPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
            canvas.drawCircle(focusX, focusY, radius, focusPaint)
        }
    }

    private fun drawCorners(canvas: Canvas, rect: RectF, radius: Float) {
        val len = rect.width() * 0.16f
        val rr = minOf(radius, len)
        cornerPath.reset()
        // sol üst
        cornerPath.moveTo(rect.left, rect.top + len)
        cornerPath.lineTo(rect.left, rect.top + rr)
        arcRect.set(rect.left, rect.top, rect.left + 2f * rr, rect.top + 2f * rr)
        cornerPath.arcTo(arcRect, 180f, 90f, false)
        cornerPath.lineTo(rect.left + len, rect.top)
        // sağ üst
        cornerPath.moveTo(rect.right - len, rect.top)
        cornerPath.lineTo(rect.right - rr, rect.top)
        arcRect.set(rect.right - 2f * rr, rect.top, rect.right, rect.top + 2f * rr)
        cornerPath.arcTo(arcRect, 270f, 90f, false)
        cornerPath.lineTo(rect.right, rect.top + len)
        // sağ alt
        cornerPath.moveTo(rect.right, rect.bottom - len)
        cornerPath.lineTo(rect.right, rect.bottom - rr)
        arcRect.set(rect.right - 2f * rr, rect.bottom - 2f * rr, rect.right, rect.bottom)
        cornerPath.arcTo(arcRect, 0f, 90f, false)
        cornerPath.lineTo(rect.right - len, rect.bottom)
        // sol alt
        cornerPath.moveTo(rect.left + len, rect.bottom)
        cornerPath.lineTo(rect.left + rr, rect.bottom)
        arcRect.set(rect.left, rect.bottom - 2f * rr, rect.left + 2f * rr, rect.bottom)
        cornerPath.arcTo(arcRect, 90f, 90f, false)
        cornerPath.lineTo(rect.left, rect.bottom - len)
        canvas.drawPath(cornerPath, cornerPaint)
    }

    companion object {
        const val SUCCESS_COLOR: Int = 0xFF34C759.toInt()
        private const val FOCUS_COLOR: Int = 0xFFFFD60A.toInt()
    }
}
