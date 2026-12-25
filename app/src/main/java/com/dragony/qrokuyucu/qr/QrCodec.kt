package com.dragony.qrokuyucu.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.EnumMap

/** Okunan bir kod: ham metin ve biçim adı (ZXing BarcodeFormat.name, örn. "QR_CODE", "EAN_13"). */
data class Decoded(val text: String, val format: String)

/**
 * ZXing ile QR / barkod okuma ve oluşturma. Hepsi cihazda, internetsiz.
 * Okuma fonksiyonları ağır olabilir: ana iş parçacığında çağırmayın.
 */
object QrCodec {

    /** Okunabilen biçimler: QR, Data Matrix, Aztec, PDF417 ve yaygın 1B barkodlar. */
    val READ_FORMATS: List<BarcodeFormat> = listOf(
        BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417,
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
        BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93, BarcodeFormat.CODABAR,
        BarcodeFormat.ITF,
    )

    private fun hints(tryHarder: Boolean): Map<DecodeHintType, Any> {
        val h = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java)
        h[DecodeHintType.POSSIBLE_FORMATS] = READ_FORMATS
        h[DecodeHintType.CHARACTER_SET] = "UTF-8"
        if (tryHarder) h[DecodeHintType.TRY_HARDER] = true
        return h
    }

    /** Kameradan gelen bir karede (Y düzlemi) kod arar. Bulamazsa null. Her analiz iş parçacığı kendi okuyucusunu kullanır. */
    fun decodeLuminance(reader: MultiFormatReader, y: ByteArray, rowStride: Int, width: Int, height: Int, rotationDegrees: Int): Decoded? {
        var data = y
        var w = width
        var h = height
        var stride = rowStride
        // Önce olduğu gibi dene (1B barkodlar yatay); bulunamazsa 90° döndürüp dene
        val src = PlanarYUVLuminanceSource(data, stride, h, 0, 0, w, h, false)
        decodeSource(reader, src)?.let { return it }
        if (rotationDegrees == 90 || rotationDegrees == 270) {
            val rotated = rotate90(data, stride, w, h)
            data = rotated; val t = w; w = h; h = t; stride = w
            val src2 = PlanarYUVLuminanceSource(data, stride, h, 0, 0, w, h, false)
            decodeSource(reader, src2)?.let { return it }
        }
        return null
    }

    /** Hızlı okuyucu: kameranın her karesi için yeniden kullanılır. */
    fun newReader(): MultiFormatReader = MultiFormatReader().apply { setHints(hints(false)) }

    private fun decodeSource(reader: MultiFormatReader, src: LuminanceSource): Decoded? {
        val r = try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(src)))
        } catch (e: Exception) {
            try { reader.decodeWithState(BinaryBitmap(HybridBinarizer(src.invert()))) } catch (e2: Exception) { null }
        } finally {
            reader.reset()
        }
        return r?.let { Decoded(it.text ?: "", it.barcodeFormat.name) }?.takeIf { it.text.isNotEmpty() }
    }

    private fun rotate90(src: ByteArray, stride: Int, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val row = y * stride
            for (x in 0 until w) out[x * h + (h - 1 - y)] = src[row + x]
        }
        return out
    }

    /** Galeriden ya da paylaşılan resimden kod okur. Bulamazsa null. Resim açılamazsa istisna fırlatabilir. */
    fun decodeUri(ctx: Context, uri: Uri): Decoded? {
        val bmp = loadBitmap(ctx, uri, 2048) ?: return null
        return try { decodeBitmap(bmp) } finally { bmp.recycle() }
    }

    /** Bir resimde kod arar: farklı boyut, binarizer ve ters renklerle dener. */
    fun decodeBitmap(source: Bitmap): Decoded? {
        val reader = MultiFormatReader().apply { setHints(hints(true)) }
        val sizes = listOf(0, 1400, 900, 600)
        for (max in sizes) {
            val bmp = if (max == 0 || maxOf(source.width, source.height) <= max) {
                if (max != 0) continue else source
            } else scaled(source, max)
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            if (bmp !== source) bmp.recycle()
            val lum = RGBLuminanceSource(w, h, px)
            val tries = listOf<() -> Result>(
                { reader.decode(BinaryBitmap(HybridBinarizer(lum))) },
                { reader.decode(BinaryBitmap(GlobalHistogramBinarizer(lum))) },
                { reader.decode(BinaryBitmap(HybridBinarizer(lum.invert()))) },
            )
            for (t in tries) {
                try {
                    val r = t()
                    if (!r.text.isNullOrEmpty()) return Decoded(r.text, r.barcodeFormat.name)
                } catch (e: NotFoundException) {
                } catch (e: Exception) {
                } finally {
                    reader.reset()
                }
            }
        }
        return null
    }

    private fun scaled(b: Bitmap, max: Int): Bitmap {
        val s = max.toFloat() / maxOf(b.width, b.height)
        return Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
    }

    /** Uri'deki resmi en uzun kenarı [maxSide] olacak şekilde yükler (yazılımsal bitmap, piksel okunabilir). */
    fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(ctx.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val big = maxOf(info.size.width, info.size.height)
                if (big > maxSide) {
                    val s = maxSide.toFloat() / big
                    decoder.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    }

    // ---------------- Oluşturma ----------------

    /** Oluşturulabilen biçimler (Oluştur ekranında seçilir). */
    val WRITE_FORMATS: List<BarcodeFormat> = listOf(
        BarcodeFormat.QR_CODE, BarcodeFormat.CODE_128, BarcodeFormat.EAN_13, BarcodeFormat.DATA_MATRIX,
    )

    fun eccLevel(i: Int): ErrorCorrectionLevel = when (i) {
        0 -> ErrorCorrectionLevel.L
        2 -> ErrorCorrectionLevel.Q
        3 -> ErrorCorrectionLevel.H
        else -> ErrorCorrectionLevel.M
    }

    /**
     * [text]'i [format] biçiminde çizer. QR/DataMatrix kare, 1B barkodlar geniş (yükseklik genişliğin ~%40'ı).
     * Geçersiz içerikte (örn. EAN-13 için 13 rakam değil) IllegalArgumentException fırlatır.
     * [size] çıktı genişliği (px). [margin] sessiz bölge (modül).
     */
    fun encode(
        text: String,
        format: BarcodeFormat = BarcodeFormat.QR_CODE,
        size: Int = 1024,
        fg: Int = Color.BLACK,
        bg: Int = Color.WHITE,
        margin: Int = 2,
        ecc: Int = 1,
    ): Bitmap {
        require(text.isNotEmpty()) { "empty" }
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java)
        hints[EncodeHintType.MARGIN] = margin
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        if (format == BarcodeFormat.QR_CODE) hints[EncodeHintType.ERROR_CORRECTION] = eccLevel(ecc)
        val oneD = format != BarcodeFormat.QR_CODE && format != BarcodeFormat.DATA_MATRIX && format != BarcodeFormat.AZTEC
        val reqW = size
        val reqH = if (oneD) (size * 0.42f).toInt() else size
        val matrix = try {
            MultiFormatWriter().encode(text, format, if (oneD) reqW else 0, if (oneD) reqH else 0, hints)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException(e.message ?: "encode", e)
        }
        // Modülleri keskin büyüt (bulanık ölçekleme yok)
        val mw = matrix.width
        val mh = matrix.height
        val scale = if (oneD) 1 else maxOf(1, size / mw)
        val outW = mw * scale
        val outH = mh * scale
        val pixels = IntArray(outW * outH)
        for (y in 0 until outH) {
            val my = y / scale
            val off = y * outW
            for (x in 0 until outW) pixels[off + x] = if (matrix.get(x / scale, my)) fg else bg
        }
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    }
}
