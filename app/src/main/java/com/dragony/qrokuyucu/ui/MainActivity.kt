package com.dragony.qrokuyucu.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.Settings
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView

/** Üç sekme: Tara, Oluştur, Geçmiş. Başka uygulamadan paylaşılan resimdeki kodu da okur. */
class MainActivity : ThemedActivity() {

    companion object {
        private const val TAG_SCAN = "tab_scan"
        private const val TAG_CREATE = "tab_create"
        private const val TAG_HISTORY = "tab_history"
        private val TAB_IDS = listOf(R.id.nav_scan, R.id.nav_create, R.id.nav_history)
        /** Başka ekrandan belirli sekmeyle açmak için (0 Tara, 1 Oluştur, 2 Geçmiş). */
        const val EXTRA_TAB = "tab"
    }

    private lateinit var toolbar: MaterialToolbar
    private lateinit var nav: BottomNavigationView
    private lateinit var navCard: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        toolbar = findViewById(R.id.toolbar)
        nav = findViewById(R.id.bottom_nav)
        navCard = findViewById(R.id.nav_card)

        applyEdgeToEdge(this, findViewById(R.id.top_bar), null)
        setupFloatingInsets()

        toolbar.inflateMenu(R.menu.main)
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            } else {
                false
            }
        }

        if (savedInstanceState == null) {
            val asked = intent.getIntExtra(EXTRA_TAB, -1)
            val startIdx = if (asked in 0..2) asked else if (isShareIntent(intent)) 0 else Settings.lastTab(this)
            val start = TAB_IDS.getOrElse(startIdx) { R.id.nav_scan }
            nav.selectedItemId = start
            show(start)
            handleShare(intent)
        } else {
            updateChrome(itemIdForTag(supportFragmentManager.findFragmentById(R.id.content)?.tag))
        }

        nav.setOnItemSelectedListener { item ->
            hideKeyboard()
            show(item.itemId)
            true
        }
        nav.setOnItemReselectedListener { }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val asked = intent.getIntExtra(EXTRA_TAB, -1)
        if (asked in 0..2) selectTab(asked)
        handleShare(intent)
    }

    /** 0 Tara, 1 Oluştur, 2 Geçmiş */
    fun selectTab(index: Int) {
        val id = TAB_IDS.getOrElse(index) { R.id.nav_scan }
        if (nav.selectedItemId != id) nav.selectedItemId = id
    }

    private fun isShareIntent(i: Intent?): Boolean =
        i != null && i.action == Intent.ACTION_SEND && (i.type ?: "").startsWith("image/")

    @Suppress("DEPRECATION")
    private fun handleShare(i: Intent?) {
        if (!isShareIntent(i)) return
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
            i!!.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            i!!.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
        // Aynı paylaşım dönüşte tekrar işlenmesin
        i.action = Intent.ACTION_MAIN
        if (uri != null) ScanFlow.decodeImage(this, uri)
    }

    private fun tagFor(itemId: Int): String = when (itemId) {
        R.id.nav_create -> TAG_CREATE
        R.id.nav_history -> TAG_HISTORY
        else -> TAG_SCAN
    }

    private fun itemIdForTag(tag: String?): Int = when (tag) {
        TAG_CREATE -> R.id.nav_create
        TAG_HISTORY -> R.id.nav_history
        else -> R.id.nav_scan
    }

    private fun show(itemId: Int) {
        val tag = tagFor(itemId)
        Settings.setLastTab(this, TAB_IDS.indexOf(itemId).coerceAtLeast(0))
        val current = supportFragmentManager.findFragmentById(R.id.content)
        if (current != null && current.tag == tag) {
            updateChrome(itemId)
            return
        }
        val fragment: Fragment = when (itemId) {
            R.id.nav_create -> CreateFragment()
            R.id.nav_history -> HistoryFragment()
            else -> ScanFragment()
        }
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
            .replace(R.id.content, fragment, tag)
            .commit()
        updateChrome(itemId)
    }

    private fun updateChrome(itemId: Int) {
        toolbar.title = getString(
            when (itemId) {
                R.id.nav_create -> R.string.tab_create_title
                R.id.nav_history -> R.string.tab_history_title
                else -> R.string.tab_scan_title
            }
        )
    }

    private fun hideKeyboard() {
        val v = currentFocus ?: return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0)
        v.clearFocus()
    }

    /** Lifts the floating nav pill above the system navigation bar. */
    private fun setupFloatingInsets() {
        val navMargin = resources.getDimensionPixelSize(R.dimen.nav_margin)
        ViewCompat.setOnApplyWindowInsetsListener(navCard) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updateLayoutParams<FrameLayout.LayoutParams> {
                bottomMargin = navMargin + bars.bottom
                leftMargin = navMargin + bars.left
                rightMargin = navMargin + bars.right
            }
            // Klavye açıkken alttaki menü gizlensin, yazı alanını kapatmasın
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            v.visibility = if (imeVisible) View.GONE else View.VISIBLE
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(nav) { _, insets -> insets }
        requestInsetsWhenAttached(navCard)
    }
}
