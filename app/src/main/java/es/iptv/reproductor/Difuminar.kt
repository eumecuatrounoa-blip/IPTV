package es.iptv.reproductor

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation

/** Versión desenfocada de una imagen (se reduce mucho y se vuelve a ampliar suavizada), para fondos. */
class Difuminar(private val factor: Int = 14) : Transformation {
    override val cacheKey = "difuminar-$factor"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val pequena = Bitmap.createScaledBitmap(input, maxOf(1, input.width / factor), maxOf(1, input.height / factor), true)
        val grande = Bitmap.createScaledBitmap(pequena, input.width, input.height, true)
        if (pequena !== input && pequena !== grande) pequena.recycle()
        return grande
    }
}
