package com.dragony.qrokuyucu.ui

import android.content.Context
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.QrKind

/** Her içerik türünün ikonu, iOS tarzı kutu rengi ve adı. */
object Kinds {

    @DrawableRes
    fun icon(k: QrKind): Int = when (k) {
        QrKind.TEXT -> R.drawable.ic_k_text
        QrKind.URL -> R.drawable.ic_k_url
        QrKind.WIFI -> R.drawable.ic_k_wifi
        QrKind.CONTACT -> R.drawable.ic_k_contact
        QrKind.PHONE -> R.drawable.ic_k_phone
        QrKind.EMAIL -> R.drawable.ic_k_email
        QrKind.SMS -> R.drawable.ic_k_sms
        QrKind.GEO -> R.drawable.ic_k_geo
        QrKind.EVENT -> R.drawable.ic_k_event
        QrKind.PRODUCT -> R.drawable.ic_k_product
        QrKind.BARCODE -> R.drawable.ic_k_barcode
    }

    @ColorInt
    fun color(k: QrKind): Int = when (k) {
        QrKind.TEXT -> 0xFF8E8E93.toInt()
        QrKind.URL -> 0xFF0A84FF.toInt()
        QrKind.WIFI -> 0xFF30B0C7.toInt()
        QrKind.CONTACT -> 0xFFFF9500.toInt()
        QrKind.PHONE -> 0xFF30B158.toInt()
        QrKind.EMAIL -> 0xFF5856D6.toInt()
        QrKind.SMS -> 0xFF34C759.toInt()
        QrKind.GEO -> 0xFFFF3B30.toInt()
        QrKind.EVENT -> 0xFFFF2D55.toInt()
        QrKind.PRODUCT -> 0xFFAF52DE.toInt()
        QrKind.BARCODE -> 0xFF636366.toInt()
    }

    @StringRes
    fun label(k: QrKind): Int = when (k) {
        QrKind.TEXT -> R.string.qk_text
        QrKind.URL -> R.string.qk_url
        QrKind.WIFI -> R.string.qk_wifi
        QrKind.CONTACT -> R.string.qk_contact
        QrKind.PHONE -> R.string.qk_phone
        QrKind.EMAIL -> R.string.qk_email
        QrKind.SMS -> R.string.qk_sms
        QrKind.GEO -> R.string.qk_geo
        QrKind.EVENT -> R.string.qk_event
        QrKind.PRODUCT -> R.string.qk_product
        QrKind.BARCODE -> R.string.qk_barcode
    }

    /** Alan anahtarının ekranda görünen adı (QrField.key). */
    fun fieldLabel(ctx: Context, key: String): String = ctx.getString(
        when (key) {
            "url" -> R.string.qf_url
            "ssid" -> R.string.qf_ssid
            "security" -> R.string.qf_security
            "password" -> R.string.qf_password
            "hidden" -> R.string.qf_hidden
            "name" -> R.string.qf_name
            "phone" -> R.string.qf_phone
            "email" -> R.string.qf_email
            "org" -> R.string.qf_org
            "job" -> R.string.qf_job
            "address" -> R.string.qf_address
            "note" -> R.string.qf_note
            "message" -> R.string.qf_message
            "subject" -> R.string.qf_subject
            "lat" -> R.string.qf_lat
            "lng" -> R.string.qf_lng
            "place" -> R.string.qf_place
            "summary" -> R.string.qf_summary
            "start" -> R.string.qf_start
            "end" -> R.string.qf_end
            "code" -> R.string.qf_code
            else -> R.string.qf_text
        }
    )

    /** "QR_CODE" -> "QR Code", "EAN_13" -> "EAN-13" */
    fun formatName(format: String): String = when (format) {
        "QR_CODE" -> "QR"
        "DATA_MATRIX" -> "Data Matrix"
        "AZTEC" -> "Aztec"
        "PDF_417" -> "PDF417"
        "CODE_128" -> "Code 128"
        "CODE_39" -> "Code 39"
        "CODE_93" -> "Code 93"
        "CODABAR" -> "Codabar"
        else -> format.replace('_', '-')
    }
}
