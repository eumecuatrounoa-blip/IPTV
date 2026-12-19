package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load

/**
 * Ficha de una serie al estilo de las plataformas: cabecera con la carátula, datos y "Ver" o "Reanudar";
 * debajo, las temporadas y sus episodios con imagen, duración, sinopsis y lo que ya se ha visto.
 * Al acabar un episodio empieza el siguiente.
 */
class SerieActivity : AppCompatActivity() {

    private lateinit var lista: Lista
    private lateinit var serieId: String
    private var nombre = ""
    private var portada = ""
    private var temporadas: List<Temporada> = emptyList()
    private var episodios: List<Item> = emptyList()
    private var temporada = ""
    private lateinit var chips: ChipAdapter
    private lateinit var adaptador: EpisodioAdapter
    private lateinit var ver: Button
    private var reanudarAlCargar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Tema.aplicar(this)
        super.onCreate(savedInstanceState)
        Tema.barras(this)
        lista = Almacen.lista(this, intent.getStringExtra("lista")) ?: run { finish(); return }
        serieId = intent.getStringExtra("serie") ?: run { finish(); return }
        setContentView(R.layout.activity_serie)
        nombre = intent.getStringExtra("nombre") ?: "Serie"
        portada = intent.getStringExtra("portada") ?: ""
        reanudarAlCargar = savedInstanceState == null && intent.getBooleanExtra("reanudar", false)

        findViewById<TextView>(R.id.titulo).text = Logos.titulo(nombre)
        val logo = findViewById<ImageView>(R.id.logo)
        val inicial = findViewById<TextView>(R.id.inicial)
        val fondo = findViewById<ImageView>(R.id.fondo)
        val datos = findViewById<TextView>(R.id.datos)
        val sinopsis = findViewById<TextView>(R.id.sinopsis)
        ver = findViewById(R.id.ver)
        pintarPortada(logo, inicial, fondo, portada)

        chips = ChipAdapter { g -> temporada = g.id; pintarEpisodios() }
        findViewById<RecyclerView>(R.id.temporadas).apply {
            layoutManager = LinearLayoutManager(this@SerieActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = chips
        }
        adaptador = EpisodioAdapter { ep -> reproducir(ep) }
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@SerieActivity)
            adapter = adaptador
            itemAnimator = null
        }

        val espera = Dialogos.progreso(this, "Cargando episodios…")
        Thread {
            try {
                val ficha = Fuente.serie(lista, serieId)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    if (ficha.portada.isNotBlank()) { portada = ficha.portada; pintarPortada(logo, inicial, fondo, portada) }
                    datos.text = ficha.datos
                    datos.visibility = if (ficha.datos.isBlank()) View.GONE else View.VISIBLE
                    sinopsis.text = ficha.sinopsis
                    sinopsis.visibility = if (ficha.sinopsis.isBlank()) View.GONE else View.VISIBLE
                    temporadas = ficha.temporadas
                    episodios = temporadas.flatMap { it.episodios }
                    if (episodios.isEmpty()) {
                        Dialogos.error(this, "Sin episodios", "Esta serie no tiene episodios disponibles.")
                        return@runOnUiThread
                    }
                    // Se abre en la temporada del episodio en curso (o en la primera).
                    val enCurso = Historial.de(this, lista.id, "series", serieId)?.episodio
                    temporada = episodios.firstOrNull { it.id == enCurso }?.grupoId ?: temporadas.first().numero
                    pintarEpisodios()
                    pintarBoton()
                    ver.requestFocus()
                    if (reanudarAlCargar) {
                        reanudarAlCargar = false
                        siguienteAVer()?.let { reproducir(it) }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    Dialogos.error(this, "No se pudo cargar la serie", e.message)
                }
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        // Al volver del reproductor: actualizar lo visto y el botón.
        if (episodios.isNotEmpty()) { pintarEpisodios(); pintarBoton() }
    }

    private fun pintarPortada(logo: ImageView, inicial: TextView, fondo: ImageView, url: String) {
        Ui.logo(logo, inicial, url, nombre, cartel = true)
        if (url.startsWith("http")) fondo.load(url) { crossfade(true) } else fondo.setImageDrawable(null)
    }

    private fun pintarEpisodios() {
        chips.mostrar(temporadas.map { Grupo(it.numero, "Temporada " + it.numero) }, temporada)
        adaptador.vistos = Historial.episodios(this, lista.id, serieId)
        adaptador.mostrar(temporadas.firstOrNull { it.numero == temporada }?.episodios ?: emptyList())
    }

    /** El episodio por el que seguir: el que se dejó a medias o, si no hay, el primero. */
    private fun siguienteAVer(): Item? {
        val h = Historial.de(this, lista.id, "series", serieId)
        return episodios.firstOrNull { it.id == h?.episodio } ?: episodios.firstOrNull()
    }

    private fun pintarBoton() {
        val ep = siguienteAVer() ?: return
        val h = Historial.de(this, lista.id, "series", serieId)
        val empezado = h != null && h.episodio == ep.id
        ver.text = (if (empezado) "▶  Reanudar " else "▶  Ver ") + "T" + ep.grupoId + " · E" + ep.num
        ver.visibility = View.VISIBLE
        ver.setOnClickListener { reproducir(ep) }
    }

    private fun reproducir(ep: Item) {
        val i = episodios.indexOfFirst { it.id == ep.id }
        if (i < 0) return
        Datos.reproduccion = episodios
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra("seccion", "episodio").putExtra("indice", i)
                .putExtra("serie", serieId).putExtra("serieNombre", nombre).putExtra("seriePortada", portada)
        )
    }
}

/** Episodios: imagen, número y título, duración, sinopsis, y lo visto (barra roja o "✓ Visto"). */
class EpisodioAdapter(private val alPulsar: (Item) -> Unit) : RecyclerView.Adapter<EpisodioAdapter.VH>() {
    private var items: List<Item> = emptyList()
    var vistos: Map<String, Pair<Long, Long>> = emptyMap()

    fun mostrar(l: List<Item>) {
        items = l
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val zona: View = v.findViewById(R.id.zona)
        val logo: ImageView = v.findViewById(R.id.logo)
        val inicial: TextView = v.findViewById(R.id.inicial)
        val visto: TextView = v.findViewById(R.id.visto)
        val progreso: ProgressBar = v.findViewById(R.id.progreso)
        val titulo: TextView = v.findViewById(R.id.titulo)
        val duracion: TextView = v.findViewById(R.id.duracion)
        val desc: TextView = v.findViewById(R.id.desc)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val h = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_episodio, parent, false))
        Ui.zoomAlFoco(h.zona, 1f)
        (h.logo.parent as? View)?.clipToOutline = true   // miniatura con esquinas redondeadas
        return h
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        h.titulo.text = e.num + ".  " + Logos.titulo(e.titulo.ifEmpty { e.nombre })
        h.duracion.text = e.dur
        h.desc.text = e.desc
        h.desc.visibility = if (e.desc.isBlank()) View.GONE else View.VISIBLE
        if (e.logo.startsWith("http")) {
            h.inicial.visibility = View.GONE
            h.logo.load(e.logo) { crossfade(true); listener(onError = { _, _ -> h.inicial.visibility = View.VISIBLE }) }
        } else {
            h.logo.setImageDrawable(null)
            h.inicial.visibility = View.VISIBLE
        }
        h.inicial.text = e.num
        val v = vistos[e.id]
        val terminado = v != null && Historial.terminado(v.first, v.second)
        h.visto.visibility = if (terminado) View.VISIBLE else View.GONE
        val aMedias = v != null && !terminado && v.first > 5_000
        h.progreso.visibility = if (aMedias) View.VISIBLE else View.GONE
        if (aMedias && v != null && v.second > 0) h.progreso.progress = ((v.first * 1000) / v.second).toInt()
        h.zona.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) alPulsar(items[p])
        }
    }
}
