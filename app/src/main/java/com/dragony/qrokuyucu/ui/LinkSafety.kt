package com.dragony.qrokuyucu.ui

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import com.dragony.qrokuyucu.R
import java.util.Locale

/**
 * Offline, rule-based hints about a link before it is opened. Nothing is fetched: the link is
 * only looked at. A link without warnings is not proven safe, it just has none of these signs.
 */
object LinkSafety {

    enum class Severity { INFO, CAUTION, DANGER }

    /** One hint. [arg] fills the %s in [text] when the string has one. */
    class Warning(@StringRes val text: Int, val severity: Severity, val arg: String? = null) {
        fun message(ctx: Context): String = if (arg == null) ctx.getString(text) else ctx.getString(text, arg)
    }

    private val SHORTENERS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "buff.ly", "cutt.ly",
        "rb.gy", "shorturl.at", "t.ly", "tiny.cc",
    )

    private val SUSPICIOUS_TLDS = setOf("zip", "mov", "xyz", "top", "click", "country", "gq", "tk", "ml", "cf", "ga")

    private val DOWNLOAD_EXT = listOf(".apk", ".exe", ".bat", ".scr", ".msi", ".dmg")

    /** Second-level labels that are part of a country's public suffix (example.com.tr, example.co.uk). */
    private val SECOND_LEVEL = setOf(
        "com", "co", "org", "net", "gov", "edu", "ac", "gen", "k12", "bel", "tv", "web", "av", "dr",
        "pol", "bbs", "biz", "info", "name", "tel", "tsk", "nom", "ne", "or", "go", "mil",
    )

    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun check(url: String): List<Warning> {
        val out = mutableListOf<Warning>()
        val u = try {
            Uri.parse(url.trim())
        } catch (e: Exception) {
            return out
        }
        val scheme = (u.scheme ?: "").lowercase(Locale.ROOT)
        val host = hostOf(url)
        val lowerHost = host.lowercase(Locale.ROOT)

        if (scheme == "http") out += Warning(R.string.rs_w_http, Severity.CAUTION)

        if (authority(url).contains('@')) {
            out += Warning(R.string.rs_w_userinfo, Severity.DANGER, registrableHost(host).ifEmpty { host })
        }

        val isIp = isIpAddress(lowerHost)
        if (isIp) out += Warning(R.string.rs_w_ip, Severity.CAUTION)

        if (!isIp && lowerHost.isNotEmpty()) {
            val labels = lowerHost.split('.').filter { it.isNotEmpty() }
            val nonAscii = lowerHost.any { it.code > 127 }
            if (nonAscii || labels.any { it.startsWith("xn--") }) {
                out += Warning(R.string.rs_w_punycode, Severity.DANGER)
            }
            if (labels.size > 4 || lowerHost.length > 60) {
                out += Warning(R.string.rs_w_subdomains, Severity.CAUTION, registrableHost(host))
            }
            val bare = lowerHost.removePrefix("www.")
            if (bare in SHORTENERS) out += Warning(R.string.rs_w_shortener, Severity.INFO, bare)
            val tld = labels.lastOrNull() ?: ""
            if (tld in SUSPICIOUS_TLDS) out += Warning(R.string.rs_w_tld, Severity.CAUTION, tld)
        }

        val port = u.port
        if (port != -1 && port != 80 && port != 443) out += Warning(R.string.rs_w_port, Severity.CAUTION, port.toString())

        val path = (u.path ?: "").lowercase(Locale.ROOT)
        DOWNLOAD_EXT.firstOrNull { path.endsWith(it) }?.let {
            out += Warning(R.string.rs_w_download, Severity.DANGER, it.removePrefix("."))
        }
        return out
    }

    /** True for an https link with a host (used for the positive "encrypted" note). */
    fun isHttps(url: String): Boolean = url.trim().startsWith("https://", ignoreCase = true)

    /** The part between "://" and the first '/', '?' or '#'. */
    fun authority(url: String): String {
        val s = url.trim()
        val start = s.indexOf("://").let { if (it < 0) 0 else it + 3 }
        var end = s.length
        for (c in charArrayOf('/', '?', '#')) {
            val i = s.indexOf(c, start)
            if (i in start until end) end = i
        }
        return s.substring(start, end)
    }

    /** Host without user info and port ("user@a.b.com:8080" -> "a.b.com"). */
    fun hostOf(url: String): String {
        var a = authority(url)
        val at = a.lastIndexOf('@')
        if (at >= 0) a = a.substring(at + 1)
        if (a.startsWith("[")) {
            val close = a.indexOf(']')
            return if (close > 0) a.substring(0, close + 1) else a
        }
        val colon = a.lastIndexOf(':')
        if (colon >= 0) a = a.substring(0, colon)
        return a.trimEnd('.')
    }

    fun isIpAddress(host: String): Boolean = IPV4.matches(host) || host.startsWith("[") || host.count { it == ':' } >= 2

    /**
     * The domain a person would recognise ("login.secure.example.com.tr" -> "example.com.tr").
     * A small heuristic, not the full public suffix list.
     */
    fun registrableHost(host: String): String {
        val h = host.trimEnd('.')
        if (h.isEmpty() || isIpAddress(h.lowercase(Locale.ROOT))) return h
        val labels = h.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 2) return labels.joinToString(".")
        val tld = labels[labels.size - 1]
        val second = labels[labels.size - 2].lowercase(Locale.ROOT)
        val take = if (tld.length == 2 && second in SECOND_LEVEL) 3 else 2
        return labels.takeLast(take).joinToString(".")
    }

    private val TEXT_URL = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>\"']+")

    /** Links written inside a plain text, normalised to full addresses, without duplicates. */
    fun findUrls(text: String): List<String> {
        val out = LinkedHashSet<String>()
        for (m in TEXT_URL.findAll(text)) {
            val v = m.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '»', '”')
            if (v.length < 6) continue
            val full = if (v.startsWith("http://", true) || v.startsWith("https://", true)) v else "https://$v"
            out += full
            if (out.size >= 20) break
        }
        return out.toList()
    }
}
