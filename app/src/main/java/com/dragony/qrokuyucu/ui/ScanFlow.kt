package com.dragony.qrokuyucu.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import com.dragony.qrokuyucu.R
import com.dragony.qrokuyucu.data.HistoryEntry
import com.dragony.qrokuyucu.data.HistoryStore
import com.dragony.qrokuyucu.data.Settings
import com.dragony.qrokuyucu.qr.Decoded
import com.dragony.qrokuyucu.qr.QrCodec
import java.util.concurrent.Executors

/** Bir kod okunduktan sonra olanlar: titreşim/bip, geçmişe kayıt, isteğe bağlı kopyalama, sonuç ekranı. */
object ScanFlow {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Ana iş parçacığında çağırın. [source] HistoryEntry.SCAN ya da IMAGE. */
    fun handle(activity: Activity, decoded: Decoded, source: String) {
        feedback(activity)
        val entry = HistoryStore.add(activity, decoded.text, decoded.format, source)
        if (Settings.autoCopy(activity)) copySilently(activity, decoded.text)
        activity.startActivity(ResultActivity.intent(activity, entry, fresh = true))
    }

    /** Resimden (galeri / paylaşılan) okur; bulunamazsa kısa mesaj gösterir. [onDone] her durumda ana iş parçacığında. */
    fun decodeImage(activity: Activity, uri: Uri, onDone: (Boolean) -> Unit = {}) {
        io.execute {
            var openFailed = false
            val result: Decoded? = try {
                QrCodec.decodeUri(activity, uri)
            } catch (e: Exception) {
                openFailed = true
                null
            }
            main.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (result != null) {
                    handle(activity, result, HistoryEntry.IMAGE)
                    onDone(true)
                } else {
                    toast(activity, if (openFailed) R.string.q_image_error else R.string.q_not_found)
                    onDone(false)
                }
            }
        }
    }

    private fun toast(ctx: Context, res: Int) = Toast.makeText(ctx, res, Toast.LENGTH_SHORT).show()

    fun copySilently(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("QR", text))
    }

    fun feedback(ctx: Context) {
        if (Settings.haptics(ctx)) vibrate(ctx, 40)
        if (Settings.beep(ctx)) beep()
    }

    @Suppress("DEPRECATION")
    fun vibrate(ctx: Context, ms: Long) {
        try {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            v?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
        }
    }

    private fun beep() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            main.postDelayed({ tg.release() }, 300)
        } catch (e: Exception) {
        }
    }
}
