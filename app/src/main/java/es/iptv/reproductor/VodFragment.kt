package es.iptv.reproductor

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load

/**
 * Películas o series al estilo de las plataformas de streaming: un destacado arriba (la mejor valorada)
 * y debajo filas de carátulas que se recorren en horizontal: "Mejor valoradas" y una fila por grupo.
 */
class VodFragment : Fragment() {

    companion object {
        fun nuevo(sec: String) = VodFragment().apply { arguments = Bundle().apply { putString("sec", sec) } }
    }

    private lateinit var sec: String
    private lateinit var estantes: EstanteAdapter
    private lateinit var vacio: TextView
    private var visto = -1
    private var vistoHistorial = -1

    private val ini get() = requireActivity() as InicioActivity

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View =
        inflater.inflate(R.layout.fragment_vod, container, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        val a = ini
        sec = arguments?.getString("sec") ?: "pelis"
        v.findViewById<TextView>(R.id.titulo).text = Secciones.titulo(sec)
        vacio = v.findViewById(R.id.vacio)
        estantes = EstanteAdapter(a, sec) { item, seguir -> abrir(item, seguir) }
        v.findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = estantes
            itemAnimator = null
            clipChildren = false
            setItemViewCacheSize(6)
        }
        Carga.asegurar(a, a.lista, sec) { if (isAdded) pintar() }
    }

    override fun onResume() {
        super.onResume()
        if (::sec.isInitialized && Datos.tiene(ini.lista.id, sec) && (visto != Almacen.version || vistoHistorial != Historial.version)) pintar()
    }

    private fun pintar() {
        val a = ini
        visto = Almacen.version
        vistoHistorial = Historial.version
        val todos = Datos.visibles(a, a.lista.id, sec)          // ya vienen de mejor a peor nota
        val filas = mutableListOf<Estante>()
        // "Seguir viendo": lo que se dejó a medias, lo más reciente primero.
        val hist = Historial.todos(a, a.lista.id).filter { it.sec == sec }
        if (hist.isNotEmpty()) {
            val porId = Datos.items(sec).associateBy { it.id }
            val itemsHist = hist.map { v -> porId[v.id] ?: Item(v.id, v.nombre, "", logo = v.logo) }
            val prog = hist.associate { v -> v.id to if (v.dur > 0) v.progreso else 0.02f }
            filas.add(Estante("Seguir viendo", itemsHist, prog, seguir = true))
        }
        val mejores = todos.filter { it.nota > 0f }.take(40)
        if (mejores.size >= 5) filas.add(Estante("Mejor valoradas", mejores))
        val porGrupo = todos.groupBy { it.grupoId }
        Datos.gruposVisibles(a, a.lista.id, sec).forEach { g ->
            val items = porGrupo[g.id]
            if (!items.isNullOrEmpty()) filas.add(Estante(g.nombre, items))
        }
        val destacado = todos.firstOrNull { it.logo.isNotBlank() } ?: todos.firstOrNull()
        estantes.mostrar(destacado, filas, Datos.grupos(sec).associate { it.id to it.nombre })
        vacio.visibility = if (todos.isEmpty()) View.VISIBLE else View.GONE
    }

    /** seguir: viene de "Seguir viendo" (la serie empieza sola por el episodio en curso). */
    private fun abrir(item: Item, seguir: Boolean = false) {
        val a = ini
        if (sec == "series") {
            startActivity(
                Intent(a, SerieActivity::class.java)
                    .putExtra("lista", a.lista.id).putExtra("serie", item.id)
                    .putExtra("nombre", item.nombre).putExtra("portada", item.logo)
                    .putExtra("reanudar", seguir)
            )
        } else {
            Datos.reproduccion = listOf(item)
            startActivity(Intent(a, PlayerActivity::class.java).putExtra("seccion", "pelis").putExtra("indice", 0))
        }
    }
}

data class Estante(val titulo: String, val items: List<Item>, val progreso: Map<String, Float> = emptyMap(), val seguir: Boolean = false)

/** Lista vertical: el destacado y, debajo, una fila horizontal de carátulas por estante. */
class EstanteAdapter(
    private val act: Activity,
    private val sec: String,
    private val alAbrir: (Item, Boolean) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var destacado: Item? = null
    private var estantes: List<Estante> = emptyList()
    private var nombresGrupo: Map<String, String> = emptyMap()
    private val pool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 40) }

    fun mostrar(d: Item?, e: List<Estante>, grupos: Map<String, String>) {
        destacado = d
        estantes = e
        nombresGrupo = grupos
        notifyDataSetChanged()
    }

    private val hayDestacado get() = destacado != null

    override fun getItemCount() = estantes.size + if (hayDestacado) 1 else 0
    override fun getItemViewType(position: Int) = if (hayDestacado && position == 0) 1 else 2

    class DestacadoVH(v: View) : RecyclerView.ViewHolder(v) {
        val fondo: ImageView = v.findViewById(R.id.fondo)
        val logo: ImageView = v.findViewById(R.id.logo)
        val inicial: TextView = v.findViewById(R.id.inicial)
        val etiqueta: TextView = v.findViewById(R.id.etiqueta)
        val titulo: TextView = v.findViewById(R.id.titulo)
        val datos: TextView = v.findViewById(R.id.datos)
        val ver: Button = v.findViewById(R.id.ver)
    }

    inner class FilaVH(v: View) : RecyclerView.ViewHolder(v) {
        val titulo: TextView = v.findViewById(R.id.titulo)
        val fila: RecyclerView = v.findViewById(R.id.fila)
        var seguir = false
        val carteles = TarjetaAdapter((act as InicioActivity).lista, sec) { item -> alAbrir(item, seguir) }

        init {
            fila.layoutManager = LinearLayoutManager(act, LinearLayoutManager.HORIZONTAL, false).apply { initialPrefetchItemCount = 8 }
            fila.adapter = carteles
            fila.setRecycledViewPool(pool)
            fila.itemAnimator = null
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 1) DestacadoVH(inf.inflate(R.layout.item_vod_destacado, parent, false))
        else FilaVH(inf.inflate(R.layout.item_vod_fila, parent, false))
    }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
        if (h is DestacadoVH) {
            val d = destacado ?: return
            Ui.logo(h.logo, h.inicial, d.logo, d.nombre, cartel = true)
            if (d.logo.startsWith("http")) h.fondo.load(d.logo) { crossfade(true) } else h.fondo.setImageDrawable(null)
            h.etiqueta.text = if (sec == "series") "SERIE DESTACADA" else "PELÍCULA DESTACADA"
            h.titulo.text = Logos.titulo(d.nombre)
            h.datos.text = listOfNotNull(
                if (d.nota > 0f) "★ " + String.format("%.1f", d.nota) else null,
                nombresGrupo[d.grupoId],
            ).joinToString("   ·   ")
            h.ver.text = if (sec == "series") "Ver episodios" else "▶  Reproducir"
            h.ver.setOnClickListener { alAbrir(d, false) }
        } else if (h is FilaVH) {
            val e = estantes[position - if (hayDestacado) 1 else 0]
            h.titulo.text = if (e.seguir || e.titulo == "Mejor valoradas") e.titulo else Logos.titulo(e.titulo)
            h.seguir = e.seguir
            h.carteles.progreso = e.progreso
            h.carteles.nombresGrupo = nombresGrupo
            h.carteles.mostrar(e.items)
            h.fila.scrollToPosition(0)
        }
    }
}
