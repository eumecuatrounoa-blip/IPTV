package es.iptv.reproductor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

/** Tarjetas horizontales de películas y series, como en Apple TV: imagen panorámica y título encima. */
class TarjetaAdapter(
    private val lista: Lista,
    private val sec: String,
    private val alPulsar: (Item) -> Unit,
) : RecyclerView.Adapter<TarjetaAdapter.VH>() {
    var items: List<Item> = emptyList()
        private set
    /** Solo en "Seguir viendo": parte vista de cada elemento (0 a 1). */
    var progreso: Map<String, Float> = emptyMap()
    var nombresGrupo: Map<String, String> = emptyMap()

    fun mostrar(l: List<Item>) {
        items = l
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val zona: View = v.findViewById(R.id.zona)
        val cartel: View = v.findViewById(R.id.cartel)
        val fondo: ImageView = v.findViewById(R.id.fondo)
        val titulo: TextView = v.findViewById(R.id.titulo)
        val datos: TextView = v.findViewById(R.id.datos)
        val progreso: ProgressBar = v.findViewById(R.id.progreso)
        var id = ""
    }

    /** La imagen se descarga ya con las esquinas redondeadas: así siguen redondas durante el zoom. */
    private fun redondeo(h: VH) = coil.transform.RoundedCornersTransformation(h.fondo.context.dp(12).toFloat())

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val h = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_tarjeta, parent, false))
        Ui.animarCartel(h.zona, h.cartel, 1.06f)
        return h
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val it = items[position]
        h.id = it.id
        val (titulo, anio) = Logos.tituloVod(it.nombre)
        h.titulo.text = titulo
        h.datos.text = listOfNotNull(
            if (it.nota > 0f) "★ " + String.format("%.1f", it.nota) else null,
            nombresGrupo[it.grupoId]?.let { g -> Logos.tituloVod(g).first },
            anio,
        ).joinToString("  ·  ")
        val visto = progreso[it.id]
        h.progreso.visibility = if (visto != null) View.VISIBLE else View.GONE
        h.progreso.progress = ((visto ?: 0f) * 1000).toInt()
        // Fondo panorámico si se conoce; mientras llega (o si no tiene), el cartel recortado.
        val fondo = Fondos.de(lista, sec, it.id) { url -> if (h.id == it.id && url.isNotEmpty()) h.fondo.load(url) { crossfade(true); transformations(redondeo(h)) } }
        val url = fondo?.takeIf { f -> f.isNotEmpty() } ?: it.logo
        if (url.startsWith("http")) h.fondo.load(url) { crossfade(true); transformations(redondeo(h)) } else h.fondo.setImageDrawable(null)
        h.zona.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) alPulsar(items[p])
        }
    }
}
