package com.dragony.qrokuyucu.data

import android.content.Context

/** Uygulama ayarları (tema ThemeManager'da, aynı "settings" dosyasında). */
object Settings {
    private const val PREFS = "settings"
    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** "" = telefonun dili, "tr", "en" */
    fun language(ctx: Context): String = p(ctx).getString("language", "") ?: ""
    fun setLanguage(ctx: Context, v: String) = p(ctx).edit().putString("language", v).apply()

    /** Kod okununca ve düğmelerde titreşim. */
    fun haptics(ctx: Context): Boolean = p(ctx).getBoolean("haptics", true)
    fun setHaptics(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("haptics", v).apply()

    /** Kod okununca kısa bip sesi. */
    fun beep(ctx: Context): Boolean = p(ctx).getBoolean("beep", false)
    fun setBeep(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("beep", v).apply()

    /** Okunan içeriği panoya otomatik kopyala. */
    fun autoCopy(ctx: Context): Boolean = p(ctx).getBoolean("auto_copy", false)
    fun setAutoCopy(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("auto_copy", v).apply()

    /** Okunan ve oluşturulan kodları geçmişe kaydet. */
    fun saveHistory(ctx: Context): Boolean = p(ctx).getBoolean("save_history", true)
    fun setSaveHistory(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("save_history", v).apply()

    /** Tara sekmesine gelince kamera kendiliğinden açılsın (izin daha önce verildiyse). */
    fun autoStartCamera(ctx: Context): Boolean = p(ctx).getBoolean("auto_camera", true)
    fun setAutoStartCamera(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("auto_camera", v).apply()

    /** Linkleri açmadan önce güvenlik ipuçlarını göster. */
    fun linkWarnings(ctx: Context): Boolean = p(ctx).getBoolean("link_warnings", true)
    fun setLinkWarnings(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("link_warnings", v).apply()

    /** Açılışta gösterilecek sekme: son kullanılan. 0 Tara, 1 Oluştur, 2 Geçmiş */
    fun lastTab(ctx: Context): Int = p(ctx).getInt("last_tab", 0)
    fun setLastTab(ctx: Context, v: Int) = p(ctx).edit().putInt("last_tab", v).apply()

    /** Oluşturulan QR'ın ön ve arka renkleri (ARGB). */
    fun qrForeground(ctx: Context): Int = p(ctx).getInt("qr_fg", 0xFF000000.toInt())
    fun setQrForeground(ctx: Context, v: Int) = p(ctx).edit().putInt("qr_fg", v).apply()
    fun qrBackground(ctx: Context): Int = p(ctx).getInt("qr_bg", 0xFFFFFFFF.toInt())
    fun setQrBackground(ctx: Context, v: Int) = p(ctx).edit().putInt("qr_bg", v).apply()

    /** Hata düzeltme: 0=L 1=M 2=Q 3=H */
    fun qrErrorLevel(ctx: Context): Int = p(ctx).getInt("qr_ecc", 1)
    fun setQrErrorLevel(ctx: Context, v: Int) = p(ctx).edit().putInt("qr_ecc", v).apply()
}
