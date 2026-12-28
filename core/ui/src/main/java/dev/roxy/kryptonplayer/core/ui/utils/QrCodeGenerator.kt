package dev.roxy.kryptonplayer.core.ui.utils

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

class QrMatrix(
    val size: Int,
    private val modules: BooleanArray,
) {
    fun get(x: Int, y: Int): Boolean {
        if (x !in 0 until size || y !in 0 until size) return false
        return modules[y * size + x]
    }
}

object QrCodeGenerator {
    fun generate(text: String, size: Int): Bitmap {
        val writer = QRCodeWriter()
        val bitMatrix = writer.encode(text, BarcodeFormat.QR_CODE, size, size)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (x in 0 until width) {
            for (y in 0 until height) {
                bitmap.setPixel(x, y, if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    /**
     * Encodes [text] into a raw square boolean module matrix using high error correction
     * ([ErrorCorrectionLevel.H] by default) so a centered brand badge remains reliably scannable.
     */
    fun encodeMatrix(
        text: String,
        errorCorrectionLevel: ErrorCorrectionLevel = ErrorCorrectionLevel.H,
    ): QrMatrix? {
        if (text.isBlank()) return null
        return runCatching {
            val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
            val qrCode = Encoder.encode(text, errorCorrectionLevel, hints)
            val byteMatrix = qrCode.matrix ?: return@runCatching null
            val width = byteMatrix.width
            val height = byteMatrix.height
            if (width <= 0 || width != height) return@runCatching null
            val modules = BooleanArray(width * height) { index ->
                val x = index % width
                val y = index / width
                byteMatrix.get(x, y).toInt() != 0
            }
            QrMatrix(size = width, modules = modules)
        }.getOrNull()
    }
}
