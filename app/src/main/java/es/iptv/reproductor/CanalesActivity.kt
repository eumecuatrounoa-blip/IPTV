package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Canales, películas o series de un grupo ("*" = todos).
 * En TV muestra lo que se emite ahora y el botón Guía. En modo edición, cada toque oculta o muestra.
 */
class CanalesActivity : AppCompatActivity() {

    private lateinit var lista: Lista
    private lateinit var sec: String
    private lateinit var grupoId: String
    private lateinit var adaptador: FilaAdapter
    private lateinit var editar: Button
    private lateinit var barra: View
    private lateinit var ayuda: TextView
    private lateinit var buscar: EditText
    private var editando = false
    private var visibles: List<Item> = emptyList()
    private val pedidos = HashSet<String>()
    private val resumenes = HashMap<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        Tema.aplicar(this)
        super.onCreate(savedInstanceState)
        Tema.barras(this)
        lista = Almacen.lista(this, intent.getStringExtra("lista")) ?: run { finish(); return }
        sec = intent.getStringExtra("seccion") ?: "tv"
        grupoId = intent.getStringExtra("grupo") ?: "*"
        if (!Datos.cargar(this, lista.id, sec)) { finish(); return }
        setContentView(R.layout.activity_canales)

        findViewById<TextView>(R.id.titulo).text = intent.getStringExtra("nombre") ?: Secciones.titulo(sec)
        editar = findViewById(R.id.editar)
        barra = findViewById(R.id.barra_edicion)
        ayuda = findViewById(R.id.ayuda)
        buscar = findViewById(R.id.buscar)
        buscar.hint = when (sec) { "pelis" -> "Buscar película"; "series" -> "Buscar serie"; else -> "Buscar canal" }

        val conGuia = sec == "tv" && Guia.disponible(lista)
        adaptador = if (conGuia) FilaAdapter({ pos, f -> pulsar(pos, f) }, { f -> verGuia(f) }, "Guía")
        else FilaAdapter({ pos, f -> pulsar(pos, f) })
        if (conGuia) adaptador.alMostrar = { f -> cargarAhora(f) }
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@CanalesActivity)
            adapter = adaptador
            itemAnimator = null
        }
        editar.setOnClickListener { editando = !editando; pintar() }
        buscar.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = pintar()
        })
        findViewById<Button>(R.id.mostrar_todos).setOnClickListener { cambiarTodos(false) }
        findViewById<Button>(R.id.ocultar_todos).setOnClickListener { cambiarTodos(true) }
        pintar()
    }

    /** Elementos del grupo (o de todos los grupos visibles), filtrados por la búsqueda. */
    private fun delGrupo(): List<Item> {
        val gOcultos = Almacen.ocultos(this, lista.id, sec, "g")
        val base = if (grupoId == "*") Datos.items(sec).filter { it.grupoId !in gOcultos }
        else Datos.items(sec).filter { it.grupoId == grupoId }
        val q = Datos.normalizar(buscar.text.toString())
        return if (q.isEmpty()) base else base.filter { Datos.normalizar(it.nombre).contains(q) }
    }

    private fun pintar() {
        editar.text = if (editando) "Hecho" else "Editar"
        barra.visibility = if (editando) View.VISIBLE else View.GONE
        ayuda.visibility = if (editando) View.VISIBLE else View.GONE
        adaptador.mostrarOpciones = !editando
        val ocultos = Almacen.ocultos(this, lista.id, sec, "c")
        val todos = delGrupo()
        visibles = todos.filter { it.id !in ocultos }
        val filas = if (editando) {
            todos.map { c ->
                val o = c.id in ocultos
                Fila(c.id, c.nombre, null, o, if (o) "Oculto" else "Visible")
            }
        } else {
            visibles.mapIndexed { i, c ->
                Fila(c.id, if (sec == "tv") "${i + 1}.  ${c.nombre}" else c.nombre, resumenes[c.id])
            }
        }
        adaptador.mostrar(filas)
        findViewById<TextView>(R.id.vacio).visibility = if (filas.isEmpty()) View.VISIBLE else View.GONE
    }

    /** Pide en segundo plano lo que se emite ahora en el canal de la fila. */
    private fun cargarAhora(f: Fila) {
        if (editando || !pedidos.add(f.id)) return
        val item = Datos.items(sec).firstOrNull { it.id == f.id } ?: return
        Guia.hilos.execute {
            val r = Guia.resumen(Guia.de(this, lista, item)) ?: ""
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                resumenes[f.id] = r
                if (!editando) adaptador.cambiarSubtitulo(f.id, r)
            }
        }
    }

    private fun verGuia(f: Fila) {
        val item = Datos.items(sec).firstOrNull { it.id == f.id } ?: return
        Dialogos.guia(this, lista, item)
    }

    private fun cambiarTodos(ocultar: Boolean) {
        val ocultos = Almacen.ocultos(this, lista.id, sec, "c")
        val ids = delGrupo().map { it.id }
        if (ocultar) ocultos.addAll(ids) else ocultos.removeAll(ids.toSet())
        Almacen.guardarOcultos(this, lista.id, sec, "c", ocultos)
        pintar()
    }

    private fun pulsar(pos: Int, f: Fila) {
        if (editando) {
            val ocultos = Almacen.ocultos(this, lista.id, sec, "c")
            if (!ocultos.remove(f.id)) ocultos.add(f.id)
            Almacen.guardarOcultos(this, lista.id, sec, "c", ocultos)
            f.oculto = f.id in ocultos
            f.estado = if (f.oculto) "Oculto" else "Visible"
            adaptador.notifyItemChanged(pos)
            return
        }
        when (sec) {
            "series" -> startActivity(
                Intent(this, SerieActivity::class.java)
                    .putExtra("lista", lista.id).putExtra("serie", f.id)
                    .putExtra("nombre", visibles.getOrNull(pos)?.nombre ?: f.titulo)
            )
            "pelis" -> {
                Datos.reproduccion = listOfNotNull(visibles.getOrNull(pos))
                startActivity(Intent(this, PlayerActivity::class.java).putExtra("seccion", "pelis").putExtra("indice", 0))
            }
            else -> {
                Datos.reproduccion = visibles
                startActivity(Intent(this, PlayerActivity::class.java).putExtra("seccion", "tv").putExtra("indice", pos))
            }
        }
    }
}
