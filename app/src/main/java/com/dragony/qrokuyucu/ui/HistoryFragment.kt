package com.dragony.qrokuyucu.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.HistoryEntry
import com.dragony.qrokuyucu.data.HistoryStore
import com.dragony.qrokuyucu.data.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Geçmiş sekmesi: arama, filtre (Tümü / Taranan / Oluşturulan / Favoriler), güne göre gruplanmış
 * cam kartlar, yıldız, uzun basınca eylemler, silince "geri al" hapı.
 */
class HistoryFragment : Fragment() {

    private lateinit var search: EditText
    private lateinit var searchClear: ImageView
    private lateinit var filter: GlassSegmentedControl
    private lateinit var clearBtn: TextView
    private lateinit var list: RecyclerView
    private lateinit var empty: View
    private lateinit var emptyBox: LinearLayout
    private lateinit var emptyIcon: ImageView
    private lateinit var emptyTitle: TextView
    private lateinit var emptyText: TextView
    private lateinit var offNote: View
    private lateinit var undoBar: View
    private lateinit var undoAction: TextView

    private val adapter = HistoryAdapter()
    private var filterIndex = 0
    private var query = ""
    private var pendingUndo: HistoryEntry? = null
    private var emptyPill: TextView? = null
    private var emptyKey = 0
    private val handler = Handler(Looper.getMainLooper())
    private val hideUndoRunnable = Runnable { hideUndo(animate = true) }

    /** Satır başlığı ve arama metni önbelleği (her tuşta yeniden ayrıştırmamak için). */
    private class Meta(val raw: String, val label: String, val title: String, val hay: String)

    private val metaCache = HashMap<String, Meta>()

    private val storeListener = HistoryStore.Listener {
        if (isAdded && view != null) refresh()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_history, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = view.context
        filterIndex = savedInstanceState?.getInt(STATE_FILTER, 0) ?: 0

        search = view.findViewById(R.id.hs_search)
        searchClear = view.findViewById(R.id.hs_search_clear)
        filter = view.findViewById(R.id.hs_filter)
        clearBtn = view.findViewById(R.id.hs_clear)
        list = view.findViewById(R.id.hs_list)
        empty = view.findViewById(R.id.hs_empty)
        emptyBox = view.findViewById(R.id.hs_empty_box)
        emptyIcon = view.findViewById(R.id.hs_empty_icon)
        emptyTitle = view.findViewById(R.id.hs_empty_title)
        emptyText = view.findViewById(R.id.hs_empty_text)
        offNote = view.findViewById(R.id.hs_off_note)
        undoBar = view.findViewById(R.id.hs_undo)
        undoAction = view.findViewById(R.id.hs_undo_action)

        val onSurface = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
        val muted = ctx.attrColor(R.attr.textMuted)
        val brand = ctx.attrColor(R.attr.brandColor)

        // Search field
        search.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassField), radiusPx = ctx.dpf(16f))
        searchClear.imageTintList = ColorStateList.valueOf(muted)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                searchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
                refresh()
            }
        })
        search.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard(v)
                true
            } else {
                false
            }
        }
        searchClear.setOnClickListener { search.setText("") }

        // Clear pill
        val clearIcon = ctx.getDrawable(R.drawable.ic_clear_all)?.mutate()
        clearIcon?.setBounds(0, 0, ctx.dp(18), ctx.dp(18))
        clearIcon?.setTint(brand)
        clearBtn.setCompoundDrawablesRelative(clearIcon, null, null, null)
        clearBtn.pressable(0.94f)
        clearBtn.setOnClickListener { showClearSheet() }

        // Filter
        filter.setSegments(
            listOf(
                getString(R.string.hs_filter_all),
                getString(R.string.hs_filter_scanned),
                getString(R.string.hs_filter_created),
                getString(R.string.hs_filter_favorites),
            )
        )
        // Four labels in one row: a little tighter than the control's default so "Oluşturulan" fits on small phones
        for (i in 0 until filter.childCount) {
            val tv = filter.getChildAt(i) as? TextView ?: continue
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            tv.setPadding(ctx.dp(3), 0, ctx.dp(3), 0)
        }
        filter.setSelectedIndex(filterIndex, false)
        filter.setOnSegmentSelectedListener { i ->
            filterIndex = i
            ViewKit.tick(filter)
            refresh()
            list.scrollToPosition(0)
        }

        // List
        list.layoutManager = LinearLayoutManager(ctx)
        list.adapter = adapter
        list.itemAnimator = null
        padForBottomNav(list)
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard(recyclerView)
            }
        })

        // "History is off" note
        offNote.background = Glass.shape(ctx, radiusPx = ctx.dpf(18f))
        view.findViewById<ImageView>(R.id.hs_off_icon).imageTintList =
            ColorStateList.valueOf(ctx.attrColor(R.attr.statusDue))
        val offLink = view.findViewById<TextView>(R.id.hs_off_link)
        offLink.pressable(0.94f)
        offLink.setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }

        // Empty state
        emptyIcon.imageTintList = ColorStateList.valueOf(onSurface)

        // Undo pill
        undoBar.background = Glass.shape(ctx, fill = ctx.attrColor(R.attr.glassDialog), radiusPx = ctx.dpf(999f))
        undoBar.elevation = ctx.dpf(8f)
        val undoIcon = ctx.getDrawable(R.drawable.ic_undo)?.mutate()
        undoIcon?.setBounds(0, 0, ctx.dp(18), ctx.dp(18))
        undoIcon?.setTint(brand)
        undoAction.setCompoundDrawablesRelative(undoIcon, null, null, null)
        undoAction.pressable(0.94f)
        undoAction.setOnClickListener {
            val e = pendingUndo
            val c = context
            if (e != null && c != null) {
                ViewKit.tick(undoAction)
                HistoryStore.restore(c, e)
            }
            hideUndo(animate = true)
        }

        view.findViewById<View>(R.id.hs_content).revealUp()
    }

    override fun onStart() {
        super.onStart()
        HistoryStore.addListener(storeListener)
        refresh()
    }

    override fun onStop() {
        HistoryStore.removeListener(storeListener)
        hideUndo(animate = false)
        super.onStop()
    }

    override fun onDestroyView() {
        handler.removeCallbacksAndMessages(null)
        emptyPill = null
        emptyKey = 0
        super.onDestroyView()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_FILTER, filterIndex)
    }

    /* ---------------- Data ---------------- */

    private fun refresh() {
        val ctx = context ?: return
        if (view == null) return
        offNote.visibility = if (Settings.saveHistory(ctx)) View.GONE else View.VISIBLE

        val all = HistoryStore.all(ctx).sortedByDescending { it.time }
        clearBtn.isEnabled = all.isNotEmpty()
        clearBtn.alpha = if (all.isNotEmpty()) 1f else 0.45f

        val nq = PickerSheet.norm(query)
        val shown = all.filter { e ->
            val passFilter = when (filterIndex) {
                1 -> e.source == HistoryEntry.SCAN || e.source == HistoryEntry.IMAGE
                2 -> e.source == HistoryEntry.CREATE
                3 -> e.favorite
                else -> true
            }
            passFilter && (nq.isEmpty() || meta(ctx, e).hay.contains(nq))
        }
        adapter.submit(buildItems(ctx, shown))

        when {
            all.isEmpty() -> showEmpty(
                1, R.drawable.ic_nav_history, R.string.hs_empty_title, R.string.hs_empty_text, R.string.hs_empty_action,
            ) { selectTab(0) }
            shown.isNotEmpty() -> hideEmpty()
            nq.isNotEmpty() -> showEmpty(2, R.drawable.ic_search, R.string.hs_nomatch_title, R.string.hs_nomatch_text, 0, null)
            filterIndex == 3 -> showEmpty(3, R.drawable.ic_star, R.string.hs_nofav_title, R.string.hs_nofav_text, 0, null)
            filterIndex == 1 -> showEmpty(
                4, R.drawable.ic_nav_scan, R.string.hs_noscan_title, R.string.hs_noscan_text, R.string.hs_empty_action,
            ) { selectTab(0) }
            filterIndex == 2 -> showEmpty(
                5, R.drawable.ic_nav_create, R.string.hs_nocreate_title, R.string.hs_nocreate_text, R.string.hs_nocreate_action,
            ) { selectTab(1) }
            else -> hideEmpty()
        }
    }

    private fun meta(ctx: Context, e: HistoryEntry): Meta {
        val cached = metaCache[e.id]
        if (cached != null && cached.raw == e.raw && cached.label == e.label) return cached
        val contentTitle = try {
            e.content().title
        } catch (ex: Exception) {
            ""
        }
        val fallback = e.raw.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        val title = e.label.trim().ifEmpty { contentTitle.trim() }.ifEmpty { fallback }
            .replace('\n', ' ').replace('\r', ' ')
        val hay = PickerSheet.norm(
            listOf(e.raw, e.label, contentTitle, ctx.getString(Kinds.label(e.kind)), Kinds.formatName(e.format))
                .joinToString(" ")
        )
        val m = Meta(e.raw, e.label, title, hay)
        metaCache[e.id] = m
        return m
    }

    private fun currentLocale(ctx: Context): Locale {
        val locales = ctx.resources.configuration.locales
        return if (locales.isEmpty()) Locale.getDefault() else locales.get(0)
    }

    private fun dayKey(cal: Calendar, time: Long): Int {
        cal.timeInMillis = time
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    private fun buildItems(ctx: Context, entries: List<HistoryEntry>): List<Item> {
        val out = ArrayList<Item>(entries.size + 8)
        if (entries.isEmpty()) return out
        val locale = currentLocale(ctx)
        val dayFmt = SimpleDateFormat("d MMMM yyyy", locale)
        val timeFmt = SimpleDateFormat("HH:mm", locale)
        val cal = Calendar.getInstance()
        val now = System.currentTimeMillis()
        val todayKey = dayKey(cal, now)
        cal.timeInMillis = now
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterdayKey = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)

        var i = 0
        while (i < entries.size) {
            val key = dayKey(cal, entries[i].time)
            var j = i + 1
            while (j < entries.size && dayKey(cal, entries[j].time) == key) j++
            val header = when (key) {
                todayKey -> getString(R.string.hs_today)
                yesterdayKey -> getString(R.string.hs_yesterday)
                else -> dayFmt.format(Date(entries[i].time))
            }
            out += Item.Header(header, out.isEmpty())
            for (k in i until j) {
                val e = entries[k]
                val sub = ctx.getString(Kinds.label(e.kind)) + " · " + Kinds.formatName(e.format) + " · " +
                    timeFmt.format(Date(e.time))
                out += Item.Row(e, meta(ctx, e).title, sub, first = k == i, last = k == j - 1)
            }
            i = j
        }
        return out
    }

    /* ---------------- Empty state ---------------- */

    private fun showEmpty(
        key: Int,
        @DrawableRes icon: Int,
        @StringRes title: Int,
        @StringRes text: Int,
        @StringRes action: Int,
        onAction: (() -> Unit)?,
    ) {
        val ctx = context ?: return
        if (emptyKey != key) {
            emptyKey = key
            emptyIcon.setImageResource(icon)
            emptyTitle.setText(title)
            emptyText.setText(text)
            emptyPill?.let { emptyBox.removeView(it) }
            emptyPill = null
            if (action != 0 && onAction != null) {
                val pill = Sheets.pillButton(ctx, getString(action), primary = true)
                pill.setPadding(ctx.dp(26), 0, ctx.dp(26), 0)
                pill.setOnClickListener { onAction() }
                emptyBox.addView(
                    pill,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = ctx.dp(22) },
                )
                emptyPill = pill
            }
        }
        if (empty.visibility != View.VISIBLE) {
            empty.visibility = View.VISIBLE
            empty.revealUp()
        }
    }

    private fun hideEmpty() {
        empty.animate().cancel()
        empty.alpha = 1f
        empty.translationY = 0f
        empty.visibility = View.GONE
        emptyKey = 0
    }

    private fun selectTab(i: Int) {
        hideKeyboard(search)
        (activity as? MainActivity)?.selectTab(i)
    }

    /* ---------------- Actions ---------------- */

    private fun open(e: HistoryEntry) {
        val ctx = context ?: return
        hideKeyboard(search)
        startActivity(ResultActivity.intent(ctx, e, fresh = false))
    }

    private fun showActions(e: HistoryEntry) {
        val ctx = context ?: return
        hideKeyboard(search)
        Sheets.actions(
            ctx,
            meta(ctx, e).title,
            listOf(
                Sheets.Action(R.drawable.ic_open, getString(R.string.hs_open)) { open(e) },
                Sheets.Action(R.drawable.ic_copy, getString(R.string.hs_copy)) { ViewKit.copy(ctx, e.raw) },
                Sheets.Action(R.drawable.ic_share, getString(R.string.hs_share)) { share(e) },
                Sheets.Action(R.drawable.ic_edit, getString(R.string.hs_rename)) { rename(e) },
                Sheets.Action(R.drawable.ic_delete, getString(R.string.hs_delete), destructive = true) { delete(e) },
            ),
        )
    }

    private fun share(e: HistoryEntry) {
        val ctx = context ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, e.raw)
        }
        try {
            startActivity(Intent.createChooser(send, getString(R.string.hs_share)))
        } catch (ex: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.b_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun rename(e: HistoryEntry) {
        val ctx = context ?: return
        val current = HistoryStore.get(ctx, e.id) ?: return
        val initial = current.label.ifEmpty { meta(ctx, current).title }
        Sheets.input(ctx, getString(R.string.hs_rename), initial, getString(R.string.hs_rename_hint)) { text ->
            val latest = HistoryStore.get(ctx, e.id)
            if (latest != null) {
                val contentTitle = try {
                    latest.content().title
                } catch (ex: Exception) {
                    ""
                }
                // Left unchanged (or cleared): show the content's own title again
                val label = if (text.isEmpty() || (latest.label.isEmpty() && text == contentTitle.trim())) "" else text
                if (label != latest.label) HistoryStore.update(ctx, latest.copy(label = label))
            }
        }
    }

    private fun delete(e: HistoryEntry) {
        val ctx = context ?: return
        val removed = HistoryStore.delete(ctx, e.id) ?: return
        ViewKit.tick(list)
        showUndo(removed)
    }

    private fun toggleFavorite(e: HistoryEntry, star: ImageView) {
        val ctx = context ?: return
        ViewKit.tick(star)
        val fav = !(HistoryStore.get(ctx, e.id)?.favorite ?: e.favorite)
        if (animationsEnabled()) {
            star.animate().cancel()
            star.animate().scaleX(1.3f).scaleY(1.3f).setDuration(110L).setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    star.animate().scaleX(1f).scaleY(1f).setDuration(280L).setInterpolator(OvershootInterpolator(3f)).start()
                }.start()
        }
        HistoryStore.setFavorite(ctx, e.id, fav)
    }

    private fun showClearSheet() {
        val ctx = context ?: return
        if (HistoryStore.count(ctx) == 0) return
        hideKeyboard(search)
        Sheets.actions(
            ctx,
            getString(R.string.hs_clear_title),
            listOf(
                Sheets.Action(R.drawable.ic_star, getString(R.string.hs_clear_keep_favs)) {
                    Sheets.confirm(
                        ctx,
                        getString(R.string.hs_clear_keep_confirm_title),
                        getString(R.string.hs_clear_keep_confirm_msg),
                        getString(R.string.hs_clear_confirm),
                    ) {
                        hideUndo(animate = false)
                        HistoryStore.clear(ctx, keepFavorites = true)
                    }
                },
                Sheets.Action(R.drawable.ic_delete, getString(R.string.hs_clear_all), destructive = true) {
                    Sheets.confirm(
                        ctx,
                        getString(R.string.hs_clear_all_confirm_title),
                        getString(R.string.hs_clear_all_confirm_msg),
                        getString(R.string.hs_delete_all_confirm),
                    ) {
                        hideUndo(animate = false)
                        HistoryStore.clear(ctx, keepFavorites = false)
                    }
                },
            ),
        )
    }

    /* ---------------- Undo pill ---------------- */

    private fun showUndo(removed: HistoryEntry) {
        if (view == null) return
        pendingUndo = removed
        handler.removeCallbacks(hideUndoRunnable)
        val lp = undoBar.layoutParams as ViewGroup.MarginLayoutParams
        val navInset = ViewCompat.getRootWindowInsets(undoBar)
            ?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0
        lp.bottomMargin = resources.getDimensionPixelSize(R.dimen.nav_height) +
            resources.getDimensionPixelSize(R.dimen.nav_margin) + requireContext().dp(12) + navInset
        undoBar.layoutParams = lp
        undoBar.animate().cancel()
        if (undoBar.visibility != View.VISIBLE) {
            undoBar.visibility = View.VISIBLE
            if (animationsEnabled()) {
                undoBar.alpha = 0f
                undoBar.translationY = requireContext().dpf(16f)
                undoBar.animate().alpha(1f).translationY(0f).setDuration(260L)
                    .setInterpolator(DecelerateInterpolator(2f)).start()
            } else {
                undoBar.alpha = 1f
                undoBar.translationY = 0f
            }
        } else {
            undoBar.alpha = 1f
            undoBar.translationY = 0f
        }
        handler.postDelayed(hideUndoRunnable, UNDO_MS)
    }

    private fun hideUndo(animate: Boolean) {
        handler.removeCallbacks(hideUndoRunnable)
        pendingUndo = null
        if (view == null || undoBar.visibility != View.VISIBLE) return
        undoBar.animate().cancel()
        if (animate && animationsEnabled()) {
            undoBar.animate().alpha(0f).translationY(requireContext().dpf(12f)).setDuration(200L)
                .withEndAction { undoBar.visibility = View.GONE }.start()
        } else {
            undoBar.visibility = View.GONE
        }
    }

    private fun hideKeyboard(v: View) {
        val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(v.windowToken, 0)
        if (search.hasFocus()) search.clearFocus()
    }

    /* ---------------- List ---------------- */

    private sealed class Item {
        class Header(val text: String, val isFirst: Boolean) : Item()
        class Row(
            val entry: HistoryEntry,
            val title: String,
            val subtitle: String,
            val first: Boolean,
            val last: Boolean,
        ) : Item()
    }

    private class HeaderHolder(val text: TextView) : RecyclerView.ViewHolder(text)

    private class RowHolder(
        val root: LinearLayout,
        val tile: ImageView,
        val title: TextView,
        val subtitle: TextView,
        val star: ImageView,
        val divider: View,
    ) : RecyclerView.ViewHolder(root) {
        var entry: HistoryEntry? = null
        var shapeKey = -1
    }

    private inner class HistoryAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var items: List<Item> = emptyList()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(newItems: List<Item>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun getItemViewType(position: Int): Int = if (items[position] is Item.Header) TYPE_HEADER else TYPE_ROW

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            return if (viewType == TYPE_HEADER) HeaderHolder(makeHeader(ctx)) else makeRow(ctx)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            if (holder is HeaderHolder && item is Item.Header) {
                holder.text.text = item.text
                val ctx = holder.text.context
                holder.text.setPadding(ctx.dp(6), ctx.dp(if (item.isFirst) 8 else 22), ctx.dp(6), ctx.dp(8))
            } else if (holder is RowHolder && item is Item.Row) {
                bindRow(holder, item)
            }
        }
    }

    private fun makeHeader(ctx: Context): TextView = TextView(ctx).apply {
        layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = ctx.inter(InterWeight.SEMIBOLD)
        setTextColor(ctx.attrColor(R.attr.textMuted))
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        isFocusable = false
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private fun makeRow(ctx: Context): RowHolder {
        val onSurface = ctx.attrColor(com.google.android.material.R.attr.colorOnSurface)
        val muted = ctx.attrColor(R.attr.textMuted)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            isClickable = true
            isFocusable = true
        }
        val line = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.dp(66)
            setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(4), ctx.dp(10))
        }
        val tile = ViewKit.iconTile(ctx, R.drawable.ic_k_text, Kinds.color(com.dragony.qrokuyucu.data.QrKind.TEXT), 40)
        line.addView(tile)
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = ctx.inter(InterWeight.MEDIUM)
            setTextColor(onSurface)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }
        val subtitle = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = ctx.inter(InterWeight.REGULAR)
            setTextColor(muted)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
            compoundDrawablePadding = ctx.dp(5)
            gravity = Gravity.CENTER_VERTICAL
            fontFeatureSettings = "tnum"
        }
        texts.addView(title)
        texts.addView(
            subtitle,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = ctx.dp(2) },
        )
        line.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = ctx.dp(14)
                marginEnd = ctx.dp(4)
            },
        )
        val star = ImageView(ctx).apply {
            val pad = ctx.dp(11)
            setPadding(pad, pad, pad, pad)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = RippleDrawable(ColorStateList.valueOf(ctx.attrColor(R.attr.glassPressed)), null, null)
            isClickable = true
            isFocusable = true
        }
        line.addView(star, LinearLayout.LayoutParams(ctx.dp(46), ctx.dp(46)))
        root.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val divider = ViewKit.divider(ctx, 68)
        root.addView(divider)
        root.pressable(0.985f)

        val holder = RowHolder(root, tile, title, subtitle, star, divider)
        root.setOnClickListener { holder.entry?.let { open(it) } }
        root.setOnLongClickListener {
            val e = holder.entry ?: return@setOnLongClickListener false
            ViewKit.tick(root)
            showActions(e)
            true
        }
        star.setOnClickListener { holder.entry?.let { toggleFavorite(it, star) } }
        return holder
    }

    private fun bindRow(h: RowHolder, item: Item.Row) {
        val ctx = h.root.context
        val e = item.entry
        h.entry = e
        val muted = ctx.attrColor(R.attr.textMuted)
        val brand = ctx.attrColor(R.attr.brandColor)

        // Glass card piece: rounded on top for the first row of a day, at the bottom for the last one
        val key = (if (item.first) 1 else 0) or (if (item.last) 2 else 0)
        if (h.shapeKey != key) {
            h.shapeKey = key
            h.root.background = rowBackground(ctx, item.first, item.last)
            val lp = h.root.layoutParams as? RecyclerView.LayoutParams
                ?: RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = if (item.last) ctx.dp(2) else 0
            h.root.layoutParams = lp
        }
        h.divider.visibility = if (item.last) View.GONE else View.VISIBLE

        val color = Kinds.color(e.kind)
        h.tile.setImageResource(Kinds.icon(e.kind))
        h.tile.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(ColorUtils.blendARGB(color, Color.WHITE, 0.18f), color),
        ).apply { cornerRadius = ctx.dpf(12f) }

        h.title.text = item.title
        h.subtitle.text = item.subtitle
        val sourceIcon = when (e.source) {
            HistoryEntry.CREATE -> R.drawable.ic_nav_create
            HistoryEntry.IMAGE -> R.drawable.ic_gallery
            else -> 0
        }
        val glyph = if (sourceIcon != 0) ctx.getDrawable(sourceIcon)?.mutate() else null
        glyph?.setBounds(0, 0, ctx.dp(14), ctx.dp(14))
        glyph?.setTint(muted)
        h.subtitle.setCompoundDrawablesRelative(glyph, null, null, null)

        h.star.setImageResource(if (e.favorite) R.drawable.ic_star_filled else R.drawable.ic_star)
        h.star.imageTintList = ColorStateList.valueOf(if (e.favorite) brand else muted)
        h.star.contentDescription = getString(if (e.favorite) R.string.hs_fav_remove else R.string.hs_fav_add)

        val source = when (e.source) {
            HistoryEntry.CREATE -> getString(R.string.hs_src_created) + ", "
            HistoryEntry.IMAGE -> getString(R.string.hs_src_image) + ", "
            else -> ""
        }
        h.root.contentDescription = item.title + ", " + source + item.subtitle
    }

    private fun rowBackground(ctx: Context, first: Boolean, last: Boolean): Drawable {
        val r = ctx.dpf(22f)
        val top = if (first) r else 0f
        val bottom = if (last) r else 0f
        val radii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        val body = GradientDrawable().apply {
            cornerRadii = radii
            setColor(ctx.attrColor(R.attr.glassFill))
            setStroke(ctx.dp(1), ctx.attrColor(R.attr.glassStroke))
        }
        // Middle pieces push their top/bottom stroke outside the row (clipped), so the day reads as one card
        val hide = ctx.dp(3)
        val layer = LayerDrawable(arrayOf<Drawable>(body))
        layer.setLayerInset(0, 0, if (first) 0 else -hide, 0, if (last) 0 else -hide)
        val mask = GradientDrawable().apply {
            cornerRadii = radii
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(ctx.attrColor(R.attr.glassPressed)), layer, mask)
    }

    private companion object {
        const val STATE_FILTER = "hs_filter"
        const val TYPE_HEADER = 0
        const val TYPE_ROW = 1
        const val UNDO_MS = 4000L
    }
}
