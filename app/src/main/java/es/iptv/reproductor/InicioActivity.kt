package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment

/** Pantalla principal de una lista: menú (lateral en TV/tablet, abajo en el móvil) y su contenido. */
class InicioActivity : AppCompatActivity() {

    lateinit var lista: Lista
    private lateinit var menu: LinearLayout
    private val entradas = mutableListOf<Pair<String, View>>()
    private var actual = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lista = Almacen.lista(this, intent.getStringExtra("lista")) ?: run { finish(); return }
        setContentView(R.layout.activity_inicio)
        menu = findViewById(R.id.menu)

        val opciones = mutableListOf(
            Triple("directo", "Directo", R.drawable.ic_m_directo),
            Triple("guia", "Guía TV", R.drawable.ic_m_guia),
        )
        if (lista.tipo == "xtream") {
            opciones.add(Triple("pelis", "Películas", R.drawable.ic_m_peli))
            opciones.add(Triple("series", "Series", R.drawable.ic_m_series))
        }
        opciones.add(Triple("buscar", "Buscar", R.drawable.ic_m_buscar))
        opciones.add(Triple("ajustes", "Ajustes", R.drawable.ic_m_organizar))

        val vertical = menu.orientation == LinearLayout.VERTICAL
        opciones.forEach { (clave, texto, icono) ->
            val v = layoutInflater.inflate(R.layout.item_menu, menu, false)
            v.findViewById<ImageView>(R.id.icono).setImageResource(icono)
            v.findViewById<TextView>(R.id.etiqueta).text = texto
            v.layoutParams = if (vertical) LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply { bottomMargin = dp(4) }
            else LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            v.setOnClickListener { elegir(clave) }
            menu.addView(v)
            entradas.add(clave to v)
        }

        if (savedInstanceState == null) elegir("directo")
        else {
            actual = savedInstanceState.getString("actual") ?: "directo"
            marcar()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("actual", actual)
    }

    private fun elegir(clave: String) {
        if (clave == "ajustes") { ajustes(); return }
        if (clave == actual) return
        actual = clave
        marcar()
        val f: Fragment = when (clave) {
            "guia" -> GuiaFragment()
            "pelis" -> VodFragment.nuevo("pelis")
            "series" -> VodFragment.nuevo("series")
            "buscar" -> BuscarFragment()
            else -> DirectoFragment()
        }
        supportFragmentManager.beginTransaction().replace(R.id.contenido, f).commit()
    }

    private fun marcar() = entradas.forEach { (k, v) -> v.isSelected = k == actual }

    private fun ajustes() {
        AlertDialog.Builder(this).setTitle(lista.nombre)
            .setItems(arrayOf("Comprobar qué canales funcionan", "Ocultar grupos y canales", "Poner las generalistas primero", "Actualizar la lista", "Cambiar de lista", "Buscar actualizaciones de la app")) { _, i ->
                when (i) {
                    0 -> Carga.asegurar(this, lista, "tv") { Comprobador.comprobarTodos(this, lista) { repintar() } }
                    1 -> organizar()
                    2 -> Carga.asegurar(this, lista, "tv") {
                        val principales = Orden.principales(Datos.items("tv"))
                        val otros = (Almacen.fijos(this, lista.id) ?: mutableListOf()).filter { it !in principales }
                        Almacen.guardarFijos(this, lista.id, principales + otros)
                        repintar()
                        Dialogos.error(this, "Orden", if (principales.isEmpty()) "No he encontrado las cadenas generalistas por su nombre en esta lista. Puedes fijar cualquier canal manteniéndolo pulsado." else "Listo: La 1, La 2, Antena 3, Cuatro, Telecinco y laSexta van primero (las que hay en la lista).")
                    }
                    3 -> {
                        Datos.borrarCache(this, lista.id)
                        val v = actual
                        actual = ""
                        elegir(v.ifEmpty { "directo" })
                    }
                    4 -> finish()
                    5 -> Actualizador.comprobar(this, avisarSiNoHay = true)
                }
            }.show()
    }

    /** Vuelve a pintar la pantalla abierta tras ocultar o reordenar. */
    private fun repintar() {
        val v = actual
        actual = ""
        elegir(v.ifEmpty { "directo" })
    }

    private fun organizar() {
        val secs = if (lista.tipo == "xtream") listOf("tv", "pelis", "series") else listOf("tv")
        if (secs.size == 1) { abrirOrganizar("tv"); return }
        AlertDialog.Builder(this).setTitle("¿Qué quieres organizar?")
            .setItems(secs.map { Secciones.titulo(it) }.toTypedArray()) { _, i -> abrirOrganizar(secs[i]) }
            .show()
    }

    private fun abrirOrganizar(sec: String) {
        startActivity(
            Intent(this, GruposActivity::class.java)
                .putExtra("lista", lista.id).putExtra("seccion", sec).putExtra("editar", true)
        )
    }
}
