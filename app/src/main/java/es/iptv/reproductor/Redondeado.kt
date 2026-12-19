package es.iptv.reproductor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * Recuadro con las esquinas redondeadas que recorta lo de dentro (la imagen del cartel) siempre, también
 * mientras crece con el foco. El borde de selección (foreground) se dibuja encima, sin recortar.
 */
class Redondeado @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : FrameLayout(c, a) {
    private val radio = 12f * resources.displayMetrics.density
    private val forma = Path()

    init { setWillNotDraw(false) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        forma.reset()
        forma.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radio, radio, Path.Direction.CW)
    }

    override fun dispatchDraw(canvas: Canvas) {
        val n = canvas.save()
        canvas.clipPath(forma)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(n)
    }
}
