package es.iptv.reproductor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment

/** Una opción de Ajustes: título, explicación corta, icono y lo que hace. */
class OpcionAjuste(val titulo: String, val detalle: String, val icono: Int, val accion: () -> Unit)

/** Ajustes integrados en la pantalla principal (no en una ventana), agrupados en tarjetas de cristal. */
class AjustesFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val act = requireActivity() as InicioActivity
        val c = requireContext()
        val margen = resources.getDimensionPixelSize(R.dimen.margen)
        // Todo en un panel de cristal, igual que el menú lateral
        val caja = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.cristal_lateral)
            setPadding(c.dp(18), c.dp(18), c.dp(18), c.dp(14))
        }
        val exterior = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margen, c.dp(20), margen, c.dp(20))
            addView(caja)
        }
        caja.addView(TextView(c).apply {
            text = "Ajustes"
            androidx.core.widget.TextViewCompat.setTextAppearance(this, R.style.Titulo)
        })
        caja.addView(TextView(c).apply {
            text = act.nombreLista() + " · Versión 1." + BuildConfig.VERSION_CODE +
                (act.textoCaducidad()?.let { " · $it" } ?: "")
            setTextColor(androidx.core.content.ContextCompat.getColor(c, R.color.suave))
            textSize = 14f
            setPadding(0, c.dp(4), 0, 0)
        })
        var primera: View? = null
        act.opcionesAjustes().forEach { (seccion, opciones) ->
            caja.addView(TextView(c).apply {
                text = seccion
                setTextColor(androidx.core.content.ContextCompat.getColor(c, R.color.suave))
                textSize = 14f
                setPadding(c.dp(14), c.dp(22), 0, c.dp(8))
            })
            val tarjeta = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            opciones.forEach { o ->
                val fila = inflater.inflate(R.layout.item_ajuste, tarjeta, false)
                fila.findViewById<ImageView>(R.id.icono).setImageResource(o.icono)
                fila.findViewById<TextView>(R.id.titulo).text = o.titulo
                fila.findViewById<TextView>(R.id.detalle).text = o.detalle
                fila.setOnClickListener { o.accion() }
                tarjeta.addView(fila)
                if (primera == null) primera = fila
            }
            caja.addView(tarjeta)
        }
        // En la primera opción, "arriba" no hace nada (antes saltaba a otra sección del menú).
        primera?.let { f -> if (f.id == View.NO_ID) f.id = View.generateViewId(); f.nextFocusUpId = f.id }
        return ScrollView(c).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(exterior)
        }
    }
}
