package com.dragony.qrokuyucu.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Geçmişteki bir kayıt. [source] SCAN (kameradan), IMAGE (resimden) ya da CREATE (oluşturulan). */
data class HistoryEntry(
    val id: String,
    val raw: String,
    val format: String,
    val kind: QrKind,
    val source: String,
    val time: Long,
    val favorite: Boolean = false,
    /** Kullanıcının verdiği isim (boşsa içerikten başlık kullanılır). */
    val label: String = "",
) {
    fun content(): QrContent = QrParser.parse(raw, format)

    companion object {
        const val SCAN = "SCAN"
        const val IMAGE = "IMAGE"
        const val CREATE = "CREATE"
    }
}

/**
 * Geçmiş: filesDir/qr_history.json. Küçük veri, ana iş parçacığında okunur/yazılır.
 * En yeni en başta. En çok [MAX] kayıt (favoriler silinmez).
 */
object HistoryStore {

    fun interface Listener { fun onHistoryChanged() }

    private const val FILE = "qr_history.json"
    private const val MAX = 1000
    private var cache: MutableList<HistoryEntry>? = null
    private val listeners = mutableListOf<Listener>()
    private val main = Handler(Looper.getMainLooper())

    fun addListener(l: Listener) { if (!listeners.contains(l)) listeners += l }
    fun removeListener(l: Listener) { listeners -= l }
    private fun notifyChanged() = main.post { listeners.toList().forEach { it.onHistoryChanged() } }

    @Synchronized
    fun all(ctx: Context): List<HistoryEntry> = load(ctx).toList()

    @Synchronized
    fun get(ctx: Context, id: String): HistoryEntry? = load(ctx).firstOrNull { it.id == id }

    /**
     * Yeni kayıt ekler ve döndürür. Aynı içerik son 10 saniyede aynı kaynaktan eklendiyse onu öne alıp döndürür
     * (kamera aynı kodu tekrar tekrar görürse çift kayıt olmaz). Geçmiş ayarı kapalıysa kaydetmez ama
     * kimliği olan geçici bir kayıt döndürür (ResultActivity onu EXTRA_RAW ile açar).
     */
    @Synchronized
    fun add(ctx: Context, raw: String, format: String, source: String): HistoryEntry {
        val now = System.currentTimeMillis()
        val kind = QrParser.parse(raw, format).kind
        val list = load(ctx)
        val dup = list.firstOrNull { it.raw == raw && it.source == source && now - it.time < 10_000 }
        if (dup != null) return dup
        val e = HistoryEntry(UUID.randomUUID().toString(), raw, format, kind, source, now)
        if (!Settings.saveHistory(ctx)) return e
        list.add(0, e)
        while (list.size > MAX) {
            val i = list.indexOfLast { !it.favorite }
            if (i < 0) break
            list.removeAt(i)
        }
        save(ctx)
        return e
    }

    @Synchronized
    fun update(ctx: Context, entry: HistoryEntry) {
        val list = load(ctx)
        val i = list.indexOfFirst { it.id == entry.id }
        if (i >= 0) list[i] = entry else list.add(0, entry)
        save(ctx)
    }

    @Synchronized
    fun setFavorite(ctx: Context, id: String, fav: Boolean) {
        val list = load(ctx)
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        list[i] = list[i].copy(favorite = fav)
        save(ctx)
    }

    @Synchronized
    fun delete(ctx: Context, id: String): HistoryEntry? {
        val list = load(ctx)
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return null
        val e = list.removeAt(i)
        save(ctx)
        return e
    }

    /** Silineni geri koyar (geri al). */
    @Synchronized
    fun restore(ctx: Context, entry: HistoryEntry) {
        val list = load(ctx)
        if (list.any { it.id == entry.id }) return
        val i = list.indexOfFirst { it.time < entry.time }.let { if (it < 0) list.size else it }
        list.add(i, entry)
        save(ctx)
    }

    /** [keepFavorites] true ise yıldızlılar kalır. */
    @Synchronized
    fun clear(ctx: Context, keepFavorites: Boolean) {
        val list = load(ctx)
        if (keepFavorites) list.retainAll { it.favorite } else list.clear()
        save(ctx)
    }

    @Synchronized
    fun count(ctx: Context): Int = load(ctx).size

    /** CSV dışa aktarma metni (zaman, kaynak, biçim, tür, içerik). */
    @Synchronized
    fun toCsv(ctx: Context): String {
        val sb = StringBuilder("time,source,format,kind,favorite,label,content\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        for (e in load(ctx)) {
            sb.append(fmt.format(java.util.Date(e.time))).append(',').append(e.source).append(',').append(e.format).append(',')
                .append(e.kind.name).append(',').append(e.favorite).append(',').append(q(e.label)).append(',').append(q(e.raw)).append('\n')
        }
        return sb.toString()
    }

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE)

    private fun load(ctx: Context): MutableList<HistoryEntry> {
        cache?.let { return it }
        val out = mutableListOf<HistoryEntry>()
        try {
            val f = file(ctx)
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val kind = try { QrKind.valueOf(o.optString("kind", "TEXT")) } catch (e: Exception) { QrKind.TEXT }
                    out += HistoryEntry(
                        o.getString("id"), o.getString("raw"), o.optString("format", "QR_CODE"), kind,
                        o.optString("source", HistoryEntry.SCAN), o.optLong("time"), o.optBoolean("fav"), o.optString("label", ""),
                    )
                }
            }
        } catch (e: Exception) {
        }
        cache = out
        return out
    }

    private fun save(ctx: Context) {
        val arr = JSONArray()
        for (e in load(ctx)) {
            arr.put(JSONObject().apply {
                put("id", e.id); put("raw", e.raw); put("format", e.format); put("kind", e.kind.name)
                put("source", e.source); put("time", e.time); put("fav", e.favorite); put("label", e.label)
            })
        }
        try {
            val f = file(ctx)
            val tmp = File(f.parentFile, "$FILE.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(f)) { f.writeText(arr.toString()); tmp.delete() }
        } catch (e: Exception) {
        }
        notifyChanged()
    }
}
