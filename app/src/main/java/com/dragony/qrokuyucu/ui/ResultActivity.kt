package com.dragony.qrokuyucu.ui

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.HistoryEntry
import com.dragony.qrokuyucu.data.HistoryStore
import com.dragony.qrokuyucu.data.QrContent
import com.dragony.qrokuyucu.data.QrField
import com.dragony.qrokuyucu.data.QrKind
import com.dragony.qrokuyucu.data.QrParser
import com.dragony.qrokuyucu.data.Settings
import com.dragony.qrokuyucu.qr.QrCodec
import com.google.zxing.BarcodeFormat
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Result / detail screen for one code: what it is, its fields, safe actions (nothing is opened,
 * dialled or sent by itself: the user always taps, and the other app still asks before sending),
 * and the code image to share or save.
 */
class ResultActivity : ThemedActivity() {

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_RAW = "raw"
        const val EXTRA_FORMAT = "format"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_FRESH = "fresh"
        private const val EXTRA_TIME = "time"

        private const val STAR_YELLOW = 0xFFFFCC00.toInt()
        private const val RED = 0xFFFF3B30.toInt()
        private const val AMBER = 0xFFFF9500.toInt()
        private const val GREEN = 0xFF34C759.toInt()

        fun intent(ctx: Context, entry: HistoryEntry, fresh: Boolean): Intent =
            Intent(ctx, ResultActivity::class.java)
                .putExtra(EXTRA_ID, entry.id)
                .putExtra(EXTRA_RAW, entry.raw)
                .putExtra(EXTRA_FORMAT, entry.format)
                .putExtra(EXTRA_SOURCE, entry.source)
                .putExtra(EXTRA_TIME, entry.time)
                .putExtra(EXTRA_FRESH, fresh)
    }

    /** One button in the actions area. */
    private class Act(@DrawableRes val icon: Int, val label: String, val id: Int = View.NO_ID, val run: () -> Unit)

    private lateinit var entry: HistoryEntry
    private lateinit var content: QrContent
    /** True when the entry is in the history (false when history is off). */
    private var stored = false

    private var codeBitmap: Bitmap? = null
    private var codeFormat: BarcodeFormat? = null
    private val io: ExecutorService = Executors.newSingleThreadExecutor()

    private lateinit var titleView: TextView
    private lateinit var smallTitle: TextView
    private lateinit var favButton: ImageView

    private val onSurface: Int
        get() = attrColor(com.google.android.material.R.attr.colorOnSurface)
    private val muted: Int
        get() = attrColor(R.attr.textMuted)
    private val brand: Int
        get() = attrColor(R.attr.brandColor)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loaded = loadEntry()
        if (loaded == null) {
            finish()
            return
        }
        entry = loaded
        content = loaded.content()
        setContentView(R.layout.activity_result)

        val appBar = findViewById<View>(R.id.rs_app_bar)
        val contentRoot = findViewById<View>(R.id.rs_content)
        applyEdgeToEdge(this, appBar, contentRoot)
        setupTopBar(appBar)
        setupHeader()
        setupLink()
        setupFields()
        setupTextLinks()
        setupActions()
        setupCode()

        if (getIntent().getBooleanExtra(EXTRA_FRESH, false) && savedInstanceState == null) playReveal()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun loadEntry(): HistoryEntry? {
        val i = getIntent()
        val id = i.getStringExtra(EXTRA_ID)
        if (id != null) {
            val found = HistoryStore.get(this, id)
            if (found != null) {
                stored = true
                return found
            }
        }
        val raw = i.getStringExtra(EXTRA_RAW) ?: return null
        val format = i.getStringExtra(EXTRA_FORMAT) ?: "QR_CODE"
        val source = i.getStringExtra(EXTRA_SOURCE) ?: HistoryEntry.SCAN
        val time = i.getLongExtra(EXTRA_TIME, System.currentTimeMillis())
        return HistoryEntry(
            id ?: UUID.randomUUID().toString(), raw, format, QrParser.parse(raw, format).kind, source, time,
        )
    }

    private fun displayTitle(): String =
        entry.label.ifBlank { content.title }.ifBlank { content.raw.take(60) }

    // ---------------- Top bar ----------------

    private fun roundGlass(): Drawable = Glass.shape(this, fill = attrColor(R.attr.glassFillStrong))

    private fun setupTopBar(appBar: View) {
        val spacer = findViewById<View>(R.id.rs_top_spacer)
        val line = findViewById<View>(R.id.rs_bar_line)
        val back = findViewById<ImageView>(R.id.rs_back)
        val more = findViewById<ImageView>(R.id.rs_more)
        val scroll = findViewById<NestedScrollView>(R.id.rs_scroll)
        val contentRoot = findViewById<View>(R.id.rs_content)
        favButton = findViewById(R.id.rs_fav)
        smallTitle = findViewById(R.id.rs_small_title)

        for (b in listOf(back, favButton, more)) {
            b.background = roundGlass()
            b.imageTintList = ColorStateList.valueOf(onSurface)
            b.pressable(0.9f)
        }
        back.setOnClickListener { finish() }
        more.setOnClickListener {
            ViewKit.tick(it)
            showMore()
        }
        favButton.setOnClickListener { toggleFavorite() }
        updateFavorite(animate = false)

        line.setBackgroundColor(ColorUtils.setAlphaComponent(onSurface, 0x22))
        val barColor = attrColor(R.attr.glassDialog, 0xF5FBFAFF.toInt())
        val barBg = ColorDrawable(ColorUtils.setAlphaComponent(barColor, maxOf(0xE6, Color.alpha(barColor))))
        barBg.alpha = 0
        appBar.background = barBg

        // Spacer = status bar + bar height, so the header starts right under the bar.
        val barHeight = dp(60)
        ViewCompat.setOnApplyWindowInsetsListener(spacer) { v, insets ->
            val top = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            val lp = v.layoutParams
            if (lp.height != top + barHeight) {
                lp.height = top + barHeight
                v.layoutParams = lp
            }
            insets
        }

        fun update(y: Int) {
            val f = (y / dpf(28f)).coerceIn(0f, 1f)
            barBg.alpha = (255 * f).toInt()
            line.alpha = f
            if (!::titleView.isInitialized) return
            // The small title appears once the big title has slid under the bar.
            val titleBottom = offsetTop(titleView, contentRoot) + titleView.height
            val start = titleBottom - spacer.height - dp(24)
            smallTitle.alpha = ((y - start) / dpf(24f)).coerceIn(0f, 1f)
        }
        scroll.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, _ -> update(scrollY) }
        )
        scroll.post { update(scroll.scrollY) }
    }

    private fun offsetTop(view: View, ancestor: View): Int {
        var y = 0
        var v: View = view
        while (v !== ancestor) {
            y += v.top
            v = v.parent as? View ?: break
        }
        return y
    }

    private fun updateFavorite(animate: Boolean) {
        if (!stored) {
            favButton.visibility = View.GONE
            return
        }
        favButton.visibility = View.VISIBLE
        val fav = entry.favorite
        favButton.setImageResource(if (fav) R.drawable.ic_star_filled else R.drawable.ic_star)
        favButton.imageTintList = ColorStateList.valueOf(if (fav) STAR_YELLOW else onSurface)
        favButton.contentDescription = getString(if (fav) R.string.rs_unfavorite else R.string.rs_favorite)
        if (animate && animationsEnabled()) {
            favButton.animate().cancel()
            favButton.scaleX = 0.7f
            favButton.scaleY = 0.7f
            favButton.animate().scaleX(1f).scaleY(1f).setDuration(380L)
                .setInterpolator(OvershootInterpolator(3f)).start()
        }
    }

    private fun toggleFavorite() {
        if (!stored) return
        val fav = !entry.favorite
        HistoryStore.setFavorite(this, entry.id, fav)
        entry = entry.copy(favorite = fav)
        ViewKit.tick(favButton)
        updateFavorite(animate = true)
    }

    // ---------------- 1. Header ----------------

    private fun setupHeader() {
        val holder = findViewById<FrameLayout>(R.id.rs_tile_holder)
        val tile = ViewKit.iconTile(this, Kinds.icon(content.kind), Kinds.color(content.kind), 52)
        tile.layoutParams = FrameLayout.LayoutParams(dp(52), dp(52), Gravity.START or Gravity.TOP)
        holder.addView(tile, 0)

        val check = findViewById<ImageView>(R.id.rs_check)
        check.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(attrColor(R.attr.statusPaid, GREEN))
            setStroke(dp(2), attrColor(R.attr.glassFillStrong, Color.WHITE) or 0xFF000000.toInt())
        }
        check.imageTintList = ColorStateList.valueOf(Color.WHITE)

        findViewById<TextView>(R.id.rs_kind).setText(Kinds.label(content.kind))
        val relative = if (System.currentTimeMillis() - entry.time < DateUtils.MINUTE_IN_MILLIS) {
            getString(R.string.rs_just_now)
        } else {
            DateUtils.getRelativeTimeSpanString(
                entry.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            ).toString()
        }
        val parts = listOf(Kinds.formatName(entry.format), relative, sourceLabel()).filter { it.isNotBlank() }
        findViewById<TextView>(R.id.rs_meta).text = parts.joinToString("  ·  ")

        titleView = findViewById(R.id.rs_title)
        updateTitle()
    }

    private fun sourceLabel(): String = when (entry.source) {
        HistoryEntry.SCAN -> getString(R.string.rs_source_scan)
        HistoryEntry.IMAGE -> getString(R.string.rs_source_image)
        HistoryEntry.CREATE -> getString(R.string.rs_source_create)
        else -> ""
    }

    private fun updateTitle() {
        val t = displayTitle()
        titleView.text = t
        smallTitle.text = t
    }

    // ---------------- 2. Link preview & safety ----------------

    private fun urlOf(): String = content.field("url") ?: QrParser.normalizeUrl(content.raw)

    private fun setupLink() {
        if (content.kind != QrKind.URL) return
        val url = urlOf()
        findViewById<View>(R.id.rs_link_card).visibility = View.VISIBLE
        findViewById<TextView>(R.id.rs_url).text = highlightedUrl(url)

        val box = findViewById<LinearLayout>(R.id.rs_warnings)
        if (Settings.linkWarnings(this)) fillWarnings(box, url) else box.visibility = View.GONE

        val open = findViewById<LinearLayout>(R.id.rs_open)
        val onBrand = attrColor(R.attr.onBrand)
        open.background = primaryBackground()
        findViewById<ImageView>(R.id.rs_open_icon).imageTintList = ColorStateList.valueOf(onBrand)
        findViewById<TextView>(R.id.rs_open_label).setTextColor(onBrand)
        open.pressable(0.97f)
        open.setOnClickListener {
            ViewKit.tick(it)
            openLinkSafely(url)
        }
    }

    /** Whole URL muted, the host in the text color, the domain a person recognises bold in the brand color. */
    private fun highlightedUrl(url: String): CharSequence {
        val sb = SpannableStringBuilder(url)
        val host = LinkSafety.hostOf(url)
        if (host.isEmpty()) return sb
        val schemeEnd = url.indexOf("://").let { if (it < 0) 0 else it + 3 }
        val authorityEnd = schemeEnd + LinkSafety.authority(url).length
        val from = authorityEnd - host.length
        if (from < schemeEnd) return sb
        val hostStart = url.lastIndexOf(host, startIndex = from, ignoreCase = true)
        if (hostStart < schemeEnd) return sb
        val hostEnd = hostStart + host.length
        sb.setSpan(ForegroundColorSpan(onSurface), hostStart, hostEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val reg = LinkSafety.registrableHost(host)
        if (reg.isNotEmpty() && reg.length <= host.length && host.endsWith(reg, ignoreCase = true)) {
            val regStart = hostEnd - reg.length
            sb.setSpan(ForegroundColorSpan(brand), regStart, hostEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(StyleSpan(Typeface.BOLD), regStart, hostEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }

    @ColorInt
    private fun severityColor(s: LinkSafety.Severity): Int = when (s) {
        LinkSafety.Severity.DANGER -> attrColor(R.attr.statusOverdue, RED)
        LinkSafety.Severity.CAUTION -> attrColor(R.attr.statusDue, AMBER)
        LinkSafety.Severity.INFO -> brand
    }

    private fun fillWarnings(box: LinearLayout, url: String) {
        val warnings = LinkSafety.check(url)
        if (warnings.isEmpty()) {
            if (LinkSafety.isHttps(url)) {
                box.addView(noteRow(getString(R.string.rs_safe_https), attrColor(R.attr.statusPaid, GREEN), R.drawable.ic_shield, 0))
            } else {
                box.visibility = View.GONE
            }
            return
        }
        warnings.forEachIndexed { i, w ->
            val icon = if (w.severity == LinkSafety.Severity.DANGER) R.drawable.ic_warning else R.drawable.ic_shield
            box.addView(noteRow(w.message(this), severityColor(w.severity), icon, if (i == 0) 0 else dp(8)))
        }
    }

    private fun noteRow(text: String, @ColorInt color: Int, @DrawableRes icon: Int, topMargin: Int): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.TOP
        row.setPadding(dp(12), dp(10), dp(14), dp(10))
        row.background = Glass.shape(
            this,
            fill = ColorUtils.setAlphaComponent(color, 0x1F),
            stroke = ColorUtils.setAlphaComponent(color, 0x47),
            radiusPx = dpf(14f),
        )
        val iv = ImageView(this)
        iv.setImageResource(icon)
        iv.imageTintList = ColorStateList.valueOf(color)
        iv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val ivLp = LinearLayout.LayoutParams(dp(18), dp(18))
        ivLp.setMargins(0, dp(1), 0, 0)
        row.addView(iv, ivLp)
        val tv = TextView(this)
        tv.text = text
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        tv.typeface = inter(InterWeight.MEDIUM)
        tv.setTextColor(onSurface)
        tv.setLineSpacing(dpf(2f), 1f)
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) })
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { this.topMargin = topMargin }
        return row
    }

    /** Opens [url] only after a tap; with warnings the user confirms first. */
    private fun openLinkSafely(url: String) {
        val warnings = if (Settings.linkWarnings(this)) LinkSafety.check(url) else emptyList<LinkSafety.Warning>()
        if (warnings.isEmpty()) {
            launchUrl(url)
            return
        }
        val host = LinkSafety.hostOf(url)
        val site = LinkSafety.registrableHost(host).ifEmpty { host }
        val msg = StringBuilder(getString(R.string.rs_real_site, site))
        for (w in warnings) msg.append("\n\n• ").append(w.message(this))
        Sheets.confirm(
            this, getString(R.string.rs_open_risky_title), msg.toString(),
            getString(R.string.rs_open_anyway), destructive = true,
        ) { launchUrl(url) }
    }

    private fun launchUrl(url: String) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        start(i)
    }

    // ---------------- 3. Fields ----------------

    private fun setupFields() {
        val card = findViewById<View>(R.id.rs_fields)
        val header = findViewById<View>(R.id.rs_fields_header)
        val list = findViewById<LinearLayout>(R.id.rs_fields_list)
        // A link is already shown in full in the preview card.
        val fields = if (content.kind == QrKind.URL) emptyList<QrField>() else content.fields.filter { it.value.isNotBlank() }
        if (fields.isEmpty()) {
            card.visibility = View.GONE
            header.visibility = View.GONE
            return
        }
        fields.forEachIndexed { i, f ->
            if (i > 0) list.addView(ViewKit.divider(this, 16))
            list.addView(fieldRow(f))
        }
    }

    private fun fieldRow(f: QrField): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(58)
        row.setPadding(dp(16), dp(10), dp(6), dp(10))
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val label = TextView(this)
        label.text = Kinds.fieldLabel(this, f.key)
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        label.typeface = inter(InterWeight.MEDIUM)
        label.setTextColor(muted)
        val value = TextView(this)
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        value.typeface = inter(InterWeight.REGULAR)
        value.setTextColor(onSurface)
        value.setLineSpacing(dpf(2f), 1f)
        value.setPadding(0, dp(2), 0, 0)
        texts.addView(label)
        texts.addView(value)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val isPassword = f.key == "password" && content.kind == QrKind.WIFI
        if (isPassword) {
            var shown = false
            value.text = mask(f.value)
            lateinit var eye: ImageView
            eye = smallIcon(R.drawable.rs_ic_eye, getString(R.string.rs_show_password)) {
                shown = !shown
                value.text = if (shown) f.value else mask(f.value)
                value.setTextIsSelectable(shown)
                eye.setImageResource(if (shown) R.drawable.rs_ic_eye_off else R.drawable.rs_ic_eye)
                eye.contentDescription = getString(if (shown) R.string.rs_hide_password else R.string.rs_show_password)
            }
            row.addView(eye)
        } else {
            value.text = displayValue(f)
            value.setTextIsSelectable(true)
        }
        if (f.key == "url") {
            row.addView(smallIcon(R.drawable.ic_open, getString(R.string.rs_open_link)) {
                openLinkSafely(QrParser.normalizeUrl(f.value))
            })
        }
        row.addView(smallIcon(R.drawable.ic_copy, getString(R.string.rs_copy_value)) { ViewKit.copy(this, f.value) })
        row.isLongClickable = true
        row.setOnLongClickListener {
            ViewKit.copy(this, f.value)
            true
        }
        return row
    }

    private fun mask(s: String): String = "•".repeat(s.length.coerceIn(6, 16))

    private fun displayValue(f: QrField): String = when (f.key) {
        "security" -> if (f.value == "-" || f.value.equals("nopass", true)) getString(R.string.rs_open_network) else f.value
        "hidden" -> getString(R.string.rs_yes)
        "start", "end" -> formatICal(f.value)
        else -> f.value
    }

    private fun currentLocale(): Locale {
        val list = resources.configuration.locales
        return if (list.size() == 0) Locale.getDefault() else list.get(0)
    }

    private fun formatICal(v: String): String {
        val ms = QrParser.parseICalTime(v) ?: return v
        val dateOnly = v.trim().removeSuffix("Z").length <= 8
        val df = if (dateOnly) DateFormat.getDateInstance(DateFormat.MEDIUM, currentLocale())
        else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, currentLocale())
        return df.format(Date(ms))
    }

    private fun smallIcon(@DrawableRes icon: Int, desc: String, onClick: () -> Unit): ImageView {
        val iv = ImageView(this)
        iv.setImageResource(icon)
        iv.imageTintList = ColorStateList.valueOf(brand)
        iv.setPadding(dp(10), dp(10), dp(10), dp(10))
        iv.contentDescription = desc
        iv.isClickable = true
        iv.isFocusable = true
        iv.setBackgroundResource(R.drawable.bg_row_pressed)
        iv.layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        iv.setOnClickListener {
            ViewKit.tick(it)
            onClick()
        }
        iv.pressable(0.86f)
        return iv
    }

    // ---------------- Links inside plain text ----------------

    private fun setupTextLinks() {
        if (content.kind != QrKind.TEXT) return
        val urls = LinkSafety.findUrls(content.raw)
        if (urls.isEmpty()) return
        findViewById<View>(R.id.rs_links_header).visibility = View.VISIBLE
        findViewById<View>(R.id.rs_links_card).visibility = View.VISIBLE
        val list = findViewById<LinearLayout>(R.id.rs_links_list)
        urls.forEachIndexed { i, u ->
            if (i > 0) list.addView(ViewKit.divider(this, 62))
            val host = LinkSafety.hostOf(u).removePrefix("www.").ifEmpty { u }
            val tile = ViewKit.iconTile(this, R.drawable.ic_k_url, Kinds.color(QrKind.URL), 32)
            val r = ViewKit.row(this, tile, host, u, null)
            r.subtitle.maxLines = 2
            r.subtitle.ellipsize = TextUtils.TruncateAt.END
            r.root.setOnClickListener {
                ViewKit.tick(it)
                openLinkSafely(u)
            }
            r.root.setOnLongClickListener {
                ViewKit.copy(this, u)
                true
            }
            list.addView(r.root)
        }
    }

    // ---------------- 4. Actions ----------------

    private fun setupActions() {
        val acts = mutableListOf<Act>()
        when (content.kind) {
            QrKind.URL -> {
                val url = urlOf()
                acts += Act(R.drawable.ic_copy, getString(R.string.rs_copy_link), R.id.rs_copy) { ViewKit.copy(this, url) }
                acts += Act(R.drawable.ic_share, getString(R.string.rs_share_link), R.id.rs_share) { shareText(url) }
            }
            QrKind.WIFI -> {
                acts += Act(R.drawable.ic_wifi_connect, getString(R.string.rs_wifi_connect)) { connectWifi() }
                val pw = content.field("password")
                if (!pw.isNullOrEmpty()) {
                    acts += Act(R.drawable.ic_copy, getString(R.string.rs_copy_password)) { ViewKit.copy(this, pw) }
                }
            }
            QrKind.CONTACT -> {
                acts += Act(R.drawable.ic_person_add, getString(R.string.rs_add_contact)) { addContact(null) }
                content.field("phone")?.let { p ->
                    acts += Act(R.drawable.ic_call, getString(R.string.rs_call)) { dial(p) }
                }
                content.field("email")?.let { m ->
                    acts += Act(R.drawable.ic_k_email, getString(R.string.rs_send_email)) { email(m, null, null) }
                }
            }
            QrKind.PHONE -> {
                val p = content.field("phone") ?: content.raw
                acts += Act(R.drawable.ic_call, getString(R.string.rs_call)) { dial(p) }
                acts += Act(R.drawable.ic_person_add, getString(R.string.rs_add_contact)) { addContact(p) }
                acts += Act(R.drawable.ic_k_sms, getString(R.string.rs_send_sms)) { sms(p, null) }
            }
            QrKind.EMAIL -> {
                val to = content.field("email") ?: content.raw
                acts += Act(R.drawable.ic_k_email, getString(R.string.rs_send_email)) {
                    email(to, content.field("subject"), content.field("message"))
                }
            }
            QrKind.SMS -> {
                val p = content.field("phone") ?: ""
                acts += Act(R.drawable.ic_k_sms, getString(R.string.rs_open_messages)) { sms(p, content.field("message")) }
            }
            QrKind.GEO -> {
                val lat = content.field("lat") ?: ""
                val lng = content.field("lng") ?: ""
                acts += Act(R.drawable.ic_map, getString(R.string.rs_open_maps)) { openMap(lat, lng) }
                acts += Act(R.drawable.ic_copy, getString(R.string.rs_copy_coords)) { ViewKit.copy(this, "$lat, $lng") }
            }
            QrKind.EVENT -> {
                acts += Act(R.drawable.ic_calendar, getString(R.string.rs_add_calendar)) { addEvent() }
            }
            QrKind.PRODUCT, QrKind.BARCODE -> {
                val code = content.field("code") ?: content.raw.trim()
                acts += Act(R.drawable.ic_search, getString(R.string.rs_search_web)) { webSearch(code) }
            }
            QrKind.TEXT -> Unit
        }
        if (acts.none { it.id == R.id.rs_copy }) {
            acts += Act(R.drawable.ic_copy, getString(R.string.rs_copy), R.id.rs_copy) { ViewKit.copy(this, content.raw) }
        }
        if (acts.none { it.id == R.id.rs_share }) {
            acts += Act(R.drawable.ic_share, getString(R.string.rs_share), R.id.rs_share) { shareText(content.raw) }
        }
        acts += Act(R.drawable.ic_qr, getString(R.string.rs_show_qr)) { showQrFullScreen() }

        val box = findViewById<LinearLayout>(R.id.rs_actions)
        var rest: List<Act> = acts
        // The link's primary action ("Open link") lives in the preview card.
        if (content.kind != QrKind.URL && acts.isNotEmpty()) {
            box.addView(
                actionButton(acts[0], primary = true),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            rest = acts.drop(1)
        }
        addButtonGrid(box, rest)
    }

    /** Two glass pills per line. */
    private fun addButtonGrid(box: LinearLayout, acts: List<Act>) {
        for (pair in acts.chunked(2)) {
            val line = LinearLayout(this)
            line.orientation = LinearLayout.HORIZONTAL
            pair.forEachIndexed { i, a ->
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (pair.size == 2) {
                    if (i == 0) lp.marginEnd = dp(5) else lp.marginStart = dp(5)
                }
                line.addView(actionButton(a, primary = false), lp)
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (box.childCount > 0) lp.topMargin = dp(10)
            box.addView(line, lp)
        }
    }

    private fun primaryBackground(): Drawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(attrColor(R.attr.brandColor), attrColor(R.attr.brandColor2)),
    ).apply { cornerRadius = dpf(999f) }

    private fun actionButton(a: Act, primary: Boolean): View {
        val fg = if (primary) attrColor(R.attr.onBrand) else onSurface
        val button = LinearLayout(this)
        button.orientation = LinearLayout.HORIZONTAL
        button.gravity = Gravity.CENTER
        button.minimumHeight = dp(if (primary) 54 else 50)
        button.setPadding(dp(14), dp(6), dp(14), dp(6))
        button.background = if (primary) primaryBackground() else Glass.shape(this, fill = attrColor(R.attr.glassFillStrong))
        button.isClickable = true
        button.isFocusable = true
        button.contentDescription = a.label
        if (a.id != View.NO_ID) button.id = a.id

        val icon = ImageView(this)
        icon.setImageResource(a.icon)
        icon.imageTintList = ColorStateList.valueOf(if (primary) fg else brand)
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        button.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)))

        val label = TextView(this)
        label.text = a.label
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (primary) 16f else 15f)
        label.typeface = inter(InterWeight.SEMIBOLD)
        label.setTextColor(fg)
        label.maxLines = 1
        label.ellipsize = TextUtils.TruncateAt.END
        label.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        button.addView(
            label,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(8) },
        )
        button.setOnClickListener {
            ViewKit.tick(it)
            a.run()
        }
        button.pressable(0.97f)
        return button
    }

    // ---------------- Intents (all opened only on a tap) ----------------

    private fun start(i: Intent): Boolean = try {
        startActivity(i)
        true
    } catch (e: ActivityNotFoundException) {
        toast(R.string.b_no_app)
        false
    } catch (e: SecurityException) {
        toast(R.string.b_no_app)
        false
    }

    private fun toast(@StringRes res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    private fun toastLong(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_TEXT, text)
        start(Intent.createChooser(send, null))
    }

    private fun cleanNumber(n: String): String {
        val c = n.trim().filter { it.isDigit() || it == '+' || it == '*' || it == '#' || it == ',' || it == ';' }
        return c.ifEmpty { n.trim() }
    }

    /** Opens the dialer with the number filled in; the user presses call. */
    private fun dial(number: String) {
        start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", cleanNumber(number), null)))
    }

    /** Opens the messages app with number (and text); the user sends. */
    private fun sms(number: String, body: String?) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", cleanNumber(number), null))
        if (!body.isNullOrEmpty()) i.putExtra("sms_body", body)
        start(i)
    }

    /** Opens the mail app with a draft; the user sends. */
    private fun email(to: String, subject: String?, body: String?) {
        val address = to.trim()
        val i = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null))
        i.putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        if (!subject.isNullOrEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, subject)
        if (!body.isNullOrEmpty()) i.putExtra(Intent.EXTRA_TEXT, body)
        start(i)
    }

    private fun openMap(lat: String, lng: String) {
        val label = (content.field("place") ?: "").ifBlank { "$lat, $lng" }
        val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(" + Uri.encode(label) + ")")
        start(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun webSearch(code: String) {
        launchUrl("https://www.google.com/search?q=" + Uri.encode(code))
    }

    /** Contacts app's "new contact" form, pre-filled; needs no permission. */
    private fun addContact(phoneOnly: String?) {
        val i = Intent(ContactsContract.Intents.Insert.ACTION)
        i.type = ContactsContract.RawContacts.CONTENT_TYPE
        if (content.kind == QrKind.CONTACT) {
            content.field("name")?.let { i.putExtra(ContactsContract.Intents.Insert.NAME, it) }
            val phoneKeys = listOf(
                ContactsContract.Intents.Insert.PHONE,
                ContactsContract.Intents.Insert.SECONDARY_PHONE,
                ContactsContract.Intents.Insert.TERTIARY_PHONE,
            )
            content.fields.filter { it.key == "phone" }.map { it.value }.zip(phoneKeys).forEach { (v, k) -> i.putExtra(k, v) }
            val mailKeys = listOf(
                ContactsContract.Intents.Insert.EMAIL,
                ContactsContract.Intents.Insert.SECONDARY_EMAIL,
                ContactsContract.Intents.Insert.TERTIARY_EMAIL,
            )
            content.fields.filter { it.key == "email" }.map { it.value }.zip(mailKeys).forEach { (v, k) -> i.putExtra(k, v) }
            content.field("org")?.let { i.putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
            content.field("job")?.let { i.putExtra(ContactsContract.Intents.Insert.JOB_TITLE, it) }
            content.field("address")?.let { i.putExtra(ContactsContract.Intents.Insert.POSTAL, it) }
            val notes = listOfNotNull(content.field("note"), content.field("url")).joinToString("\n")
            if (notes.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.NOTES, notes)
        } else if (!phoneOnly.isNullOrEmpty()) {
            i.putExtra(ContactsContract.Intents.Insert.PHONE, phoneOnly)
        }
        start(i)
    }

    /** Calendar app's "new event" form, pre-filled; needs no permission. */
    private fun addEvent() {
        val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
        content.field("summary")?.let { i.putExtra(CalendarContract.Events.TITLE, it) }
        content.field("place")?.let { i.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        content.field("note")?.let { i.putExtra(CalendarContract.Events.DESCRIPTION, it) }
        val startRaw = content.field("start")
        val begin = startRaw?.let { QrParser.parseICalTime(it) }
        if (begin != null && startRaw != null) {
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            if (startRaw.trim().removeSuffix("Z").length <= 8) i.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        }
        content.field("end")?.let { QrParser.parseICalTime(it) }?.let { i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
        start(i)
    }

    // ---------------- Wi-Fi ----------------

    private fun connectWifi() {
        val ssid = content.field("ssid") ?: ""
        val pw = content.field("password") ?: ""
        val sec = (content.field("security") ?: "-").uppercase(Locale.ROOT)
        val hidden = content.field("hidden") == "true"
        // Android 11+: the system "add network" sheet (no permission needed). WEP is not supported there.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && ssid.isNotEmpty() && sec != "WEP") {
            if (addNetworkR(ssid, pw, sec, hidden)) return
        }
        if (pw.isNotEmpty()) {
            ScanFlow.copySilently(this, pw)
            toastLong(getString(R.string.rs_wifi_pw_copied, ssid))
        } else {
            toastLong(getString(R.string.rs_wifi_pick, ssid))
        }
        start(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun addNetworkR(ssid: String, pw: String, sec: String, hidden: Boolean): Boolean {
        return try {
            val b = WifiNetworkSuggestion.Builder().setSsid(ssid)
            val open = pw.isEmpty() || sec == "-" || sec == "NOPASS"
            if (!open) {
                if (sec == "SAE" || sec == "WPA3") b.setWpa3Passphrase(pw) else b.setWpa2Passphrase(pw)
            }
            if (hidden) b.setIsHiddenSsid(true)
            val list = ArrayList<WifiNetworkSuggestion>()
            list.add(b.build())
            val i = Intent(android.provider.Settings.ACTION_WIFI_ADD_NETWORKS)
            i.putParcelableArrayListExtra(android.provider.Settings.EXTRA_WIFI_NETWORK_LIST, list)
            startActivity(i)
            true
        } catch (e: Exception) {
            false
        }
    }

    // ---------------- 5. Code image ----------------

    private fun writableFormat(): BarcodeFormat {
        val f = try {
            BarcodeFormat.valueOf(entry.format)
        } catch (e: Exception) {
            BarcodeFormat.QR_CODE
        }
        return if (f in QrCodec.WRITE_FORMATS) f else BarcodeFormat.QR_CODE
    }

    @ColorInt
    private fun opaque(@ColorInt c: Int): Int = if (Color.alpha(c) == 0) Color.WHITE else c or 0xFF000000.toInt()

    private fun setupCode() {
        val card = findViewById<View>(R.id.rs_code_card)
        val header = findViewById<View>(R.id.rs_code_header)
        val frame = findViewById<FrameLayout>(R.id.rs_code_frame)
        val image = findViewById<ImageView>(R.id.rs_code_image)
        val fg = Settings.qrForeground(this)
        val bg = Settings.qrBackground(this)
        val ecc = Settings.qrErrorLevel(this)
        frame.background = Glass.shape(
            this, fill = opaque(bg), stroke = ColorUtils.setAlphaComponent(Color.BLACK, 0x14), radiusPx = dpf(22f),
        )
        val format = writableFormat()
        val twoD = format == BarcodeFormat.QR_CODE || format == BarcodeFormat.DATA_MATRIX
        if (!twoD) {
            image.layoutParams = image.layoutParams.apply { height = dp(140) }
        }

        val buttons = findViewById<LinearLayout>(R.id.rs_code_buttons)
        val share = actionButton(Act(R.drawable.ic_share, getString(R.string.rs_share)) { shareImage() }, primary = false)
        val save = actionButton(Act(R.drawable.ic_download_img, getString(R.string.rs_save_gallery)) { saveImage() }, primary = false)
        buttons.addView(share, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) })
        buttons.addView(save, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(5) })
        share.isEnabled = false
        save.isEnabled = false

        val raw = content.raw
        io.execute {
            var used = format
            var bmp: Bitmap? = try {
                QrCodec.encode(raw, format, 1024, fg, bg, 2, ecc)
            } catch (e: Exception) {
                null
            }
            if (bmp == null && format != BarcodeFormat.QR_CODE) {
                used = BarcodeFormat.QR_CODE
                bmp = try {
                    QrCodec.encode(raw, BarcodeFormat.QR_CODE, 1024, fg, bg, 2, ecc)
                } catch (e: Exception) {
                    null
                }
            }
            val result = bmp
            val resultFormat = used
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (result == null) {
                    card.visibility = View.GONE
                    header.visibility = View.GONE
                    return@runOnUiThread
                }
                codeBitmap = result
                codeFormat = resultFormat
                if (resultFormat != format) {
                    image.layoutParams = image.layoutParams.apply { height = dp(240) }
                }
                image.setImageDrawable(sharpDrawable(result))
                share.isEnabled = true
                save.isEnabled = true
            }
        }
    }

    /** Nearest-neighbour scaling so the modules stay crisp. */
    private fun sharpDrawable(bmp: Bitmap): BitmapDrawable =
        BitmapDrawable(resources, bmp).apply { isFilterBitmap = false }

    private fun posterName(): String = displayTitle().ifBlank { "qr" }

    private fun poster(): Bitmap? {
        val bmp = codeBitmap ?: return null
        return try {
            QrImages.renderPoster(this, bmp, displayTitle(), opaque(Settings.qrBackground(this)))
        } catch (e: Throwable) {
            bmp
        }
    }

    private fun shareImage() {
        val p = poster() ?: return
        QrImages.share(this, p, posterName())
    }

    private fun saveImage() {
        val p = poster() ?: return
        val needPermission = QrImages.needsStoragePermission(this)
        val ok = QrImages.saveToGallery(this, p, posterName())
        toast(
            when {
                ok -> R.string.rs_saved
                needPermission -> R.string.rs_need_permission
                else -> R.string.rs_save_failed
            }
        )
    }

    /** Big code on a dark backdrop with full screen brightness, so someone else can scan it. */
    private fun showQrFullScreen() {
        val existing = codeBitmap
        if (existing != null && codeFormat == BarcodeFormat.QR_CODE) {
            showCodeDialog(existing)
            return
        }
        val raw = content.raw
        val fg = Settings.qrForeground(this)
        val bg = Settings.qrBackground(this)
        val ecc = Settings.qrErrorLevel(this)
        io.execute {
            val bmp: Bitmap? = try {
                QrCodec.encode(raw, BarcodeFormat.QR_CODE, 1024, fg, bg, 2, ecc)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (bmp == null) toast(R.string.rs_code_failed) else showCodeDialog(bmp)
            }
        }
    }

    private fun showCodeDialog(bmp: Bitmap) {
        val d = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = FrameLayout(this)
        root.setBackgroundColor(0xF0000000.toInt())
        root.isClickable = true

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER_HORIZONTAL

        val dm = resources.displayMetrics
        val side = (minOf(dm.widthPixels, dm.heightPixels) * 0.74f).toInt()
        val box = FrameLayout(this)
        box.background = Glass.shape(
            this, fill = opaque(Settings.qrBackground(this)), stroke = Color.TRANSPARENT, radiusPx = dpf(28f),
        )
        val pad = dp(20)
        box.setPadding(pad, pad, pad, pad)
        val img = ImageView(this)
        img.setImageDrawable(sharpDrawable(bmp))
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        img.contentDescription = getString(R.string.rs_code_desc)
        box.addView(img, FrameLayout.LayoutParams(side, side))
        column.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val title = TextView(this)
        title.text = displayTitle()
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        title.typeface = inter(InterWeight.SEMIBOLD)
        title.setTextColor(Color.WHITE)
        title.gravity = Gravity.CENTER
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        column.addView(
            title,
            LinearLayout.LayoutParams(side + pad * 2, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(20) },
        )

        val hint = TextView(this)
        hint.setText(R.string.rs_tap_to_close)
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        hint.typeface = inter(InterWeight.REGULAR)
        hint.setTextColor(0x99FFFFFF.toInt())
        hint.gravity = Gravity.CENTER
        column.addView(
            hint,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )

        root.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
        )
        root.setOnClickListener { d.dismiss() }
        d.setContentView(root)
        d.setCanceledOnTouchOutside(true)
        d.show()
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            val lp = w.attributes
            lp.screenBrightness = 1f
            w.attributes = lp
        }
        if (animationsEnabled()) {
            column.alpha = 0f
            column.scaleX = 0.92f
            column.scaleY = 0.92f
            column.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320L)
                .setInterpolator(OvershootInterpolator(1.4f)).start()
        }
    }

    // ---------------- 6. More menu ----------------

    private fun showMore() {
        val actions = mutableListOf<Sheets.Action>()
        if (stored) actions += Sheets.Action(R.drawable.ic_edit, getString(R.string.rs_rename)) { rename() }
        actions += Sheets.Action(R.drawable.ic_copy, getString(R.string.rs_copy_raw)) { ViewKit.copy(this, content.raw) }
        if (stored) {
            actions += Sheets.Action(R.drawable.ic_delete, getString(R.string.b_delete), destructive = true) { confirmDelete() }
        }
        Sheets.actions(this, displayTitle(), actions)
    }

    private fun rename() {
        val hint = content.title.ifBlank { content.raw.take(40) }
        Sheets.input(this, getString(R.string.rs_rename), entry.label, hint) { text ->
            val current = HistoryStore.get(this, entry.id)
            if (current != null) {
                entry = current.copy(label = text)
                HistoryStore.update(this, entry)
                updateTitle()
            }
        }
    }

    private fun confirmDelete() {
        Sheets.confirm(
            this, getString(R.string.rs_delete_title), getString(R.string.rs_delete_message),
            getString(R.string.b_delete), destructive = true,
        ) {
            HistoryStore.delete(this, entry.id)
            finish()
        }
    }

    // ---------------- Fresh-scan reveal ----------------

    private fun playReveal() {
        val ids = listOf(
            R.id.rs_header_card, R.id.rs_link_card, R.id.rs_fields_header, R.id.rs_fields,
            R.id.rs_links_header, R.id.rs_links_card, R.id.rs_actions, R.id.rs_code_header, R.id.rs_code_card,
        )
        var delay = 0L
        for (id in ids) {
            val v = findViewById<View>(id) ?: continue
            if (v.visibility != View.VISIBLE) continue
            v.revealUp(delay)
            delay += 55L
        }
        val check = findViewById<ImageView>(R.id.rs_check)
        check.visibility = View.VISIBLE
        if (!animationsEnabled()) return
        check.scaleX = 0f
        check.scaleY = 0f
        check.animate().scaleX(1f).scaleY(1f).setStartDelay(260L).setDuration(420L)
            .setInterpolator(OvershootInterpolator(3.2f))
            .withEndAction {
                // Soft pulse once it has landed
                check.animate().scaleX(1.2f).scaleY(1.2f).setStartDelay(0L).setDuration(140L)
                    .withEndAction {
                        check.animate().scaleX(1f).scaleY(1f).setDuration(260L)
                            .setInterpolator(OvershootInterpolator(2f)).start()
                    }.start()
            }.start()
    }
}
