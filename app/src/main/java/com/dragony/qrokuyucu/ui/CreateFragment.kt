package com.dragony.qrokuyucu.ui

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.HistoryEntry
import com.dragony.qrokuyucu.data.HistoryStore
import com.dragony.qrokuyucu.data.QrKind
import com.dragony.qrokuyucu.data.QrParser
import com.dragony.qrokuyucu.data.QrPayload
import com.dragony.qrokuyucu.data.Settings
import com.dragony.qrokuyucu.qr.QrCodec
import com.google.zxing.BarcodeFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Oluştur sekmesi: tür seç (metin, link, Wi-Fi, kişi ...), formu doldur, kod canlı oluşsun;
 * paylaş, galeriye kaydet ya da geçmişe ekle. Yazılanlar "create" tercihlerinde saklanır,
 * sekme değişince kaybolmaz.
 */
class CreateFragment : Fragment() {

    private companion object {
        const val PREFS = "create"
        const val DEBOUNCE_MS = 250L
        const val TEXT_MAX = 2000
        const val CODE128_MAX = 80

        val TYPES = listOf(
            QrKind.TEXT, QrKind.URL, QrKind.WIFI, QrKind.CONTACT, QrKind.PHONE,
            QrKind.EMAIL, QrKind.SMS, QrKind.GEO, QrKind.BARCODE,
        )

        /** Ön plan renkleri; sonuncusu (tema rengi) kodda eklenir. */
        val SWATCHES = intArrayOf(
            0xFF000000.toInt(), 0xFF1E3A8A.toInt(), 0xFF6D28D9.toInt(), 0xFF047857.toInt(), 0xFFB91C1C.toInt(),
        )
        val SWATCH_NAMES = intArrayOf(
            R.string.cr_color_black, R.string.cr_color_navy, R.string.cr_color_purple,
            R.string.cr_color_green, R.string.cr_color_red, R.string.cr_color_theme,
        )

        val EMAIL_RE = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
        val PHONE_RE = Regex("^\\+?[0-9 ()./*#-]{3,32}$")
        val NUM_RE = Regex("^-?\\d+(\\.\\d+)?$")
        val DOTTED_PAIR_RE = Regex("^(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)$")
        val INT_RE = Regex("^-?\\d+$")
        val DIGITS_RE = Regex("^\\d+$")
    }

    /** Formun şu an anlattığı kod. [payload] null ise kodlanacak bir şey yok. */
    private class Spec(
        val payload: String?,
        val format: BarcodeFormat,
        val caption: String?,
        val error: String?,
    )

    /** Ekranda görünen (geçerli) kod; paylaş / kaydet bunu kullanır. */
    private class Shown(
        val payload: String,
        val format: BarcodeFormat,
        val caption: String?,
        val bitmap: Bitmap,
        val fg: Int,
        val ecc: Int,
    )

    private class Field(val key: String, val edit: EditText)

    private val main = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val renderRunnable = Runnable { render() }
    private var generation = 0
    private var restoring = false
    private var shown: Shown? = null
    private var kind = QrKind.TEXT
    private var contactExpanded = false
    private var passwordVisible = false

    private lateinit var prefs: SharedPreferences
    private val fields = ArrayList<Field>()
    private val chips = LinkedHashMap<QrKind, TextView>()
    private val forms = LinkedHashMap<QrKind, View>()
    private val kindFields = HashMap<QrKind, List<EditText>>()

    // Views
    private lateinit var scroll: NestedScrollView
    private lateinit var typeScroll: HorizontalScrollView
    private lateinit var typeRow: LinearLayout
    private lateinit var formIcon: ImageView
    private lateinit var formTitle: TextView
    private lateinit var clearPill: TextView
    private lateinit var errorView: TextView

    private lateinit var textField: EditText
    private lateinit var textCounter: TextView
    private lateinit var urlField: EditText
    private lateinit var wifiSsid: EditText
    private lateinit var wifiPass: EditText
    private lateinit var wifiEye: ImageView
    private lateinit var wifiPassBlock: View
    private lateinit var wifiSecurity: GlassSegmentedControl
    private lateinit var wifiHidden: GlassSwitch
    private lateinit var ctName: EditText
    private lateinit var ctPhone: EditText
    private lateinit var ctEmail: EditText
    private lateinit var ctOrg: EditText
    private lateinit var ctJob: EditText
    private lateinit var ctAddress: EditText
    private lateinit var ctUrl: EditText
    private lateinit var ctNote: EditText
    private lateinit var ctExtra: View
    private lateinit var ctMore: TextView
    private lateinit var phoneField: EditText
    private lateinit var emTo: EditText
    private lateinit var emSubject: EditText
    private lateinit var emBody: EditText
    private lateinit var smsPhone: EditText
    private lateinit var smsBody: EditText
    private lateinit var geoLat: EditText
    private lateinit var geoLng: EditText
    private lateinit var bcFormat: GlassSegmentedControl
    private lateinit var bcCode: EditText
    private lateinit var bcHint: TextView

    private lateinit var preview: ImageView
    private lateinit var previewEmpty: View
    private lateinit var caption: TextView
    private lateinit var shareBtn: View
    private lateinit var saveBtn: View
    private lateinit var historyBtn: View
    private lateinit var optionsCard: View
    private lateinit var eccControl: GlassSegmentedControl
    private lateinit var swatchRow: LinearLayout

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_create, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = view.context
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        bindViews(view)
        setupFields(ctx)
        setupTypeChips(ctx)
        setupControls(ctx)
        setupActions(ctx)
        setupPreview()
        setupInsets(ctx)
        restoreState()
        view.findViewById<View>(R.id.cr_form_card).revealUp(40L)
        render()
    }

    override fun onPause() {
        super.onPause()
        saveState()
    }

    override fun onDestroyView() {
        main.removeCallbacks(renderRunnable)
        generation++
        fields.clear()
        chips.clear()
        forms.clear()
        kindFields.clear()
        super.onDestroyView()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }

    /* ---------------- Setup ---------------- */

    private fun bindViews(v: View) {
        scroll = v.findViewById(R.id.cr_scroll)
        typeScroll = v.findViewById(R.id.cr_type_scroll)
        typeRow = v.findViewById(R.id.cr_type_row)
        formIcon = v.findViewById(R.id.cr_form_icon)
        formTitle = v.findViewById(R.id.cr_form_title)
        clearPill = v.findViewById(R.id.cr_clear)
        errorView = v.findViewById(R.id.cr_error)

        textField = v.findViewById(R.id.cr_text)
        textCounter = v.findViewById(R.id.cr_text_counter)
        urlField = v.findViewById(R.id.cr_url)
        wifiSsid = v.findViewById(R.id.cr_wifi_ssid)
        wifiPass = v.findViewById(R.id.cr_wifi_pass)
        wifiEye = v.findViewById(R.id.cr_wifi_eye)
        wifiPassBlock = v.findViewById(R.id.cr_wifi_pass_block)
        wifiSecurity = v.findViewById(R.id.cr_wifi_security)
        wifiHidden = v.findViewById(R.id.cr_wifi_hidden)
        ctName = v.findViewById(R.id.cr_ct_name)
        ctPhone = v.findViewById(R.id.cr_ct_phone)
        ctEmail = v.findViewById(R.id.cr_ct_email)
        ctOrg = v.findViewById(R.id.cr_ct_org)
        ctJob = v.findViewById(R.id.cr_ct_job)
        ctAddress = v.findViewById(R.id.cr_ct_address)
        ctUrl = v.findViewById(R.id.cr_ct_url)
        ctNote = v.findViewById(R.id.cr_ct_note)
        ctExtra = v.findViewById(R.id.cr_ct_extra)
        ctMore = v.findViewById(R.id.cr_ct_more)
        phoneField = v.findViewById(R.id.cr_phone)
        emTo = v.findViewById(R.id.cr_em_to)
        emSubject = v.findViewById(R.id.cr_em_subject)
        emBody = v.findViewById(R.id.cr_em_body)
        smsPhone = v.findViewById(R.id.cr_sms_phone)
        smsBody = v.findViewById(R.id.cr_sms_body)
        geoLat = v.findViewById(R.id.cr_geo_lat)
        geoLng = v.findViewById(R.id.cr_geo_lng)
        bcFormat = v.findViewById(R.id.cr_bc_format)
        bcCode = v.findViewById(R.id.cr_bc_code)
        bcHint = v.findViewById(R.id.cr_bc_hint)

        preview = v.findViewById(R.id.cr_preview)
        previewEmpty = v.findViewById(R.id.cr_preview_empty)
        caption = v.findViewById(R.id.cr_caption)
        shareBtn = v.findViewById(R.id.cr_share)
        saveBtn = v.findViewById(R.id.cr_save)
        historyBtn = v.findViewById(R.id.cr_add_history)
        optionsCard = v.findViewById(R.id.cr_options_card)
        eccControl = v.findViewById(R.id.cr_ecc)
        swatchRow = v.findViewById(R.id.cr_swatches)

        forms[QrKind.TEXT] = v.findViewById(R.id.cr_form_text)
        forms[QrKind.URL] = v.findViewById(R.id.cr_form_url)
        forms[QrKind.WIFI] = v.findViewById(R.id.cr_form_wifi)
        forms[QrKind.CONTACT] = v.findViewById(R.id.cr_form_contact)
        forms[QrKind.PHONE] = v.findViewById(R.id.cr_form_phone)
        forms[QrKind.EMAIL] = v.findViewById(R.id.cr_form_email)
        forms[QrKind.SMS] = v.findViewById(R.id.cr_form_sms)
        forms[QrKind.GEO] = v.findViewById(R.id.cr_form_geo)
        forms[QrKind.BARCODE] = v.findViewById(R.id.cr_form_barcode)
    }

    private fun setupFields(ctx: Context) {
        fields.clear()
        fields += Field("text", textField)
        fields += Field("url", urlField)
        fields += Field("wifi_ssid", wifiSsid)
        fields += Field("wifi_pass", wifiPass)
        fields += Field("ct_name", ctName)
        fields += Field("ct_phone", ctPhone)
        fields += Field("ct_email", ctEmail)
        fields += Field("ct_org", ctOrg)
        fields += Field("ct_job", ctJob)
        fields += Field("ct_address", ctAddress)
        fields += Field("ct_url", ctUrl)
        fields += Field("ct_note", ctNote)
        fields += Field("phone", phoneField)
        fields += Field("em_to", emTo)
        fields += Field("em_subject", emSubject)
        fields += Field("em_body", emBody)
        fields += Field("sms_phone", smsPhone)
        fields += Field("sms_body", smsBody)
        fields += Field("geo_lat", geoLat)
        fields += Field("geo_lng", geoLng)
        fields += Field("bc_code", bcCode)

        kindFields[QrKind.TEXT] = listOf(textField)
        kindFields[QrKind.URL] = listOf(urlField)
        kindFields[QrKind.WIFI] = listOf(wifiSsid, wifiPass)
        kindFields[QrKind.CONTACT] = listOf(ctName, ctPhone, ctEmail, ctOrg, ctJob, ctAddress, ctUrl, ctNote)
        kindFields[QrKind.PHONE] = listOf(phoneField)
        kindFields[QrKind.EMAIL] = listOf(emTo, emSubject, emBody)
        kindFields[QrKind.SMS] = listOf(smsPhone, smsBody)
        kindFields[QrKind.GEO] = listOf(geoLat, geoLng)
        kindFields[QrKind.BARCODE] = listOf(bcCode)

        // Koordinatlar: hem nokta hem virgül kabul edilsin, klavye yine sayısal olsun
        for (e in listOf(geoLat, geoLng)) {
            e.keyListener = DigitsKeyListener.getInstance("0123456789.,-")
            e.setRawInputType(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            )
        }

        val fieldFill = ctx.attrColor(R.attr.glassField)
        for (f in fields) {
            val e = f.edit
            e.background = Glass.shape(ctx, fill = fieldFill, radiusPx = ctx.dpf(16f))
            e.typeface = ctx.inter(InterWeight.REGULAR)
            e.doAfterTextChanged { if (!restoring) onFieldChanged(e) }
            e.setOnFocusChangeListener { v, has -> if (has) v.postDelayed({ ensureFocusedVisible() }, 280L) }
        }
    }

    private fun setupTypeChips(ctx: Context) {
        typeRow.removeAllViews()
        chips.clear()
        for (k in TYPES) {
            val chip = ViewKit.chip(ctx, Kinds.icon(k), getString(Kinds.label(k)))
            chip.setOnClickListener {
                if (kind != k) {
                    ViewKit.tick(it)
                    selectKind(k, user = true)
                }
            }
            typeRow.addView(chip)
            chips[k] = chip
        }
    }

    private fun setupControls(ctx: Context) {
        // Wi-Fi
        wifiSecurity.setSegments(
            listOf(getString(R.string.cr_sec_wpa), getString(R.string.cr_sec_wep), getString(R.string.cr_sec_none))
        )
        wifiSecurity.setOnSegmentSelectedListener { _ ->
            updateWifiPasswordBlock()
            scheduleRender(0L)
        }
        wifiHidden.setOnCheckedChangeListener { _, _ -> if (!restoring) scheduleRender(0L) }
        val hiddenRow = requireView().findViewById<View>(R.id.cr_wifi_hidden_row)
        hiddenRow.setOnClickListener { wifiHidden.toggle() }
        wifiEye.imageTintList = ColorStateList.valueOf(ctx.attrColor(R.attr.textMuted))
        wifiEye.setOnClickListener {
            ViewKit.tick(it)
            passwordVisible = !passwordVisible
            applyPasswordVisibility()
        }
        wifiEye.pressable(0.88f)
        applyPasswordVisibility()

        // Kişi: ilk üç alan görünür, kalanlar "Daha fazla alan" ile açılır
        ctMore.setOnClickListener {
            ViewKit.tick(it)
            setContactExpanded(!contactExpanded, animate = true)
        }
        ctMore.pressable(0.95f)

        // Barkod biçimi
        bcFormat.setSegments(listOf("Code 128", "EAN-13"))
        bcFormat.setOnSegmentSelectedListener { _ ->
            applyBarcodeFormat()
            scheduleRender(0L)
        }

        // Temizle
        clearPill.setOnClickListener {
            ViewKit.tick(it)
            clearCurrent()
        }
        clearPill.pressable(0.94f)

        // QR seçenekleri
        eccControl.setSegments(listOf("L", "M", "Q", "H"))
        eccControl.setSelectedIndex(Settings.qrErrorLevel(ctx).coerceIn(0, 3), false)
        eccControl.setOnSegmentSelectedListener { i ->
            Settings.setQrErrorLevel(ctx, i)
            scheduleRender(0L)
        }
        requireView().findViewById<ImageView>(R.id.cr_color_icon).imageTintList =
            ColorStateList.valueOf(ctx.attrColor(R.attr.brandColor))
        buildSwatches(ctx)
    }

    private fun setupActions(ctx: Context) {
        val v = requireView()
        stylePill(ctx, shareBtn, v.findViewById(R.id.cr_share_icon), v.findViewById(R.id.cr_share_label), primary = true)
        stylePill(ctx, saveBtn, v.findViewById(R.id.cr_save_icon), v.findViewById(R.id.cr_save_label), primary = false)
        stylePill(ctx, historyBtn, v.findViewById(R.id.cr_add_history_icon), v.findViewById(R.id.cr_add_history_label), primary = false)
        shareBtn.setOnClickListener { onShare() }
        saveBtn.setOnClickListener { onSaveToGallery() }
        historyBtn.setOnClickListener { onAddToHistory() }
        setActionsEnabled(false)
    }

    private fun setupPreview() {
        requireView().findViewById<ImageView>(R.id.cr_empty_icon).imageTintList =
            ColorStateList.valueOf(Color.BLACK)
    }

    /**
     * Uygulama kenardan kenara çizildiği için klavye pencereyi küçültmez: klavye açıkken alt boşluğu
     * klavye kadar yap (alt menü o sırada gizli), kapalıyken menü boşluğu + sistem çubuğu.
     */
    private fun setupInsets(ctx: Context) {
        val clearance = resources.getDimensionPixelSize(R.dimen.nav_clearance)
        val imeGap = ctx.dp(24)
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = if (imeVisible && ime.bottom > 0) ime.bottom + imeGap else clearance + bars.bottom
            if (v.paddingBottom != bottom) {
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottom)
                if (imeVisible) v.post { ensureFocusedVisible() }
            }
            insets
        }
        requestInsetsWhenAttached(scroll)
    }

    /* ---------------- State ---------------- */

    private fun restoreState() {
        restoring = true
        try {
            for (f in fields) f.edit.setText(prefs.getString(f.key, "") ?: "")
            wifiSecurity.setSelectedIndex(prefs.getInt("wifi_sec", 0).coerceIn(0, 2), false)
            wifiHidden.setChecked(prefs.getBoolean("wifi_hidden", false), false)
            bcFormat.setSelectedIndex(prefs.getInt("bc_format", 0).coerceIn(0, 1), false)
            val extraFilled = listOf(ctOrg, ctJob, ctAddress, ctUrl, ctNote).any { str(it).isNotEmpty() }
            setContactExpanded(prefs.getBoolean("ct_more", false) || extraFilled, animate = false)
        } finally {
            restoring = false
        }
        updateWifiPasswordBlock()
        applyBarcodeFormat()
        updateCounter()
        val saved = prefs.getString("type", QrKind.TEXT.name) ?: QrKind.TEXT.name
        val k = TYPES.firstOrNull { it.name == saved } ?: QrKind.TEXT
        selectKind(k, user = false)
    }

    private fun saveState() {
        if (view == null || fields.isEmpty()) return
        val e = prefs.edit()
        e.putString("type", kind.name)
        for (f in fields) e.putString(f.key, str(f.edit))
        e.putInt("wifi_sec", wifiSecurity.selectedIndex)
        e.putBoolean("wifi_hidden", wifiHidden.isChecked)
        e.putInt("bc_format", bcFormat.selectedIndex)
        e.putBoolean("ct_more", contactExpanded)
        e.apply()
    }

    /* ---------------- Type & form ---------------- */

    private fun selectKind(k: QrKind, user: Boolean) {
        kind = k
        for ((t, c) in chips) ViewKit.styleChip(c, t == k)
        for ((t, f) in forms) f.visibility = if (t == k) View.VISIBLE else View.GONE
        formTitle.text = getString(Kinds.label(k))
        formIcon.setImageDrawable(null)
        val ctx = requireContext()
        formIcon.setImageResource(Kinds.icon(k))
        formIcon.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = ctx.dpf(9f)
            setColor(Kinds.color(k))
        }
        val pad = ctx.dp(6)
        formIcon.setPadding(pad, pad, pad, pad)
        formIcon.imageTintList = ColorStateList.valueOf(Color.WHITE)
        optionsCard.visibility = if (k == QrKind.BARCODE) View.GONE else View.VISIBLE
        errorView.visibility = View.GONE
        if (user) {
            prefs.edit().putString("type", k.name).apply()
            forms[k]?.revealUp()
            scheduleRender(0L)
        } else {
            val chip = chips[k]
            if (chip != null) typeScroll.post {
                val x = (chip.left - typeScroll.paddingLeft).coerceAtLeast(0)
                if (chip.right > typeScroll.width) typeScroll.scrollTo(x, 0)
            }
        }
    }

    private fun setContactExpanded(expanded: Boolean, animate: Boolean) {
        contactExpanded = expanded
        ctExtra.visibility = if (expanded) View.VISIBLE else View.GONE
        ctMore.setText(if (expanded) R.string.cr_fewer_fields else R.string.cr_more_fields)
        if (expanded && animate) ctExtra.revealUp()
    }

    private fun secValue(): String = when (wifiSecurity.selectedIndex) {
        1 -> "WEP"
        2 -> "nopass"
        else -> "WPA"
    }

    private fun updateWifiPasswordBlock() {
        wifiPassBlock.visibility = if (secValue() == "nopass") View.GONE else View.VISIBLE
    }

    private fun applyPasswordVisibility() {
        val ctx = context ?: return
        val start = wifiPass.selectionStart
        val end = wifiPass.selectionEnd
        val variation = if (passwordVisible) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
        wifiPass.inputType = InputType.TYPE_CLASS_TEXT or variation
        // inputType şifre olunca yazı tipi monospace'e döner: Inter'i geri koy
        wifiPass.typeface = ctx.inter(InterWeight.REGULAR)
        val len = wifiPass.length()
        if (start >= 0 && end >= 0) wifiPass.setSelection(start.coerceIn(0, len), end.coerceIn(0, len))
        wifiEye.setImageResource(if (passwordVisible) R.drawable.cr_ic_eye_off else R.drawable.cr_ic_eye)
        wifiEye.contentDescription = getString(
            if (passwordVisible) R.string.cr_cd_hide_password else R.string.cr_cd_show_password
        )
    }

    private fun isEan(): Boolean = bcFormat.selectedIndex == 1

    private fun applyBarcodeFormat() {
        val ctx = context ?: return
        val ean = isEan()
        val start = bcCode.selectionStart
        bcCode.inputType = if (ean) {
            InputType.TYPE_CLASS_NUMBER
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        bcCode.typeface = ctx.inter(InterWeight.REGULAR)
        bcCode.setHint(if (ean) R.string.cr_h_ean else R.string.cr_h_code128)
        bcHint.setText(if (ean) R.string.cr_ean_hint else R.string.cr_code128_hint)
        val len = bcCode.length()
        if (start >= 0) bcCode.setSelection(start.coerceIn(0, len))
    }

    private fun clearCurrent() {
        val list = kindFields[kind] ?: return
        val hadText = list.any { str(it).isNotEmpty() }
        val hadHidden = kind == QrKind.WIFI && wifiHidden.isChecked
        if (!hadText && !hadHidden) return
        restoring = true
        try {
            list.forEach { it.setText("") }
            if (kind == QrKind.WIFI) wifiHidden.setChecked(false, true)
        } finally {
            restoring = false
        }
        updateCounter()
        scheduleRender(0L)
    }

    private fun onFieldChanged(e: EditText) {
        if (e === textField) updateCounter()
        if (e === geoLat || e === geoLng) {
            val pair = splitPair(str(e))
            if (pair != null) {
                // "41.0082, 28.9784" yapıştırıldı: iki alana dağıt
                e.post {
                    if (view == null) return@post
                    restoring = true
                    try {
                        geoLat.setText(pair.first)
                        geoLng.setText(pair.second)
                        if (geoLat.hasFocus()) geoLng.requestFocus()
                        geoLng.setSelection(geoLng.length())
                    } finally {
                        restoring = false
                    }
                    scheduleRender(0L)
                }
                return
            }
        }
        scheduleRender(DEBOUNCE_MS)
    }

    private fun updateCounter() {
        val ctx = context ?: return
        val n = textField.length()
        textCounter.text = getString(R.string.cr_counter, n, TEXT_MAX)
        textCounter.setTextColor(
            ctx.attrColor(if (n >= TEXT_MAX) R.attr.statusDue else R.attr.textMuted)
        )
    }

    /** "41.0082,28.9784" ya da "41,0082,28,9784" -> (enlem, boylam). Tek sayıysa null. */
    private fun splitPair(raw: String): Pair<String, String>? {
        val t = raw.replace(" ", "").replace(';', ',')
        DOTTED_PAIR_RE.find(t)?.let { return it.groupValues[1] to it.groupValues[2] }
        val parts = t.split(',')
        if (parts.size == 4 && INT_RE.matches(parts[0]) && DIGITS_RE.matches(parts[1]) &&
            INT_RE.matches(parts[2]) && DIGITS_RE.matches(parts[3])
        ) {
            return "${parts[0]}.${parts[1]}" to "${parts[2]}.${parts[3]}"
        }
        return null
    }

    /* ---------------- Building the payload ---------------- */

    private fun str(e: EditText): String = e.text?.toString() ?: ""

    private fun empty(format: BarcodeFormat = BarcodeFormat.QR_CODE) = Spec(null, format, null, null)

    private fun fail(msg: String, format: BarcodeFormat = BarcodeFormat.QR_CODE) = Spec(null, format, null, msg)

    private fun required(labelRes: Int): Spec =
        fail(getString(R.string.cr_err_required, getString(labelRes)))

    private fun ok(payload: String, caption: String?, format: BarcodeFormat = BarcodeFormat.QR_CODE) =
        Spec(payload, format, caption, null)

    private fun isPhone(s: String) = PHONE_RE.matches(s) && s.count { it.isDigit() } >= 3

    private fun firstLine(t: String): String {
        val l = t.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: t.trim()
        return if (l.length > 60) l.take(60) + "…" else l
    }

    private fun buildSpec(): Spec = when (kind) {
        QrKind.TEXT -> {
            val s = str(textField)
            if (s.isBlank()) empty() else ok(s, firstLine(s))
        }
        QrKind.URL -> {
            val s = str(urlField).trim()
            when {
                s.isEmpty() -> empty()
                !QrParser.isUrl(s) -> fail(getString(R.string.cr_err_url))
                else -> {
                    val full = QrPayload.url(s)
                    ok(full, full)
                }
            }
        }
        QrKind.WIFI -> buildWifi()
        QrKind.CONTACT -> buildContact()
        QrKind.PHONE -> {
            val n = str(phoneField).trim()
            when {
                n.isEmpty() -> empty()
                !isPhone(n) -> fail(getString(R.string.cr_err_phone))
                else -> ok(QrPayload.phone(n), n)
            }
        }
        QrKind.EMAIL -> {
            val to = str(emTo).trim()
            val subject = str(emSubject).trim()
            val body = str(emBody)
            when {
                to.isEmpty() && subject.isEmpty() && body.isBlank() -> empty()
                to.isEmpty() -> required(R.string.cr_f_to)
                !EMAIL_RE.matches(to) -> fail(getString(R.string.cr_err_email))
                else -> ok(QrPayload.email(to, subject, body.trim()), to)
            }
        }
        QrKind.SMS -> {
            val n = str(smsPhone).trim()
            val msg = str(smsBody)
            when {
                n.isEmpty() && msg.isBlank() -> empty()
                n.isEmpty() -> required(R.string.cr_f_number)
                !isPhone(n) -> fail(getString(R.string.cr_err_phone))
                else -> ok(QrPayload.sms(n, msg.trim()), n)
            }
        }
        QrKind.GEO -> buildGeo()
        QrKind.BARCODE -> buildBarcode()
        else -> empty()
    }

    private fun buildWifi(): Spec {
        val ssid = str(wifiSsid)
        val pass = str(wifiPass)
        val sec = secValue()
        return when {
            ssid.isEmpty() && (pass.isEmpty() || sec == "nopass") -> empty()
            ssid.isBlank() -> required(R.string.cr_f_ssid)
            sec != "nopass" && pass.isEmpty() -> required(R.string.cr_f_password)
            sec == "WPA" && pass.length < 8 -> fail(getString(R.string.cr_err_wpa))
            else -> ok(QrPayload.wifi(ssid, if (sec == "nopass") "" else pass, sec, wifiHidden.isChecked), ssid)
        }
    }

    private fun buildContact(): Spec {
        val name = str(ctName).trim()
        val phone = str(ctPhone).trim()
        val email = str(ctEmail).trim()
        val org = str(ctOrg).trim()
        val job = str(ctJob).trim()
        val address = str(ctAddress).trim()
        val web = str(ctUrl).trim()
        val note = str(ctNote).trim()
        val all = listOf(name, phone, email, org, job, address, web, note)
        return when {
            all.all { it.isEmpty() } -> empty()
            name.isEmpty() && phone.isEmpty() && email.isEmpty() -> fail(getString(R.string.cr_err_contact))
            email.isNotEmpty() && !EMAIL_RE.matches(email) -> fail(getString(R.string.cr_err_email))
            phone.isNotEmpty() && !isPhone(phone) -> fail(getString(R.string.cr_err_phone))
            else -> {
                val site = if (web.isNotEmpty() && QrParser.isUrl(web)) QrParser.normalizeUrl(web) else web
                val payload = QrPayload.contact(name, phone, email, org, job, address, site, note)
                ok(payload, name.ifEmpty { phone.ifEmpty { email } })
            }
        }
    }

    private fun buildGeo(): Spec {
        val latS = str(geoLat).trim().replace(',', '.')
        val lngS = str(geoLng).trim().replace(',', '.')
        if (latS.isEmpty() && lngS.isEmpty()) return empty()
        if (latS.isEmpty()) return required(R.string.cr_f_lat)
        if (lngS.isEmpty()) return required(R.string.cr_f_lng)
        val lat = if (NUM_RE.matches(latS)) latS.toDoubleOrNull() else null
        val lng = if (NUM_RE.matches(lngS)) lngS.toDoubleOrNull() else null
        return when {
            lat == null -> fail(getString(R.string.cr_err_number, getString(R.string.cr_f_lat)))
            lng == null -> fail(getString(R.string.cr_err_number, getString(R.string.cr_f_lng)))
            lat < -90.0 || lat > 90.0 -> fail(getString(R.string.cr_err_lat))
            lng < -180.0 || lng > 180.0 -> fail(getString(R.string.cr_err_lng))
            else -> ok(QrPayload.geo(latS, lngS), "$latS, $lngS")
        }
    }

    private fun buildBarcode(): Spec {
        if (isEan()) {
            val f = BarcodeFormat.EAN_13
            val c = str(bcCode).replace(" ", "").trim()
            return when {
                c.isEmpty() -> empty(f)
                !DIGITS_RE.matches(c) -> fail(getString(R.string.cr_err_ean_digits), f)
                c.length == 12 -> {
                    val check = eanCheckDigit(c)
                    val full = c + check
                    ok(full, "EAN-13 · $full · " + getString(R.string.cr_ean_check_added, check.toString()), f)
                }
                c.length == 13 -> {
                    val check = eanCheckDigit(c.substring(0, 12))
                    if (c[12].digitToInt() != check) {
                        fail(getString(R.string.cr_err_ean_check, check.toString()), f)
                    } else {
                        ok(c, "EAN-13 · $c", f)
                    }
                }
                else -> fail(getString(R.string.cr_err_ean_len), f)
            }
        }
        val f = BarcodeFormat.CODE_128
        val c = str(bcCode).trim()
        if (c.isEmpty()) return empty(f)
        val bad = c.firstOrNull { it.code < 32 || it.code > 126 }
        return when {
            bad != null -> fail(getString(R.string.cr_err_code128, bad.toString()), f)
            c.length > CODE128_MAX -> fail(getString(R.string.cr_err_code128_long), f)
            else -> ok(c, "Code 128 · $c", f)
        }
    }

    /** EAN-13 kontrol hanesi (ilk 12 hane). */
    private fun eanCheckDigit(first12: String): Int {
        var sum = 0
        for (i in 0 until 12) {
            val d = first12[i].digitToInt()
            sum += if (i % 2 == 0) d else d * 3
        }
        return (10 - sum % 10) % 10
    }

    /* ---------------- Rendering ---------------- */

    private fun scheduleRender(delayMs: Long) {
        main.removeCallbacks(renderRunnable)
        main.postDelayed(renderRunnable, delayMs)
    }

    /** Açık renkler beyaz zeminde zor okunur: çok açıksa koyulaştır. */
    private fun readableFg(c: Int): Int {
        val opaque = ColorUtils.setAlphaComponent(c, 0xFF)
        return if (ColorUtils.calculateLuminance(opaque) > 0.35) ColorUtils.blendARGB(opaque, Color.BLACK, 0.45f) else opaque
    }

    private fun render() {
        if (view == null || fields.isEmpty()) return
        val ctx = context ?: return
        val spec = try {
            buildSpec()
        } catch (e: Exception) {
            fail(getString(R.string.cr_err_generic))
        }
        showError(spec.error)
        val payload = spec.payload
        if (payload == null) {
            generation++
            shown = null
            showEmpty()
            setActionsEnabled(false)
            return
        }
        val format = spec.format
        val isQr = format == BarcodeFormat.QR_CODE
        val fg = if (isQr) readableFg(Settings.qrForeground(ctx)) else Color.BLACK
        val ecc = Settings.qrErrorLevel(ctx).coerceIn(0, 3)
        val cap = spec.caption
        val prev = shown
        if (prev != null && prev.payload == payload && prev.format == format && prev.fg == fg && (!isQr || prev.ecc == ecc)) {
            if (prev.caption != cap) {
                shown = Shown(payload, format, cap, prev.bitmap, fg, ecc)
                showCaption(cap)
            }
            setActionsEnabled(true)
            return
        }
        val gen = ++generation
        val margin = if (isQr) 2 else 16
        try {
            executor.execute {
                val bmp: Bitmap? = try {
                    QrCodec.encode(payload, format, 1024, fg, Color.WHITE, margin, ecc)
                } catch (e: Exception) {
                    null
                } catch (e: OutOfMemoryError) {
                    null
                }
                main.post {
                    if (gen != generation || view == null || !isAdded) return@post
                    if (bmp == null) {
                        shown = null
                        showError(getString(if (isQr) R.string.cr_err_too_long else R.string.cr_err_generic))
                        showEmpty()
                        setActionsEnabled(false)
                    } else {
                        shown = Shown(payload, format, cap, bmp, fg, ecc)
                        showBitmap(bmp, cap)
                        setActionsEnabled(true)
                    }
                }
            }
        } catch (e: Exception) {
            // Yürütücü kapandıysa (ekran kapanırken) sessizce geç
        }
    }

    private fun showError(msg: String?) {
        if (msg.isNullOrEmpty()) {
            errorView.visibility = View.GONE
        } else {
            errorView.text = msg
            errorView.visibility = View.VISIBLE
        }
    }

    private fun showEmpty() {
        preview.setImageDrawable(null)
        preview.visibility = View.GONE
        caption.visibility = View.GONE
        if (previewEmpty.visibility != View.VISIBLE) {
            previewEmpty.visibility = View.VISIBLE
            previewEmpty.alpha = 0f
            previewEmpty.animate().alpha(1f).setDuration(200L).start()
        }
    }

    private fun showBitmap(bmp: Bitmap, cap: String?) {
        // Modüller keskin kalsın: yakın komşu çizim
        val d = BitmapDrawable(resources, bmp)
        d.isFilterBitmap = false
        d.setAntiAlias(false)
        preview.setImageDrawable(d)
        if (preview.visibility != View.VISIBLE) {
            previewEmpty.visibility = View.GONE
            preview.visibility = View.VISIBLE
            preview.alpha = 0f
            preview.scaleX = 0.96f
            preview.scaleY = 0.96f
            preview.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260L).start()
        }
        showCaption(cap)
    }

    private fun showCaption(cap: String?) {
        if (cap.isNullOrBlank()) {
            caption.visibility = View.GONE
        } else {
            caption.text = cap
            caption.visibility = View.VISIBLE
        }
    }

    /* ---------------- Options: color swatches ---------------- */

    private fun buildSwatches(ctx: Context) {
        swatchRow.removeAllViews()
        val brand = readableFg(ctx.attrColor(R.attr.brandColor))
        val colors = SWATCHES.toMutableList()
        colors += brand
        colors.forEachIndexed { i, c ->
            val cell = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ctx.dp(46), 1f)
            }
            val dot = View(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(ctx.dp(40), ctx.dp(40), Gravity.CENTER)
                tag = c
                isClickable = true
                isFocusable = true
                contentDescription = getString(SWATCH_NAMES[i])
                setOnClickListener {
                    ViewKit.tick(it)
                    Settings.setQrForeground(ctx, c)
                    refreshSwatches()
                    scheduleRender(0L)
                }
                pressable(0.88f)
            }
            cell.addView(dot)
            swatchRow.addView(cell)
        }
        refreshSwatches()
    }

    private fun refreshSwatches() {
        val ctx = context ?: return
        val selected = Settings.qrForeground(ctx)
        for (i in 0 until swatchRow.childCount) {
            val cell = swatchRow.getChildAt(i) as? ViewGroup ?: continue
            val dot = cell.getChildAt(0) ?: continue
            val c = dot.tag as? Int ?: continue
            val on = c == selected
            dot.background = swatchDrawable(ctx, c, on)
            dot.isSelected = on
        }
    }

    private fun swatchDrawable(ctx: Context, color: Int, selected: Boolean): Drawable {
        val ringColor = if (selected) ctx.attrColor(com.google.android.material.R.attr.colorOnSurface) else Color.TRANSPARENT
        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(ctx.dp(2), ringColor)
        }
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(maxOf(1, ctx.dp(1)), ctx.attrColor(R.attr.glassStroke))
        }
        val layers = LayerDrawable(arrayOf<Drawable>(ring, dot))
        val inset = ctx.dp(5)
        layers.setLayerInset(1, inset, inset, inset, inset)
        return layers
    }

    /* ---------------- Actions ---------------- */

    private fun stylePill(ctx: Context, root: View, icon: ImageView, label: TextView, primary: Boolean) {
        val fg: Int
        if (primary) {
            root.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(ctx.attrColor(R.attr.brandColor), ctx.attrColor(R.attr.brandColor2)),
            ).apply { cornerRadius = ctx.dpf(999f) }
            fg = ctx.attrColor(R.attr.onBrand)
            icon.imageTintList = ColorStateList.valueOf(fg)
        } else {
            root.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassFillStrong))
            fg = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
            icon.imageTintList = ColorStateList.valueOf(ctx.attrColor(R.attr.brandColor))
        }
        label.setTextColor(fg)
        label.typeface = ctx.inter(InterWeight.SEMIBOLD)
        root.pressable(0.97f)
    }

    private fun setActionsEnabled(on: Boolean) {
        for (b in listOf(shareBtn, saveBtn, historyBtn)) {
            b.isEnabled = on
            b.alpha = if (on) 1f else 0.45f
        }
    }

    private fun fileName(s: Shown): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val prefix = if (s.format == BarcodeFormat.QR_CODE) "QR" else "Barcode"
        return "$prefix-$stamp"
    }

    private fun poster(s: Shown): Bitmap {
        val ctx = requireContext()
        return try {
            QrImages.renderPoster(ctx, s.bitmap, s.caption, Color.WHITE)
        } catch (e: Exception) {
            s.bitmap
        } catch (e: OutOfMemoryError) {
            s.bitmap
        }
    }

    private fun onShare() {
        val act = activity ?: return
        val s = shown ?: return
        ViewKit.tick(shareBtn)
        try {
            QrImages.share(act, poster(s), fileName(s))
        } catch (e: Exception) {
            toast(R.string.cr_save_failed)
            return
        }
        addToHistory(s)
    }

    private fun onSaveToGallery() {
        val act = activity ?: return
        val s = shown ?: return
        ViewKit.tick(saveBtn)
        val saved = try {
            QrImages.saveToGallery(act, poster(s), fileName(s))
        } catch (e: Exception) {
            false
        }
        if (saved) {
            toast(R.string.cr_saved_gallery)
            addToHistory(s)
        } else {
            toast(if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) R.string.cr_save_permission else R.string.cr_save_failed)
        }
    }

    private fun onAddToHistory() {
        val ctx = context ?: return
        val s = shown ?: return
        ViewKit.tick(historyBtn)
        addToHistory(s)
        toast(if (Settings.saveHistory(ctx)) R.string.cr_history_added else R.string.cr_history_off)
    }

    private fun addToHistory(s: Shown) {
        val ctx = context ?: return
        HistoryStore.add(ctx, s.payload, s.format.name, HistoryEntry.CREATE)
    }

    private fun toast(res: Int) {
        val ctx = context ?: return
        Toast.makeText(ctx, res, Toast.LENGTH_SHORT).show()
    }

    /* ---------------- Keyboard ---------------- */

    /** Klavye açıkken odaktaki alan klavyenin altında kalmasın. */
    private fun ensureFocusedVisible() {
        if (view == null) return
        val sv = scroll
        val f = sv.findFocus() ?: return
        if (f === sv) return
        val r = Rect()
        f.getDrawingRect(r)
        try {
            sv.offsetDescendantRectToMyCoords(f, r)
        } catch (e: IllegalArgumentException) {
            return
        }
        val margin = sv.context.dp(20)
        val visibleTop = sv.scrollY + sv.paddingTop
        val visibleBottom = sv.scrollY + sv.height - sv.paddingBottom
        if (r.bottom + margin > visibleBottom) {
            sv.smoothScrollBy(0, r.bottom + margin - visibleBottom)
        } else if (r.top - margin < visibleTop) {
            sv.smoothScrollBy(0, r.top - margin - visibleTop)
        }
    }
}
