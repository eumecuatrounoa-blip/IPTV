package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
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

/** Busca a la vez en canales, películas y series (sin importar tildes). */
class BuscarFragment : Fragment() {

    private lateinit var campo: EditText
    private lateinit var aviso: TextView
    private lateinit var adaptador: FilaAdapter
    private var resultados: List<Pair<String, Item>> = emptyList()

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
        }
        campo.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(t: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun onTextChanged(t: CharSequence?, x: Int, y: Int, z: Int) {}
            override fun afterTextChanged(t: Editable?) = buscar()
        })
        // Se aseguran todas las secciones una tras otra, para buscar en todo.
        Carga.asegurar(a, a.lista, "tv") {
            if (a.lista.tipo == "xtream") {
                Carga.asegurar(a, a.lista, "pelis") { Carga.asegurar(a, a.lista, "series") { if (isAdded) buscar() } }
            } else if (isAdded) buscar()
        }
    }

    private fun buscar() {
        val a = ini
        val q = Datos.normalizar(campo.text.toString())
        if (q.length < 2) {
            resultados = emptyList()
            adaptador.mostrar(emptyList())
            aviso.text = "Escribe al menos 2 letras."
            return
        }
        val secs = if (a.lista.tipo == "xtream") listOf("tv", "pelis", "series") else listOf("tv")
        val r = ArrayList<Pair<String, Item>>()
        secs.forEach { sec ->
            if (!Datos.tiene(a.lista.id, sec)) return@forEach
            Datos.visibles(a, a.lista.id, sec).filter { Datos.normalizar(it.nombre).contains(q) }.take(100).forEach { r.add(sec to it) }
        }
        resultados = r
        val nombresGrupo = secs.associateWith { sec -> Datos.grupos(sec).associate { it.id to it.nombre } }
        adaptador.mostrar(r.map { (sec, it) ->
            val tipo = when (sec) { "pelis" -> "Película"; "series" -> "Serie"; else -> "Canal" }
            Fila(sec + "|" + it.id, it.nombre, tipo + " · " + (nombresGrupo[sec]?.get(it.grupoId) ?: ""))
        })
        aviso.text = if (r.isEmpty()) "Sin resultados." else "${r.size} resultados"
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
