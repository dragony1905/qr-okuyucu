package com.dragony.qrokuyucu.ui

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.HistoryEntry
import com.dragony.qrokuyucu.data.Settings
import com.dragony.qrokuyucu.qr.Decoded
import com.dragony.qrokuyucu.qr.QrCodec
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tara sekmesi. Kamera izni yalnızca "Kamerayla tara"ya basınca istenir; izin zaten varsa ve
 * ayarlarda açıksa kamera kendiliğinden başlar. Galeriden resim seçmek her zaman çalışır.
 */
class ScanFragment : Fragment() {

    private enum class Mode { START, DENIED, SETTINGS, NO_CAMERA, ERROR, LIVE }

    private var mode = Mode.START

    private val main = Handler(Looper.getMainLooper())
    private var analysisExecutor: ExecutorService? = null

    /** Kare analizi sonuç arıyor mu? Bir sonuç işlenirken ve ekran duraklatılmışken false. */
    private val detecting = AtomicBoolean(false)
    private var pauseUntil = 0L
    private var busy = false

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var analysis: ImageAnalysis? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var torchOn = false
    private var zoomPresets: List<Float> = emptyList()
    private var zoomIndex = 0
    private var haloAnimator: ValueAnimator? = null

    /** Eski kamera sağlayıcı geri çağrılarını geçersiz kılmak için. */
    private var bindToken = 0

    // Görünümler (onViewCreated – onDestroyView arası geçerli)
    private lateinit var root: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var overlay: ScanOverlayView
    private lateinit var liveBox: FrameLayout
    private lateinit var hint: TextView
    private lateinit var zoomBox: LinearLayout
    private lateinit var torchBtn: ImageView
    private lateinit var flipBtn: ImageView
    private lateinit var galleryLiveBtn: ImageView
    private lateinit var stateBox: LinearLayout
    private lateinit var halo: View
    private lateinit var glyph: FrameLayout
    private lateinit var glyphFrame: ImageView
    private lateinit var glyphIcon: ImageView
    private lateinit var titleView: TextView
    private lateinit var messageView: TextView
    private lateinit var startBtn: MaterialButton
    private lateinit var galleryBtn: MaterialButton
    private lateinit var busyBox: LinearLayout

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onPermissionResult(granted == true)
        }

    private val pickLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            if (uri != null) decodeGallery(uri)
        }

    private val enableDetection = Runnable {
        if (view != null && isResumed && !isHidden && mode == Mode.LIVE && !busy) {
            overlay.reset()
            detecting.set(true)
        }
    }

    // ---------------------------------------------------------------- Lifecycle

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_scan, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = view.context
        root = view.findViewById(R.id.sc_root)
        previewView = view.findViewById(R.id.sc_preview)
        overlay = view.findViewById(R.id.sc_overlay)
        liveBox = view.findViewById(R.id.sc_live)
        hint = view.findViewById(R.id.sc_hint)
        zoomBox = view.findViewById(R.id.sc_zoom)
        torchBtn = view.findViewById(R.id.sc_torch)
        flipBtn = view.findViewById(R.id.sc_flip)
        galleryLiveBtn = view.findViewById(R.id.sc_gallery_live)
        stateBox = view.findViewById(R.id.sc_state)
        halo = view.findViewById(R.id.sc_halo)
        glyph = view.findViewById(R.id.sc_glyph)
        glyphFrame = view.findViewById(R.id.sc_glyph_frame)
        glyphIcon = view.findViewById(R.id.sc_glyph_icon)
        titleView = view.findViewById(R.id.sc_title)
        messageView = view.findViewById(R.id.sc_message)
        startBtn = view.findViewById(R.id.sc_start)
        galleryBtn = view.findViewById(R.id.sc_gallery)
        busyBox = view.findViewById(R.id.sc_busy)

        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER

        // Başlangıç durumunun cam görünümü
        val brand = ctx.attrColor(R.attr.brandColor)
        glyph.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassFillStrong), radiusPx = ctx.dpf(999f))
        halo.background = Glass.dot(ColorUtils.setAlphaComponent(brand, 0x55))
        glyphFrame.imageTintList = ColorStateList.valueOf(brand)
        glyphIcon.imageTintList = ColorStateList.valueOf(ctx.attrColor(com.google.android.material.R.attr.colorOnSurface))
        busyBox.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassFillStrong))

        // Kameranın üstündeki koyu cam parçalar
        hint.background = Glass.shape(ctx, fill = 0x59000000, stroke = 0x33FFFFFF, radiusPx = ctx.dpf(999f))
        zoomBox.background = Glass.shape(ctx, fill = 0x40000000, stroke = 0x33FFFFFF, radiusPx = ctx.dpf(999f))
        styleRound(galleryLiveBtn, active = false)
        styleRound(flipBtn, active = false)
        styleRound(torchBtn, active = false)

        startBtn.setOnClickListener { v ->
            ViewKit.tick(v)
            onStartClicked()
        }
        galleryBtn.setOnClickListener { v ->
            ViewKit.tick(v)
            openGallery()
        }
        galleryLiveBtn.setOnClickListener { v ->
            ViewKit.tick(v)
            openGallery()
        }
        torchBtn.setOnClickListener { v ->
            ViewKit.tick(v)
            toggleTorch()
        }
        flipBtn.setOnClickListener { v ->
            ViewKit.tick(v)
            flipCamera()
        }
        startBtn.pressable()
        galleryBtn.pressable()
        galleryLiveBtn.pressable(0.9f)
        torchBtn.pressable(0.9f)
        flipBtn.pressable(0.9f)
        setupPreviewGestures()

        // İpucu çerçevenin hemen altında
        overlay.onWindowChanged = { r -> hint.translationY = r.bottom + ctx.dpf(18f) }

        // Yüzen menü ve sistem çubuğu için alt boşluk
        val baseLive = liveBox.paddingBottom
        val baseState = stateBox.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            liveBox.updatePadding(bottom = baseLive + b)
            stateBox.updatePadding(bottom = baseState + b)
            overlay.reserveBottom = ctx.dpf(236f) + b
            insets
        }
        requestInsetsWhenAttached(root)

        when {
            !hasCameraHardware() -> setMode(Mode.NO_CAMERA)
            hasPermission() && Settings.autoStartCamera(ctx) -> startCamera()
            else -> setMode(Mode.START)
        }
        if (mode != Mode.LIVE) stateBox.revealUp()
    }

    override fun onResume() {
        super.onResume()
        if ((mode == Mode.DENIED || mode == Mode.SETTINGS) && hasPermission()) {
            // Ayarlardan izin verip döndü
            startCamera()
        } else if (mode == Mode.LIVE) {
            scheduleDetection()
        }
        refreshAnimations(active = !isHidden)
    }

    override fun onPause() {
        detecting.set(false)
        main.removeCallbacks(enableDetection)
        refreshAnimations(active = false)
        super.onPause()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (view == null) return
        if (hidden) {
            detecting.set(false)
            main.removeCallbacks(enableDetection)
            releaseCamera()
        } else if (mode == Mode.LIVE) {
            startCamera()
        } else if (mode == Mode.START && hasPermission() && Settings.autoStartCamera(requireContext())) {
            startCamera()
        }
        refreshAnimations(active = !hidden && isResumed)
    }

    override fun onDestroyView() {
        bindToken++
        main.removeCallbacksAndMessages(null)
        stopHalo()
        detecting.set(false)
        overlay.onWindowChanged = null
        overlay.scanning = false
        releaseCamera()
        super.onDestroyView()
    }

    override fun onDestroy() {
        analysisExecutor?.shutdown()
        analysisExecutor = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- States

    private fun hasCameraHardware(): Boolean =
        requireContext().packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun setMode(m: Mode) {
        if (view == null) return
        mode = m
        val live = m == Mode.LIVE
        if (!live) {
            detecting.set(false)
            main.removeCallbacks(enableDetection)
            releaseCamera()
        }
        previewView.visibility = if (live) View.VISIBLE else View.GONE
        overlay.visibility = if (live) View.VISIBLE else View.GONE
        liveBox.visibility = if (live) View.VISIBLE else View.GONE
        stateBox.visibility = if (live) View.GONE else View.VISIBLE
        if (!live) {
            when (m) {
                Mode.DENIED -> {
                    titleView.setText(R.string.sc_denied_title)
                    messageView.setText(R.string.sc_denied_message)
                    startBtn.setText(R.string.sc_allow)
                    startBtn.setIconResource(R.drawable.ic_camera)
                    glyphIcon.setImageResource(R.drawable.ic_camera)
                }
                Mode.SETTINGS -> {
                    titleView.setText(R.string.sc_denied_title)
                    messageView.setText(R.string.sc_settings_message)
                    startBtn.setText(R.string.sc_open_settings)
                    startBtn.setIconResource(R.drawable.ic_settings)
                    glyphIcon.setImageResource(R.drawable.ic_camera)
                }
                Mode.NO_CAMERA -> {
                    titleView.setText(R.string.sc_no_camera_title)
                    messageView.setText(R.string.sc_no_camera_message)
                    glyphIcon.setImageResource(R.drawable.ic_gallery)
                }
                Mode.ERROR -> {
                    titleView.setText(R.string.sc_error_title)
                    messageView.setText(R.string.sc_error_message)
                    startBtn.setText(R.string.sc_retry)
                    startBtn.setIconResource(R.drawable.ic_refresh)
                    glyphIcon.setImageResource(R.drawable.ic_warning)
                }
                else -> {
                    titleView.setText(R.string.sc_title)
                    messageView.setText(R.string.sc_message)
                    startBtn.setText(R.string.sc_start)
                    startBtn.setIconResource(R.drawable.ic_camera)
                    glyphIcon.setImageResource(R.drawable.ic_qr)
                }
            }
            startBtn.visibility = if (m == Mode.NO_CAMERA) View.GONE else View.VISIBLE
        }
        refreshAnimations(active = isResumed && !isHidden)
    }

    private fun onStartClicked() {
        when {
            mode == Mode.SETTINGS && !hasPermission() -> openAppSettings()
            hasPermission() -> startCamera()
            else -> permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun onPermissionResult(granted: Boolean) {
        if (view == null) return
        when {
            granted -> startCamera()
            shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> setMode(Mode.DENIED)
            else -> setMode(Mode.SETTINGS)
        }
    }

    private fun openAppSettings() {
        val ctx = requireContext()
        val intent = Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", ctx.packageName, null),
        )
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(ctx, R.string.b_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshAnimations(active: Boolean) {
        if (view == null) return
        if (active && mode != Mode.LIVE) startHalo() else stopHalo()
        overlay.scanning = active && mode == Mode.LIVE
    }

    private fun startHalo() {
        if (haloAnimator != null || !animationsEnabled()) return
        haloAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                val s = 1f + 0.26f * t
                halo.scaleX = s
                halo.scaleY = s
                halo.alpha = 0.75f * (1f - t)
            }
            start()
        }
    }

    private fun stopHalo() {
        haloAnimator?.cancel()
        haloAnimator = null
        if (view != null) {
            halo.alpha = 0f
            halo.scaleX = 1f
            halo.scaleY = 1f
        }
    }

    // ---------------------------------------------------------------- Camera

    private fun startCamera() {
        if (view == null) return
        if (!hasCameraHardware()) {
            setMode(Mode.NO_CAMERA)
            return
        }
        if (!hasPermission()) {
            setMode(Mode.START)
            return
        }
        setMode(Mode.LIVE)
        if (isHidden) return
        val existing = cameraProvider
        if (existing != null) {
            bindUseCases(existing)
            return
        }
        val ctx = requireContext()
        val token = ++bindToken
        try {
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val provider: ProcessCameraProvider? = try {
                    future.get()
                } catch (e: Exception) {
                    null
                }
                onProviderReady(token, provider)
            }, ContextCompat.getMainExecutor(ctx))
        } catch (e: Exception) {
            setMode(Mode.ERROR)
        }
    }

    private fun onProviderReady(token: Int, provider: ProcessCameraProvider?) {
        if (token != bindToken || view == null || mode != Mode.LIVE) return
        if (provider == null) {
            setMode(Mode.ERROR)
            return
        }
        cameraProvider = provider
        if (!isHidden) bindUseCases(provider)
    }

    private fun hasLens(provider: ProcessCameraProvider, selector: CameraSelector): Boolean =
        try {
            provider.hasCamera(selector)
        } catch (e: Exception) {
            false
        }

    private fun bindUseCases(provider: ProcessCameraProvider) {
        if (view == null || isHidden || mode != Mode.LIVE) return
        val hasBack = hasLens(provider, CameraSelector.DEFAULT_BACK_CAMERA)
        val hasFront = hasLens(provider, CameraSelector.DEFAULT_FRONT_CAMERA)
        if (!hasBack && !hasFront) {
            setMode(Mode.NO_CAMERA)
            return
        }
        if (lensFacing == CameraSelector.LENS_FACING_BACK && !hasBack) lensFacing = CameraSelector.LENS_FACING_FRONT
        if (lensFacing == CameraSelector.LENS_FACING_FRONT && !hasFront) lensFacing = CameraSelector.LENS_FACING_BACK
        flipBtn.visibility = if (hasBack && hasFront) View.VISIBLE else View.INVISIBLE

        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        val preview = Preview.Builder().build()
        preview.setSurfaceProvider(previewView.surfaceProvider)

        val resolution = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            )
            .build()
        val imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolution)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .build()
        val exec = analysisExecutor ?: Executors.newSingleThreadExecutor().also { analysisExecutor = it }
        imageAnalysis.setAnalyzer(exec, QrAnalyzer())

        detachCameraObservers()
        try {
            provider.unbindAll()
            val cam = provider.bindToLifecycle(viewLifecycleOwner, selector, preview, imageAnalysis)
            camera = cam
            analysis = imageAnalysis
            onCameraBound(cam)
        } catch (e: Exception) {
            imageAnalysis.clearAnalyzer()
            camera = null
            analysis = null
            setMode(Mode.ERROR)
        }
    }

    private fun onCameraBound(cam: Camera) {
        val owner = viewLifecycleOwner
        val info = cam.cameraInfo
        torchOn = false
        torchBtn.visibility = if (info.hasFlashUnit()) View.VISIBLE else View.INVISIBLE
        updateTorchUi()
        info.torchState.observe(owner) { state ->
            if (camera === cam) {
                torchOn = state == TorchState.ON
                updateTorchUi()
            }
        }
        zoomPresets = emptyList()
        zoomIndex = 0
        info.zoomState.observe(owner) { zs ->
            if (camera === cam && zs != null) {
                val presets = ZOOM_PRESETS.filter { it <= zs.maxZoomRatio + 0.01f }
                if (presets != zoomPresets) buildZoomChips(presets)
                var idx = 0
                presets.forEachIndexed { i, p -> if (zs.zoomRatio + 0.05f >= p) idx = i }
                if (idx != zoomIndex) {
                    zoomIndex = idx
                    styleZoomChips()
                }
            }
        }
        info.cameraState.observe(owner) { st ->
            val err = st?.error
            if (camera === cam && err != null && err.type == CameraState.ErrorType.CRITICAL && mode == Mode.LIVE) {
                setMode(Mode.ERROR)
            }
        }
        if (isResumed) scheduleDetection()
    }

    private fun detachCameraObservers() {
        val cam = camera ?: return
        try {
            val owner = viewLifecycleOwner
            cam.cameraInfo.torchState.removeObservers(owner)
            cam.cameraInfo.zoomState.removeObservers(owner)
            cam.cameraInfo.cameraState.removeObservers(owner)
        } catch (e: Exception) {
        }
    }

    /** Kamerayı bırakır (sekme gizlenince, hata/izin durumlarında, görünüm yok olurken). */
    private fun releaseCamera() {
        analysis?.clearAnalyzer()
        detachCameraObservers()
        try {
            cameraProvider?.unbindAll()
        } catch (e: Exception) {
        }
        camera = null
        analysis = null
        torchOn = false
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        torchOn = !torchOn
        try {
            cam.cameraControl.enableTorch(torchOn)
        } catch (e: Exception) {
        }
        updateTorchUi()
    }

    private fun updateTorchUi() {
        if (view == null) return
        styleRound(torchBtn, active = torchOn)
        torchBtn.setImageResource(if (torchOn) R.drawable.ic_flash else R.drawable.ic_flash_off)
        torchBtn.contentDescription = getString(if (torchOn) R.string.sc_torch_off else R.string.sc_torch_on)
    }

    private fun flipCamera() {
        val provider = cameraProvider ?: return
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        if (animationsEnabled()) {
            flipBtn.animate().rotationBy(180f).setDuration(360L).setInterpolator(DecelerateInterpolator()).start()
        }
        bindUseCases(provider)
    }

    // ---------------------------------------------------------------- Zoom & focus

    private fun buildZoomChips(presets: List<Float>) {
        zoomPresets = presets
        zoomBox.removeAllViews()
        if (presets.size < 2) {
            zoomBox.visibility = View.GONE
            return
        }
        zoomBox.visibility = View.VISIBLE
        val ctx = requireContext()
        presets.forEachIndexed { i, p ->
            val label = formatZoom(p)
            val chip = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                typeface = ctx.inter(InterWeight.SEMIBOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                includeFontPadding = false
                contentDescription = getString(R.string.sc_zoom_desc, label)
                isClickable = true
                isFocusable = true
                setOnClickListener { v ->
                    ViewKit.tick(v)
                    setZoomPreset(i)
                }
                pressable(0.9f)
            }
            zoomBox.addView(chip, LinearLayout.LayoutParams(ctx.dp(40), ctx.dp(40)).apply {
                if (i > 0) marginStart = ctx.dp(4)
            })
        }
        if (zoomIndex >= presets.size) zoomIndex = 0
        styleZoomChips()
    }

    private fun styleZoomChips() {
        if (view == null) return
        for (i in 0 until zoomBox.childCount) {
            val chip = zoomBox.getChildAt(i) as? TextView ?: continue
            val selected = i == zoomIndex
            chip.background = Glass.dot(if (selected) 0x73000000 else 0x00000000)
            chip.setTextColor(if (selected) ZOOM_SELECTED else Color.WHITE)
            chip.isSelected = selected
        }
    }

    private fun setZoomPreset(i: Int) {
        val cam = camera ?: return
        val p = zoomPresets.getOrNull(i) ?: return
        val zs = cam.cameraInfo.zoomState.value
        val r = if (zs != null) p.coerceIn(zs.minZoomRatio, zs.maxZoomRatio) else p
        zoomIndex = i
        styleZoomChips()
        try {
            cam.cameraControl.setZoomRatio(r)
        } catch (e: Exception) {
        }
    }

    private fun formatZoom(p: Float): String =
        if (p == p.toInt().toFloat()) "${p.toInt()}\u00D7" else String.format(Locale.US, "%.1f\u00D7", p)

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPreviewGestures() {
        val ctx = requireContext()
        val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val cam = camera ?: return false
                val zs = cam.cameraInfo.zoomState.value ?: return false
                val r = (zs.zoomRatio * detector.scaleFactor).coerceIn(zs.minZoomRatio, zs.maxZoomRatio)
                try {
                    cam.cameraControl.setZoomRatio(r)
                } catch (e: Exception) {
                }
                return true
            }
        })
        val tapDetector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                focusAt(e.x, e.y)
                return true
            }
        })
        previewView.setOnTouchListener { v, event ->
            scaleDetector.onTouchEvent(event)
            if (!scaleDetector.isInProgress && event.pointerCount == 1) tapDetector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            true
        }
    }

    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        try {
            val point = previewView.meteringPointFactory.createPoint(x, y)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
            overlay.showFocus(x, y)
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- Detection

    private fun scheduleDetection() {
        main.removeCallbacks(enableDetection)
        val delay = (pauseUntil - SystemClock.uptimeMillis()).coerceAtLeast(0L)
        main.postDelayed(enableDetection, delay)
    }

    private fun onDecoded(decoded: Decoded) {
        if (view == null || !isAdded) return
        if (!isResumed || isHidden || mode != Mode.LIVE || busy) return // onResume yeniden açar
        pauseUntil = SystemClock.uptimeMillis() + PAUSE_AFTER_RESULT_MS
        overlay.success()
        previewView.announceForAccessibility(getString(R.string.sc_found))
        main.postDelayed({
            val act = activity
            if (act != null && !act.isFinishing && isAdded) ScanFlow.handle(act, decoded, HistoryEntry.SCAN)
        }, 260L)
        scheduleDetection()
    }

    private inner class QrAnalyzer : ImageAnalysis.Analyzer {
        private val reader = QrCodec.newReader()
        private var bytes = ByteArray(0)

        override fun analyze(image: ImageProxy) {
            try {
                if (!detecting.get()) return
                val plane = image.planes[0]
                val buffer = plane.buffer
                buffer.rewind()
                val n = buffer.remaining()
                if (bytes.size != n) bytes = ByteArray(n)
                buffer.get(bytes, 0, n)
                val result = QrCodec.decodeLuminance(
                    reader, bytes, plane.rowStride, image.width, image.height, image.imageInfo.rotationDegrees,
                )
                if (result != null && detecting.compareAndSet(true, false)) {
                    main.post { onDecoded(result) }
                }
            } catch (e: Exception) {
            } finally {
                image.close()
            }
        }
    }

    // ---------------------------------------------------------------- Gallery

    private fun openGallery() {
        if (busy) return
        try {
            pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (e: Exception) {
            Toast.makeText(requireContext(), R.string.b_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun decodeGallery(uri: Uri) {
        val act = activity ?: return
        setBusy(true)
        ScanFlow.decodeImage(act, uri) { found ->
            if (view != null) {
                setBusy(false)
                if (found) pauseUntil = SystemClock.uptimeMillis() + PAUSE_AFTER_RESULT_MS
                if (isResumed && mode == Mode.LIVE) scheduleDetection()
            }
        }
    }

    private fun setBusy(b: Boolean) {
        busy = b
        if (view == null) return
        if (b) {
            detecting.set(false)
            busyBox.visibility = View.VISIBLE
            busyBox.revealUp()
        } else {
            busyBox.visibility = View.GONE
        }
        val alpha = if (b) 0.5f else 1f
        listOf<View>(galleryBtn, galleryLiveBtn, startBtn).forEach {
            it.isEnabled = !b
            it.alpha = alpha
        }
    }

    // ---------------------------------------------------------------- Styling

    /** Kamera üstündeki yuvarlak cam düğme: koyu cam + beyaz ikon; etkinken beyaz dolgu + koyu ikon. */
    private fun styleRound(v: ImageView, active: Boolean) {
        val ctx = v.context
        v.background = if (active) {
            Glass.shape(ctx, fill = 0xF2FFFFFF.toInt(), stroke = 0x00FFFFFF, radiusPx = ctx.dpf(999f))
        } else {
            Glass.shape(ctx, fill = 0x4D000000, stroke = 0x4DFFFFFF, radiusPx = ctx.dpf(999f))
        }
        v.imageTintList = ColorStateList.valueOf(if (active) 0xFF111111.toInt() else Color.WHITE)
    }

    companion object {
        private const val PAUSE_AFTER_RESULT_MS = 1500L
        private val ZOOM_PRESETS = listOf(1f, 2f, 4f)
        private const val ZOOM_SELECTED: Int = 0xFFFFD60A.toInt()
    }
}
