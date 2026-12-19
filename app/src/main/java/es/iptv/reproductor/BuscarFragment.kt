package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Busca a la vez en canales, películas y series mientras se escribe (sin importar tildes ni mayúsculas).
 * La búsqueda va en segundo plano para que el teclado no se trabe con listas muy grandes.
 */
class BuscarFragment : Fragment() {

    private lateinit var campo: EditText
    private lateinit var aviso: TextView
    private lateinit var adaptador: FilaAdapter
    private var resultados: List<Pair<String, Item>> = emptyList()
    private val tiempo = Handler(Looper.getMainLooper())
    private val hilo = Executors.newSingleThreadExecutor()
    private val turno = AtomicInteger(0)
    private var listo = false
    private val lanzar = Runnable { buscar() }

    private val ini get() = requireActivity() as InicioActivity

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View =
        inflater.inflate(R.layout.fragment_buscar, container, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        val a = ini
        v.findViewById<TextView>(R.id.titulo).text = "Buscar"
        campo = v.findViewById(R.id.campo)
        aviso = v.findViewById(R.id.aviso)
        adaptador = FilaAdapter({ pos, _ -> abrir(pos) })
        v.findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = adaptador
            itemAnimator = null
        }
        campo.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(t: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(t: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun afterTextChanged(t: Editable?) {
                // Espera un instante entre pulsaciones para no buscar en cada letra si se escribe rápido.
                tiempo.removeCallbacks(lanzar)
                tiempo.postDelayed(lanzar, 180)
            }
        })
        // Al pulsar "Buscar" en el teclado: busca ya, cierra el teclado y pasa a los resultados (cómodo con el mando).
        val listaVista = v.findViewById<RecyclerView>(R.id.lista)
        campo.setOnEditorActionListener { _, _, _ ->
            tiempo.removeCallbacks(lanzar)
            buscar()
            val teclado = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            teclado.hideSoftInputFromWindow(campo.windowToken, 0)
            listaVista.postDelayed({ listaVista.getChildAt(0)?.findViewById<View>(R.id.zona)?.requestFocus() }, 400)
            true
        }
        aviso.text = "Preparando la búsqueda…"
        // Se puede buscar en cuanto están los canales; películas y series se cargan detrás, sin bloquear.
        Carga.asegurar(a, a.lista, "tv") {
            preparado()
            if (a.lista.tipo == "xtream") cargarRestoDetras(a.lista)
        }
    }

    private fun preparado() {
        if (!isAdded) return
        listo = true
        aviso.text = "Escribe el nombre de un canal, una película o una serie."
        if (campo.text.isNotEmpty()) buscar()
        campo.requestFocus()
    }

    /** Carga (o descarga) películas y series en segundo plano y, al terminar, repite la búsqueda. */
    private fun cargarRestoDetras(l: Lista) {
        val ctx = requireContext().applicationContext
        val faltan = listOf("pelis", "series").filter { !Datos.tiene(l.id, it) }
        if (faltan.isEmpty()) return
        aviso.text = "Escribe para buscar. Cargando también películas y series…"
        Thread {
            for (sec in faltan) {
                try {
                    if (!Datos.cargar(ctx, l.id, sec)) {
                        val c = Fuente.descargar(l, sec)
                        Datos.guardar(ctx, l.id, sec, c.grupos, c.items)
                    }
                } catch (e: Exception) { /* se sigue buscando en lo que haya */ }
                tiempo.post { if (isAdded && campo.text.isNotEmpty()) buscar() }
            }
            tiempo.post {
                if (isAdded && campo.text.isEmpty()) aviso.text = "Escribe el nombre de un canal, una película o una serie."
            }
        }.start()
    }

    override fun onDestroyView() {
        tiempo.removeCallbacks(lanzar)
        super.onDestroyView()
    }

    override fun onDestroy() {
        hilo.shutdownNow()
        super.onDestroy()
    }

    private fun buscar() {
        if (!isAdded || !listo) return
        val a = ini
        val q = Datos.normalizar(campo.text.toString())
        val mio = turno.incrementAndGet()
        if (q.isEmpty()) {
            resultados = emptyList()
            adaptador.mostrar(emptyList())
            aviso.text = "Escribe el nombre de un canal, una película o una serie."
            return
        }
        aviso.text = "Buscando…"
        val listaId = a.lista.id
        val secs = if (a.lista.tipo == "xtream") listOf("tv", "pelis", "series") else listOf("tv")
        val contexto = a.applicationContext
        hilo.execute {
            val r = ArrayList<Pair<String, Item>>()
            for (sec in secs) {
                if (turno.get() != mio) return@execute
                if (!Datos.tiene(listaId, sec)) continue
                val nombres = Datos.nombresNormalizados(sec)
                val hallados = Datos.visibles(contexto, listaId, sec).filter { nombres[it.id]?.contains(q) == true }
                // Primero los que empiezan por lo escrito; después, los que lo contienen.
                val ordenados = hallados.sortedBy { if (nombres[it.id]?.startsWith(q) == true) 0 else 1 }
                ordenados.take(80).forEach { r.add(sec to it) }
            }
            val nombresGrupo = secs.associateWith { sec -> Datos.grupos(sec).associate { it.id to it.nombre } }
            val filas = r.map { (sec, it) ->
                val tipo = when (sec) { "pelis" -> "Película"; "series" -> "Serie"; else -> "Canal" }
                val nota = if (it.nota > 0f) "  ·  ★ " + String.format("%.1f", it.nota) else ""
                Fila(sec + "|" + it.id, if (sec == "tv") Logos.nombre(it.nombre) else Logos.titulo(it.nombre), tipo + " · " + (nombresGrupo[sec]?.get(it.grupoId) ?: "") + nota)
            }
            tiempo.post {
                if (!isAdded || turno.get() != mio) return@post
                resultados = r
                adaptador.mostrar(filas)
                aviso.text = if (r.isEmpty()) "Sin resultados para «${campo.text}»." else "${r.size} resultados"
            }
        }
    }

    private fun abrir(pos: Int) {
        val a = ini
        val (sec, item) = resultados.getOrNull(pos) ?: return
        when (sec) {
            "series" -> startActivity(
                Intent(a, SerieActivity::class.java).putExtra("lista", a.lista.id)
                    .putExtra("serie", item.id).putExtra("nombre", item.nombre).putExtra("portada", item.logo)
            )
            "pelis" -> {
                Datos.reproduccion = listOf(item)
                startActivity(Intent(a, PlayerActivity::class.java).putExtra("seccion", "pelis").putExtra("indice", 0))
            }
            else -> {
                val canales = Datos.visibles(a, a.lista.id, "tv", item.grupoId)
                Datos.reproduccion = canales
                startActivity(Intent(a, PlayerActivity::class.java).putExtra("seccion", "tv").putExtra("indice", maxOf(0, canales.indexOf(item))))
            }
        }
    }
}
