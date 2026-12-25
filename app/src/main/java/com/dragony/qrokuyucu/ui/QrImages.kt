package com.dragony.qrokuyucu.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import com.dragony.qrokuyucu.R
import java.io.File
import java.io.FileOutputStream

/** Sharing and saving code images (result screen and create screen). */
object QrImages {

    /** Request code used when asking for storage access on Android 8–9. */
    const val STORAGE_REQUEST = 4711

    /** "Okul Wi-Fi'ı!" -> "Okul_Wi-Fi_" — safe for file names. */
    private fun safeName(name: String): String {
        val s = name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_', '.').take(60)
        return s.ifEmpty { "qr" }
    }

    /** Writes [bmp] as PNG to cache/shared/ and opens the share sheet. Shows a toast if that fails. */
    fun share(activity: Activity, bmp: Bitmap, name: String) {
        try {
            val dir = File(activity.cacheDir, "shared")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, safeName(name) + ".png")
            FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, null)
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(chooser)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.b_no_app, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(activity, R.string.rs_share_failed, Toast.LENGTH_SHORT).show()
        }
    }

    /** True on Android 8–9 while storage access has not been granted yet (saveToGallery will ask). */
    fun needsStoragePermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    /**
     * Saves [bmp] to Pictures/QR Okuyucu. Returns true on success. On Android 8–9 without storage
     * access it asks for it and returns false: the caller tells the user to allow it and try again.
     * Toasts are the caller's job.
     */
    fun saveToGallery(activity: Activity, bmp: Bitmap, name: String): Boolean {
        val fileName = safeName(name) + "_" + System.currentTimeMillis() + ".png"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveQ(activity, bmp, fileName)
            } else {
                if (needsStoragePermission(activity)) {
                    ActivityCompat.requestPermissions(
                        activity, arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), STORAGE_REQUEST,
                    )
                    false
                } else {
                    saveLegacy(activity, bmp, fileName)
                }
            }
        } catch (e: Exception) {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveQ(activity: Activity, bmp: Bitmap, fileName: String): Boolean {
        val resolver = activity.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/QR Okuyucu")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        val ok = try {
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                false
            } else {
                out.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        } catch (e: Exception) {
            false
        }
        if (!ok) {
            try {
                resolver.delete(uri, null, null)
            } catch (e: Exception) {
            }
            return false
        }
        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
        return true
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(activity: Activity, bmp: Bitmap, fileName: String): Boolean {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "QR Okuyucu")
        if (!dir.exists() && !dir.mkdirs()) return false
        val file = File(dir, fileName)
        val ok = FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!ok) return false
        MediaScannerConnection.scanFile(
            activity.applicationContext, arrayOf(file.absolutePath), arrayOf("image/png"), null,
        )
        return true
    }

    /**
     * The code on a [bg] canvas with ~8% padding all round and an optional one-line [caption]
     * (Inter, dark gray; light gray on dark backgrounds) centred under it.
     */
    fun renderPoster(ctx: Context, code: Bitmap, caption: String?, @ColorInt bg: Int): Bitmap {
        val side = maxOf(code.width, code.height)
        val pad = maxOf(16, (side * 0.08f).toInt())
        val width = code.width + pad * 2
        val text = caption?.trim()?.replace('\n', ' ').orEmpty()
        val textSize = maxOf(18f, width * 0.045f)
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ctx.inter(InterWeight.SEMIBOLD)
            this.textSize = textSize
            color = if (ColorUtils.calculateLuminance(bg or 0xFF000000.toInt()) < 0.45) 0xFFD1D1D6.toInt() else 0xFF3A3A3C.toInt()
            textAlign = Paint.Align.CENTER
        }
        // Caption block: a little gap under the code, one line of text, then the bottom padding.
        val captionHeight = if (text.isEmpty()) 0 else (pad * 0.6f + textSize * 1.4f).toInt()
        val height = code.height + pad * 2 + captionHeight
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(if (Color.alpha(bg) == 0) Color.WHITE else bg)
        // Sharp modules: no filtering when drawing the code
        val codePaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }
        canvas.drawBitmap(code, pad.toFloat(), pad.toFloat(), codePaint)
        if (text.isNotEmpty()) {
            val shown = TextUtils.ellipsize(text, textPaint, (width - pad * 2).toFloat(), TextUtils.TruncateAt.END).toString()
            val baseline = pad + code.height + pad * 0.6f + textSize
            canvas.drawText(shown, width / 2f, baseline, textPaint)
        }
        return out
    }
}
