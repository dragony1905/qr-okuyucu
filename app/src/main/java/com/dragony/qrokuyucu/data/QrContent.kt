package com.dragony.qrokuyucu.data

import android.net.Uri
import java.util.Locale

/** Okunan / oluşturulan içeriğin türü. */
enum class QrKind { TEXT, URL, WIFI, CONTACT, PHONE, EMAIL, SMS, GEO, EVENT, PRODUCT, BARCODE }

/** Bir alan: anahtar (strings'te qk_field_<key> etiketi) ve değer. */
data class QrField(val key: String, val value: String)

/**
 * Ham metnin ayrıştırılmış hali. [fields] sonuç ekranında satır satır gösterilir.
 * [title] listede/sonuçta ana satır (ör. linkin alanı, Wi-Fi adı, kişi adı).
 */
data class QrContent(
    val kind: QrKind,
    val raw: String,
    val format: String,
    val title: String,
    val fields: List<QrField>,
) {
    fun field(key: String): String? = fields.firstOrNull { it.key == key }?.value
}

object QrParser {

    private val ONE_D = setOf("EAN_13", "EAN_8", "UPC_A", "UPC_E", "CODE_128", "CODE_39", "CODE_93", "CODABAR", "ITF")
    private val PRODUCT = setOf("EAN_13", "EAN_8", "UPC_A", "UPC_E")

    fun parse(raw: String, format: String = "QR_CODE"): QrContent {
        val t = raw.trim()
        val upper = t.uppercase(Locale.ROOT)
        if (format in PRODUCT && t.all { it.isDigit() }) {
            return QrContent(QrKind.PRODUCT, raw, format, t, listOf(QrField("code", t)))
        }
        return when {
            upper.startsWith("WIFI:") -> wifi(raw, format, t)
            upper.startsWith("BEGIN:VCARD") -> vcard(raw, format, t)
            upper.startsWith("MECARD:") -> mecard(raw, format, t)
            upper.startsWith("BEGIN:VEVENT") || upper.startsWith("BEGIN:VCALENDAR") -> event(raw, format, t)
            upper.startsWith("TEL:") -> phone(raw, format, t.substring(4))
            upper.startsWith("SMSTO:") || upper.startsWith("SMS:") -> sms(raw, format, t)
            upper.startsWith("MAILTO:") -> mailto(raw, format, t)
            upper.startsWith("MATMSG:") -> matmsg(raw, format, t)
            upper.startsWith("GEO:") -> geo(raw, format, t)
            isUrl(t) -> url(raw, format, t)
            isEmail(t) -> QrContent(QrKind.EMAIL, raw, format, t, listOf(QrField("email", t)))
            isPhone(t) && format == "QR_CODE" -> phone(raw, format, t)
            format in ONE_D -> QrContent(QrKind.BARCODE, raw, format, t, listOf(QrField("code", t)))
            else -> QrContent(QrKind.TEXT, raw, format, firstLine(t), listOf(QrField("text", t)))
        }
    }

    private fun firstLine(t: String): String {
        val l = t.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: t
        return if (l.length > 80) l.take(80) + "…" else l
    }

    // ---------- URL ----------

    private val URL_RE = Regex("^(https?://|www\\.)[^\\s]+$", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN_RE = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,24}(/[^\\s]*)?$", RegexOption.IGNORE_CASE)

    fun isUrl(t: String): Boolean = !t.contains('\n') && (URL_RE.matches(t) || (BARE_DOMAIN_RE.matches(t) && !t.contains('@')))

    /** Açılacak tam adres: şemasız olanlara https:// ekler. */
    fun normalizeUrl(t: String): String {
        val s = t.trim()
        return if (s.startsWith("http://", true) || s.startsWith("https://", true)) s else "https://$s"
    }

    private fun url(raw: String, format: String, t: String): QrContent {
        val full = normalizeUrl(t)
        val host = try { Uri.parse(full).host ?: t } catch (e: Exception) { t }
        return QrContent(QrKind.URL, raw, format, host.removePrefix("www."), listOf(QrField("url", full)))
    }

    // ---------- Wi-Fi: WIFI:T:WPA;S:ad;P:şifre;H:true;; ----------

    private fun wifi(raw: String, format: String, t: String): QrContent {
        val m = keyValues(t.substring(5))
        val ssid = m["S"] ?: ""
        val type = (m["T"] ?: "").uppercase(Locale.ROOT).ifEmpty { if ((m["P"] ?: "").isEmpty()) "nopass" else "WPA" }
        val fields = mutableListOf(QrField("ssid", ssid))
        fields += QrField("security", if (type.equals("nopass", true) || type.isEmpty()) "-" else type)
        m["P"]?.takeIf { it.isNotEmpty() }?.let { fields += QrField("password", it) }
        if (m["H"].equals("true", true)) fields += QrField("hidden", "true")
        return QrContent(QrKind.WIFI, raw, format, ssid.ifEmpty { "Wi-Fi" }, fields)
    }

    /** "K:değer;K2:değer;" ayrıştırır; \; \: \\ \, kaçışlarını çözer. */
    private fun keyValues(body: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val parts = splitEscaped(body, ';')
        for (p in parts) {
            val i = indexOfUnescaped(p, ':')
            if (i <= 0) continue
            val k = p.substring(0, i).uppercase(Locale.ROOT)
            if (!out.containsKey(k)) out[k] = unescape(p.substring(i + 1))
        }
        return out
    }

    private fun splitEscaped(s: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) { sb.append(c).append(s[i + 1]); i += 2; continue }
            if (c == sep) { out += sb.toString(); sb.setLength(0) } else sb.append(c)
            i++
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    private fun indexOfUnescaped(s: String, ch: Char): Int {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\') { i += 2; continue }
            if (s[i] == ch) return i
            i++
        }
        return -1
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) { sb.append(s[i + 1]); i += 2; continue }
            sb.append(c); i++
        }
        return sb.toString()
    }

    // ---------- Kişi ----------

    private fun vcard(raw: String, format: String, t: String): QrContent {
        val lines = unfold(t)
        var name = ""
        val fields = mutableListOf<QrField>()
        for (line in lines) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            val keyPart = line.substring(0, i)
            val key = keyPart.substringBefore(';').uppercase(Locale.ROOT).substringAfter('.')
            val value = vUnescape(line.substring(i + 1)).trim()
            if (value.isEmpty()) continue
            when (key) {
                "FN" -> name = value
                "N" -> if (name.isEmpty()) name = value.split(';').filter { it.isNotBlank() }.let { p ->
                    (p.drop(1).take(1) + p.take(1)).joinToString(" ")
                }
                "TEL" -> fields += QrField("phone", value)
                "EMAIL" -> fields += QrField("email", value)
                "ORG" -> fields += QrField("org", value.replace(';', ' ').trim())
                "TITLE" -> fields += QrField("job", value)
                "ADR" -> fields += QrField("address", value.split(';').filter { it.isNotBlank() }.joinToString(", "))
                "URL" -> fields += QrField("url", value)
                "NOTE" -> fields += QrField("note", value)
            }
        }
        if (name.isNotEmpty()) fields.add(0, QrField("name", name))
        return QrContent(QrKind.CONTACT, raw, format, name.ifEmpty { fields.firstOrNull()?.value ?: "" }, fields)
    }

    private fun unfold(t: String): List<String> {
        val out = mutableListOf<String>()
        for (l in t.replace("\r\n", "\n").split('\n')) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && out.isNotEmpty()) out[out.size - 1] = out.last() + l.substring(1)
            else out += l
        }
        return out
    }

    private fun vUnescape(s: String): String = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    private fun mecard(raw: String, format: String, t: String): QrContent {
        val parts = splitEscaped(t.substring(7), ';')
        var name = ""
        val fields = mutableListOf<QrField>()
        for (p in parts) {
            val i = indexOfUnescaped(p, ':')
            if (i <= 0) continue
            val k = p.substring(0, i).uppercase(Locale.ROOT)
            val v = unescape(p.substring(i + 1)).trim()
            if (v.isEmpty()) continue
            when (k) {
                "N" -> name = v.split(',').filter { it.isNotBlank() }.reversed().joinToString(" ").ifEmpty { v }
                "TEL" -> fields += QrField("phone", v)
                "EMAIL" -> fields += QrField("email", v)
                "ORG" -> fields += QrField("org", v)
                "ADR" -> fields += QrField("address", v)
                "URL" -> fields += QrField("url", v)
                "NOTE" -> fields += QrField("note", v)
            }
        }
        if (name.isNotEmpty()) fields.add(0, QrField("name", name))
        return QrContent(QrKind.CONTACT, raw, format, name.ifEmpty { fields.firstOrNull()?.value ?: "" }, fields)
    }

    // ---------- Telefon / SMS / E-posta ----------

    private val PHONE_RE = Regex("^\\+?[0-9 ()-]{6,20}$")
    private fun isPhone(t: String) = PHONE_RE.matches(t) && t.count { it.isDigit() } >= 6

    private val EMAIL_RE = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private fun isEmail(t: String) = EMAIL_RE.matches(t)

    private fun phone(raw: String, format: String, number: String): QrContent {
        val n = number.trim()
        return QrContent(QrKind.PHONE, raw, format, n, listOf(QrField("phone", n)))
    }

    private fun sms(raw: String, format: String, t: String): QrContent {
        val body = t.substringAfter(':')
        val number: String
        var message = ""
        if (t.uppercase(Locale.ROOT).startsWith("SMSTO:")) {
            number = body.substringBefore(':')
            if (body.contains(':')) message = body.substringAfter(':')
        } else {
            // sms:+90...?body=merhaba  ya da  sms:+90...:merhaba
            val q = body.indexOf('?')
            if (q >= 0) {
                number = body.substring(0, q)
                message = Uri.decode(body.substring(q + 1).split('&').firstOrNull { it.startsWith("body=", true) }?.substring(5) ?: "")
            } else {
                number = body.substringBefore(':')
                if (body.contains(':')) message = body.substringAfter(':')
            }
        }
        val fields = mutableListOf(QrField("phone", number.trim()))
        if (message.isNotEmpty()) fields += QrField("message", message)
        return QrContent(QrKind.SMS, raw, format, number.trim(), fields)
    }

    private fun mailto(raw: String, format: String, t: String): QrContent {
        val body = t.substring(7)
        val addr = Uri.decode(body.substringBefore('?'))
        val fields = mutableListOf(QrField("email", addr))
        if (body.contains('?')) {
            for (p in body.substringAfter('?').split('&')) {
                val k = p.substringBefore('=').lowercase(Locale.ROOT)
                val v = Uri.decode(p.substringAfter('=', ""))
                if (v.isEmpty()) continue
                if (k == "subject") fields += QrField("subject", v)
                if (k == "body") fields += QrField("message", v)
            }
        }
        return QrContent(QrKind.EMAIL, raw, format, addr, fields)
    }

    private fun matmsg(raw: String, format: String, t: String): QrContent {
        val m = keyValues(t.substring(7))
        val addr = m["TO"] ?: ""
        val fields = mutableListOf(QrField("email", addr))
        m["SUB"]?.takeIf { it.isNotEmpty() }?.let { fields += QrField("subject", it) }
        m["BODY"]?.takeIf { it.isNotEmpty() }?.let { fields += QrField("message", it) }
        return QrContent(QrKind.EMAIL, raw, format, addr, fields)
    }

    // ---------- Konum: geo:41.0,29.0?q=... ----------

    private fun geo(raw: String, format: String, t: String): QrContent {
        val body = t.substring(4)
        val coords = body.substringBefore('?').split(',')
        val lat = coords.getOrNull(0)?.trim() ?: ""
        val lng = coords.getOrNull(1)?.trim()?.substringBefore(';') ?: ""
        val fields = mutableListOf(QrField("lat", lat), QrField("lng", lng))
        val q = body.substringAfter('?', "").split('&').firstOrNull { it.startsWith("q=") }?.substring(2)
        if (!q.isNullOrEmpty()) fields += QrField("place", Uri.decode(q))
        return QrContent(QrKind.GEO, raw, format, "$lat, $lng", fields)
    }

    // ---------- Etkinlik ----------

    private fun event(raw: String, format: String, t: String): QrContent {
        val lines = unfold(t)
        var summary = ""
        val fields = mutableListOf<QrField>()
        for (line in lines) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            val key = line.substring(0, i).substringBefore(';').uppercase(Locale.ROOT)
            val v = vUnescape(line.substring(i + 1)).trim()
            if (v.isEmpty()) continue
            when (key) {
                "SUMMARY" -> summary = v
                "DTSTART" -> fields += QrField("start", v)
                "DTEND" -> fields += QrField("end", v)
                "LOCATION" -> fields += QrField("place", v)
                "DESCRIPTION" -> fields += QrField("note", v)
            }
        }
        if (summary.isNotEmpty()) fields.add(0, QrField("summary", summary))
        return QrContent(QrKind.EVENT, raw, format, summary.ifEmpty { "Event" }, fields)
    }

    /** "20261225T183000" ya da "20261225T183000Z" ya da "20261225" -> epoch ms; çözülemezse null. */
    fun parseICalTime(v: String): Long? {
        return try {
            val s = v.trim()
            val utc = s.endsWith("Z")
            val d = s.removeSuffix("Z")
            val y = d.substring(0, 4).toInt(); val mo = d.substring(4, 6).toInt(); val da = d.substring(6, 8).toInt()
            var h = 0; var mi = 0; var se = 0
            if (d.length >= 13 && d[8] == 'T') {
                h = d.substring(9, 11).toInt(); mi = d.substring(11, 13).toInt()
                if (d.length >= 15) se = d.substring(13, 15).toInt()
            }
            val ldt = java.time.LocalDateTime.of(y, mo, da, h, mi, se)
            val zone = if (utc) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault()
            ldt.atZone(zone).toInstant().toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }
}

/** Oluştur ekranı için içerik metni üreticileri (standart biçimler). */
object QrPayload {

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"")

    /** [security]: "WPA", "WEP" ya da "nopass". */
    fun wifi(ssid: String, password: String, security: String, hidden: Boolean): String {
        val sb = StringBuilder("WIFI:")
        sb.append("T:").append(if (security == "nopass") "nopass" else security).append(';')
        sb.append("S:").append(esc(ssid)).append(';')
        if (security != "nopass" && password.isNotEmpty()) sb.append("P:").append(esc(password)).append(';')
        if (hidden) sb.append("H:true;")
        sb.append(';')
        return sb.toString()
    }

    private fun vEsc(s: String) = s.replace("\\", "\\\\").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;")

    fun contact(name: String, phone: String, email: String, org: String, job: String, address: String, url: String, note: String): String {
        val sb = StringBuilder("BEGIN:VCARD\nVERSION:3.0\n")
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val last = if (parts.size > 1) parts.last() else ""
        val first = if (parts.size > 1) parts.dropLast(1).joinToString(" ") else parts.firstOrNull() ?: ""
        sb.append("N:").append(vEsc(last)).append(';').append(vEsc(first)).append(";;;\n")
        sb.append("FN:").append(vEsc(name.trim())).append('\n')
        if (org.isNotBlank()) sb.append("ORG:").append(vEsc(org.trim())).append('\n')
        if (job.isNotBlank()) sb.append("TITLE:").append(vEsc(job.trim())).append('\n')
        if (phone.isNotBlank()) sb.append("TEL;TYPE=CELL:").append(phone.trim()).append('\n')
        if (email.isNotBlank()) sb.append("EMAIL:").append(email.trim()).append('\n')
        if (address.isNotBlank()) sb.append("ADR:;;").append(vEsc(address.trim())).append(";;;;\n")
        if (url.isNotBlank()) sb.append("URL:").append(url.trim()).append('\n')
        if (note.isNotBlank()) sb.append("NOTE:").append(vEsc(note.trim())).append('\n')
        sb.append("END:VCARD")
        return sb.toString()
    }

    fun phone(number: String) = "tel:" + number.trim().replace(" ", "")

    fun sms(number: String, message: String) = "SMSTO:" + number.trim().replace(" ", "") + ":" + message

    fun email(to: String, subject: String, body: String): String {
        val q = mutableListOf<String>()
        if (subject.isNotEmpty()) q += "subject=" + Uri.encode(subject)
        if (body.isNotEmpty()) q += "body=" + Uri.encode(body)
        return "mailto:" + to.trim() + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }

    fun url(u: String): String = QrParser.normalizeUrl(u)

    fun geo(lat: String, lng: String) = "geo:" + lat.trim().replace(',', '.') + "," + lng.trim().replace(',', '.')
}
