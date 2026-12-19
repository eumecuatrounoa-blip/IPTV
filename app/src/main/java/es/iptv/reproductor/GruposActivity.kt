package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Grupos de una sección. En modo edición, cada toque oculta o muestra el grupo. */
class GruposActivity : AppCompatActivity() {

    private lateinit var lista: Lista
    private lateinit var sec: String
    private lateinit var adaptador: FilaAdapter
    private lateinit var editar: Button
    private lateinit var barra: View
    private lateinit var ayuda: TextView
    private var editando = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Tema.aplicar(this)
        super.onCreate(savedInstanceState)
        Tema.barras(this)
        lista = Almacen.lista(this, intent.getStringExtra("lista")) ?: run { finish(); return }
        sec = intent.getStringExtra("seccion") ?: "tv"
        editando = intent.getBooleanExtra("editar", false)
        setContentView(R.layout.activity_grupos)

        findViewById<TextView>(R.id.titulo).text =
            if (lista.tipo == "xtream") lista.nombre + " · " + Secciones.titulo(sec) else lista.nombre
        editar = findViewById(R.id.editar)
        barra = findViewById(R.id.barra_edicion)
        ayuda = findViewById(R.id.ayuda)
        adaptador = FilaAdapter({ pos, f -> pulsar(pos, f) })
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@GruposActivity)
            adapter = adaptador
            itemAnimator = null
        }
        editar.setOnClickListener { editando = !editando; pintar() }
        findViewById<Button>(R.id.actualizar).setOnClickListener {
            if (sec == "tv") Guia.olvidar(this, lista.id)
            Dialogos.descargar(this, lista, sec) { pintar() }
        }
        findViewById<Button>(R.id.mostrar_todos).setOnClickListener {
            Almacen.guardarOcultos(this, lista.id, sec, "g", emptySet()); pintar()
        }
        findViewById<Button>(R.id.ocultar_todos).setOnClickListener {
            Almacen.guardarOcultos(this, lista.id, sec, "g", Datos.grupos(sec).map { it.id }.toSet()); pintar()
        }

        if (Datos.cargar(this, lista.id, sec)) pintar()
        else Dialogos.descargar(this, lista, sec) { pintar() }
    }

    override fun onResume() {
        super.onResume()
        if (::adaptador.isInitialized && Datos.tiene(lista.id, sec)) pintar()
    }

    private fun pintar() {
        if (!Datos.cargar(this, lista.id, sec)) return
        editar.text = if (editando) "Hecho" else "Editar"
        barra.visibility = if (editando) View.VISIBLE else View.GONE
        ayuda.visibility = if (editando) View.VISIBLE else View.GONE
        val ocultos = Almacen.ocultos(this, lista.id, sec, "g")
        val itemsOcultos = Almacen.ocultos(this, lista.id, sec, "c")
        val cuenta = Datos.items(sec).filter { it.id !in itemsOcultos }.groupingBy { it.grupoId }.eachCount()
        val filas = mutableListOf<Fila>()
        if (!editando) {
            val total = Datos.grupos(sec).filter { it.id !in ocultos }.sumOf { cuenta[it.id] ?: 0 }
            filas.add(Fila("*", Secciones.todos(sec), Secciones.unidades(sec, total)))
        }
        Datos.grupos(sec).forEach { g ->
            val oculto = g.id in ocultos
            if (editando || !oculto) {
                filas.add(Fila(g.id, g.nombre, Secciones.unidades(sec, cuenta[g.id] ?: 0), oculto, if (editando) (if (oculto) "Oculto" else "Visible") else null))
            }
        }
        adaptador.mostrar(filas)
    }

    private fun pulsar(pos: Int, f: Fila) {
        if (editando) {
            val ocultos = Almacen.ocultos(this, lista.id, sec, "g")
            if (!ocultos.remove(f.id)) ocultos.add(f.id)
            Almacen.guardarOcultos(this, lista.id, sec, "g", ocultos)
            f.oculto = f.id in ocultos
            f.estado = if (f.oculto) "Oculto" else "Visible"
            adaptador.notifyItemChanged(pos)
        } else {
            startActivity(
                Intent(this, CanalesActivity::class.java)
                    .putExtra("lista", lista.id).putExtra("seccion", sec)
                    .putExtra("grupo", f.id).putExtra("nombre", f.titulo)
            )
        }
    }
}
