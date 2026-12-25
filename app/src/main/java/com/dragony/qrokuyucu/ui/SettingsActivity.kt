package com.dragony.qrokuyucu.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.HistoryStore
import com.dragony.qrokuyucu.data.Settings
import java.io.File

/**
 * iOS-style settings: a large title that collapses into the top bar, grouped inset glass cards
 * with colored icon tiles, GlassSwitch toggles, GlassSegmentedControls and the ThemePickerView.
 */
class SettingsActivity : ThemedActivity() {

    companion object {
        private const val REPO_URL = "https://github.com/dragony1905/qr-okuyucu"
        private const val DOWNLOAD_URL =
            "https://github.com/dragony1905/qr-okuyucu/releases/latest/download/QrOkuyucu.apk"
        private const val CSV_NAME = "qr-gecmis.csv"

        /** Language tags in the order of the segmented control. */
        private val LANGUAGE_TAGS = listOf("", "tr", "en")

        private const val TILE_BLUE = 0xFF0A84FF.toInt()
        private const val TILE_GREEN = 0xFF30B158.toInt()
        private const val TILE_RED = 0xFFFF3B30.toInt()
        private const val TILE_ORANGE = 0xFFFF9500.toInt()
        private const val TILE_PINK = 0xFFFF2D55.toInt()
        private const val TILE_INDIGO = 0xFF5856D6.toInt()
        private const val TILE_TEAL = 0xFF30B0C7.toInt()
        private const val TILE_GRAY = 0xFF8E8E93.toInt()
    }

    private lateinit var kit: SettingsKit
    private lateinit var groups: LinearLayout
    private var rowPermission: SettingsRow? = null
    private var rowExport: SettingsRow? = null
    private var rowClear: SettingsRow? = null

    private val handler = Handler(Looper.getMainLooper())
    private val recreateRunnable = Runnable {
        if (!isFinishing && !isDestroyed) recreate()
    }
    private val historyListener = HistoryStore.Listener {
        if (!isFinishing && !isDestroyed) updateHistoryRows()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        kit = SettingsKit(this)
        groups = findViewById(R.id.s_groups)

        val appBar = findViewById<View>(R.id.app_bar)
        val content = findViewById<View>(R.id.settings_content)
        applyEdgeToEdge(this, appBar, content)
        setupTopBar(appBar)

        setupAppearance()
        setupGeneral()
        setupScanning()
        setupHistory()
        setupAbout()

        HistoryStore.addListener(historyListener)
    }

    override fun onResume() {
        super.onResume()
        // The user may come back from the system settings page with a changed permission.
        updatePermissionRow()
        updateHistoryRows()
    }

    override fun onDestroy() {
        HistoryStore.removeListener(historyListener)
        handler.removeCallbacks(recreateRunnable)
        super.onDestroy()
    }

    // ---------- Top bar: the large title collapses into a small one ----------

    private fun setupTopBar(appBar: View) {
        val spacer = findViewById<View>(R.id.s_top_spacer)
        val largeTitle = findViewById<TextView>(R.id.s_large_title)
        val smallTitle = findViewById<TextView>(R.id.s_small_title)
        val line = findViewById<View>(R.id.s_bar_line)
        val back = findViewById<ImageView>(R.id.s_btn_back)
        val scroll = findViewById<NestedScrollView>(R.id.settings_scroll)

        back.background = kit.roundGlass()
        back.setOnClickListener { finish() }
        kit.pressFeedback(back, 0.9f)

        line.setBackgroundColor(kit.hairline)
        val barColor = GlassWidgetKit.color(
            this, R.attr.glassDialog, if (GlassWidgetKit.isNight(this)) 0xF21C1830.toInt() else 0xF5FBFAFF.toInt(),
        )
        val barBg = ColorDrawable(ColorUtils.setAlphaComponent(barColor, maxOf(0xE6, Color.alpha(barColor))))
        barBg.alpha = 0
        appBar.background = barBg

        // Spacer = status bar + bar height, so the large title starts right under the bar.
        val barHeight = kit.px(56f)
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
            val h = largeTitle.height.coerceAtLeast(1)
            val f = (y.toFloat() / h).coerceIn(0f, 1f)
            barBg.alpha = (255 * f).toInt()
            line.alpha = f
            smallTitle.alpha = ((f - 0.55f) / 0.45f).coerceIn(0f, 1f)
            // The large title fades and shrinks a little as it slides under the bar.
            largeTitle.alpha = 1f - f * 0.9f
            largeTitle.pivotX = 0f
            largeTitle.pivotY = largeTitle.height.toFloat()
            val s = 1f - 0.06f * f
            largeTitle.scaleX = s
            largeTitle.scaleY = s
        }
        scroll.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, _ -> update(scrollY) }
        )
        scroll.post { update(scroll.scrollY) }
    }

    // ---------- Appearance ----------

    private fun setupAppearance() {
        groups.addView(kit.header(getString(R.string.s_section_appearance)))
        val card = kit.card()
        val picker = ThemePickerView(this)
        picker.setPadding(kit.px(12f), kit.px(16f), kit.px(12f), kit.px(14f))
        picker.mode = ThemeManager.mode(this)
        picker.accent = ThemeManager.accent(this)
        picker.setOnModeSelectedListener { m ->
            ThemeManager.setMode(this, m)
            recreateSoon()
        }
        picker.setOnAccentSelectedListener { a ->
            ThemeManager.setAccent(this, a)
            recreateSoon()
        }
        card.addView(
            picker,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        groups.addView(card)
        groups.addView(kit.footnote(getString(R.string.s_theme_note)))
    }

    /** Lets the selection animation play, then rebuilds the screen with the new theme. */
    private fun recreateSoon() {
        handler.removeCallbacks(recreateRunnable)
        handler.postDelayed(recreateRunnable, 180L)
    }

    // ---------- General: language, haptics, beep ----------

    private fun setupGeneral() {
        groups.addView(kit.header(getString(R.string.s_section_general)))
        val card = kit.card()

        val langRow = kit.row(R.drawable.ic_language, TILE_BLUE, getString(R.string.b_set_language))
        val langSeg = GlassSegmentedControl(this)
        langSeg.setSegments(
            listOf(getString(R.string.s_lang_system), getString(R.string.b_lang_tr), getString(R.string.b_lang_en))
        )
        langSeg.setSelectedIndex(LANGUAGE_TAGS.indexOf(Settings.language(this)).coerceAtLeast(0), animate = false)
        langSeg.contentDescription = getString(R.string.b_set_language)
        langSeg.setOnSegmentSelectedListener { index ->
            val tag = LANGUAGE_TAGS.getOrElse(index) { "" }
            if (tag != Settings.language(this)) {
                Settings.setLanguage(this, tag)
                handler.postDelayed({
                    AppCompatDelegate.setApplicationLocales(
                        if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
                        else LocaleListCompat.forLanguageTags(tag)
                    )
                }, 240L)
            }
        }
        card.addView(withSegment(langRow, langSeg))

        card.addView(kit.divider())
        card.addView(
            switchRow(
                R.drawable.ic_vibrate, TILE_PINK, R.string.st_haptics, R.string.st_haptics_sub,
                Settings.haptics(this),
            ) { on ->
                Settings.setHaptics(this, on)
                if (on) ViewKit.tick(groups)
            }
        )

        card.addView(kit.divider())
        card.addView(
            switchRow(
                R.drawable.ic_bell, TILE_ORANGE, R.string.st_beep, R.string.st_beep_sub,
                Settings.beep(this),
            ) { on ->
                Settings.setBeep(this, on)
                if (on) previewBeep()
            }
        )

        groups.addView(card)
        groups.addView(kit.footnote(getString(R.string.st_language_note)))
    }

    /** A short preview of the scan beep, so the user hears what they turned on. */
    private fun previewBeep() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            handler.postDelayed({
                try {
                    tone.release()
                } catch (e: Exception) {
                    // ignore
                }
            }, 400L)
        } catch (e: Exception) {
            // Some devices refuse a ToneGenerator; the setting still works.
        }
    }

    // ---------- Scanning ----------

    private fun setupScanning() {
        groups.addView(kit.header(getString(R.string.st_section_scan)))
        val card = kit.card()

        card.addView(
            switchRow(
                R.drawable.ic_qr, TILE_BLUE, R.string.st_auto_camera, R.string.st_auto_camera_sub,
                Settings.autoStartCamera(this),
            ) { on -> Settings.setAutoStartCamera(this, on) }
        )

        card.addView(kit.divider())
        card.addView(
            switchRow(
                R.drawable.ic_copy, TILE_INDIGO, R.string.st_auto_copy, R.string.st_auto_copy_sub,
                Settings.autoCopy(this),
            ) { on -> Settings.setAutoCopy(this, on) }
        )

        card.addView(kit.divider())
        card.addView(
            switchRow(
                R.drawable.ic_shield, TILE_GREEN, R.string.st_link_warnings, R.string.st_link_warnings_sub,
                Settings.linkWarnings(this),
            ) { on -> Settings.setLinkWarnings(this, on) }
        )

        card.addView(kit.divider())
        val rowPerm = kit.row(
            R.drawable.ic_camera, TILE_TEAL,
            getString(R.string.st_camera_permission), getString(R.string.st_camera_permission_sub),
        )
        rowPerm.chevron.visibility = View.VISIBLE
        rowPerm.root.setOnClickListener { openAppSettings() }
        rowPermission = rowPerm
        updatePermissionRow()
        card.addView(rowPerm.root)

        groups.addView(card)
        groups.addView(kit.footnote(getString(R.string.st_scan_note)))
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun updatePermissionRow() {
        val row = rowPermission ?: return
        val granted = hasCameraPermission()
        kit.pillValue(
            row,
            getString(if (granted) R.string.st_permission_granted else R.string.st_permission_denied),
        )
        row.value.setTextColor(
            if (granted) GlassWidgetKit.color(this, R.attr.statusPaid, 0xFF16A34A.toInt())
            else GlassWidgetKit.color(this, R.attr.statusDue, 0xFFD97706.toInt())
        )
    }

    private fun openAppSettings() {
        val i = Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        if (!tryStart(i)) {
            // Fall back to the general settings screen.
            if (!tryStart(Intent(android.provider.Settings.ACTION_SETTINGS))) {
                Toast.makeText(this, R.string.b_no_app, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---------- History ----------

    private fun setupHistory() {
        groups.addView(kit.header(getString(R.string.st_section_history)))
        val card = kit.card()

        card.addView(
            switchRow(
                R.drawable.ic_history, TILE_GRAY, R.string.st_save_history, R.string.st_save_history_sub,
                Settings.saveHistory(this),
            ) { on -> Settings.setSaveHistory(this, on) }
        )

        card.addView(kit.divider())
        val export = kit.row(R.drawable.ic_export, TILE_BLUE, getString(R.string.st_export_csv), "")
        export.chevron.visibility = View.VISIBLE
        export.root.setOnClickListener { exportCsv() }
        rowExport = export
        card.addView(export.root)

        card.addView(kit.divider())
        val clear = kit.row(R.drawable.ic_clear_all, TILE_RED, getString(R.string.st_clear_history), "")
        clear.title.setTextColor(GlassWidgetKit.color(this, R.attr.statusOverdue, 0xFFDC2626.toInt()))
        clear.root.setOnClickListener { askClear() }
        rowClear = clear
        card.addView(clear.root)

        updateHistoryRows()
        groups.addView(card)
        groups.addView(kit.footnote(getString(R.string.st_history_note)))
    }

    private fun countText(n: Int): String =
        if (n <= 0) getString(R.string.st_history_empty)
        else resources.getQuantityString(R.plurals.st_history_count, n, n)

    private fun updateHistoryRows() {
        val all = HistoryStore.all(this)
        val total = all.size
        val favorites = all.count { it.favorite }
        rowExport?.let {
            it.subtitle.visibility = View.VISIBLE
            it.subtitle.text = countText(total)
        }
        rowClear?.let {
            it.subtitle.visibility = View.VISIBLE
            it.subtitle.text = if (favorites > 0 && total > 0) {
                getString(R.string.st_clear_sub_fav, countText(total), favorites)
            } else {
                countText(total)
            }
        }
    }

    private fun exportCsv() {
        if (HistoryStore.count(this) == 0) {
            Toast.makeText(this, R.string.st_history_empty_toast, Toast.LENGTH_SHORT).show()
            return
        }
        val uri: Uri = try {
            val dir = File(cacheDir, "shared")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, CSV_NAME)
            // The BOM lets Excel show Turkish letters correctly.
            file.writeText("\uFEFF" + HistoryStore.toCsv(this), Charsets.UTF_8)
            FileProvider.getUriForFile(this, "$packageName.files", file)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.st_export_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, CSV_NAME)
            clipData = ClipData.newRawUri(CSV_NAME, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, getString(R.string.st_export_chooser))
        if (!tryStart(chooser)) Toast.makeText(this, R.string.b_no_app, Toast.LENGTH_SHORT).show()
    }

    private fun askClear() {
        val all = HistoryStore.all(this)
        if (all.isEmpty()) {
            Toast.makeText(this, R.string.st_history_empty_toast, Toast.LENGTH_SHORT).show()
            return
        }
        val favorites = all.count { it.favorite }
        val actions = ArrayList<Sheets.Action>()
        if (favorites > 0) {
            actions.add(
                Sheets.Action(R.drawable.ic_star, getString(R.string.st_clear_keep_fav), destructive = true) {
                    confirmClear(keepFavorites = true)
                }
            )
        }
        actions.add(
            Sheets.Action(R.drawable.ic_delete, getString(R.string.st_clear_everything), destructive = true) {
                confirmClear(keepFavorites = false)
            }
        )
        Sheets.actions(this, getString(R.string.st_clear_title), actions, countText(all.size))
    }

    private fun confirmClear(keepFavorites: Boolean) {
        if (isFinishing || isDestroyed) return
        Sheets.confirm(
            this,
            getString(R.string.st_clear_confirm_title),
            getString(if (keepFavorites) R.string.st_clear_confirm_keep else R.string.st_clear_confirm_all),
            getString(R.string.b_delete),
            destructive = true,
        ) {
            HistoryStore.clear(this, keepFavorites)
            updateHistoryRows()
            Toast.makeText(this, R.string.st_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Row helpers ----------

    /** A row with a [GlassSwitch] at the end; tapping anywhere on the row toggles it. */
    private fun switchRow(
        icon: Int,
        tile: Int,
        titleRes: Int,
        subtitleRes: Int,
        checked: Boolean,
        onChange: (Boolean) -> Unit,
    ): View {
        val row = kit.row(icon, tile, getString(titleRes), getString(subtitleRes))
        val sw = GlassSwitch(this)
        sw.setChecked(checked, animate = false)
        sw.contentDescription = getString(titleRes)
        sw.setOnCheckedChangeListener { _, on -> onChange(on) }
        kit.setTrailing(row, sw)
        row.root.setOnClickListener { sw.toggle() }
        return row.root
    }

    /** A row title with its segmented control underneath, as one block. */
    private fun withSegment(row: SettingsRow, seg: GlassSegmentedControl): View {
        // The title row itself isn't tappable here; only the segments are.
        row.root.background = null
        row.root.setOnTouchListener(null)
        row.root.minimumHeight = kit.px(48f)
        row.root.setPadding(kit.px(15f), kit.px(10f), kit.px(14f), kit.px(2f))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(row.root)
            addView(
                seg,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply {
                        marginStart = kit.px(14f)
                        marginEnd = kit.px(14f)
                        topMargin = kit.px(6f)
                        bottomMargin = kit.px(14f)
                    },
            )
        }
    }

    // ---------- About ----------

    private fun setupAbout() {
        val version = try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: ""
        } catch (e: Exception) {
            ""
        }

        groups.addView(kit.header(getString(R.string.b_set_about)))
        val card = kit.card()

        // App identity: icon, name, version
        val identity = LinearLayout(this)
        identity.orientation = LinearLayout.HORIZONTAL
        identity.gravity = Gravity.CENTER_VERTICAL
        identity.setPadding(kit.px(15f), kit.px(14f), kit.px(14f), kit.px(14f))

        val icon = ImageView(this)
        icon.setImageResource(R.mipmap.ic_launcher_round)
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        identity.addView(icon, LinearLayout.LayoutParams(kit.px(56f), kit.px(56f)))

        val names = LinearLayout(this)
        names.orientation = LinearLayout.VERTICAL
        val appName = TextView(this)
        appName.setText(R.string.app_name)
        appName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        appName.typeface = GlassWidgetKit.font(this, GlassWidgetKit.Weight.SEMIBOLD)
        appName.setTextColor(kit.onSurface)
        val versionView = TextView(this)
        versionView.text = getString(R.string.b_version, version)
        versionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        versionView.typeface = GlassWidgetKit.font(this, GlassWidgetKit.Weight.REGULAR)
        versionView.setTextColor(kit.muted)
        versionView.setPadding(0, kit.px(2f), 0, 0)
        names.addView(appName)
        names.addView(versionView)
        identity.addView(
            names,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = kit.px(14f) },
        )

        val rowDownload = kit.row(
            R.drawable.b_ic_download, kit.brand,
            getString(R.string.b_download), getString(R.string.s_download_sub),
        )
        rowDownload.chevron.visibility = View.VISIBLE
        rowDownload.root.setOnClickListener { openUrl(DOWNLOAD_URL) }

        val rowGithub = kit.row(R.drawable.b_ic_code, TILE_GRAY, getString(R.string.b_github))
        rowGithub.chevron.visibility = View.VISIBLE
        rowGithub.root.setOnClickListener { openUrl(REPO_URL) }

        card.addView(identity)
        card.addView(kit.divider(15f))
        card.addView(rowDownload.root)
        card.addView(kit.divider())
        card.addView(rowGithub.root)
        groups.addView(card)
        groups.addView(kit.footnote(getString(R.string.st_privacy)))
    }

    private fun openUrl(url: String) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (!tryStart(i)) Toast.makeText(this, R.string.b_no_app, Toast.LENGTH_SHORT).show()
    }

    private fun tryStart(i: Intent): Boolean = try {
        startActivity(i)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
