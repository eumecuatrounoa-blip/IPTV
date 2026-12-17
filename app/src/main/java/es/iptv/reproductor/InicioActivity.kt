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
        Almacen.guardarUltimaLista(this, lista.id)
        // El aviso de versión nueva se muestra aquí, que es la pantalla con la que arranca la app.

        menu = findViewById(R.id.menu)

        val opciones = mutableListOf(
            Triple("directo", "Directo", R.drawable.ic_m_directo),
        )
        if (lista.tipo == "xtream") {
            opciones.add(Triple("pelis", "Películas", R.drawable.ic_m_peli))
            opciones.add(Triple("series", "Series", R.drawable.ic_m_series))
        }
        opciones.add(Triple("buscar", "Buscar", R.drawable.ic_m_buscar))
        opciones.add(Triple("ajustes", "Ajustes", R.drawable.ic_m_organizar))

        // En TV y tablet: pestañas de texto arriba. En el móvil: barra inferior con iconos.
        val arriba = menu.tag == "arriba"
        opciones.forEach { (clave, texto, icono) ->
            val v: View
            if (arriba) {
                v = layoutInflater.inflate(R.layout.item_pestana, menu, false)
                (v as TextView).text = texto
            } else {
                v = layoutInflater.inflate(R.layout.item_menu, menu, false)
                v.findViewById<ImageView>(R.id.icono).setImageResource(icono)
                v.findViewById<TextView>(R.id.etiqueta).text = texto
                v.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            v.setOnClickListener { elegir(clave) }
            menu.addView(v)
            entradas.add(clave to v)
        }

        // "Atrás" desde el menú principal sale de la app; la gestión de listas está en Ajustes.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { finishAffinity() }
        })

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

    override fun onResume() {
        super.onResume()
        Actualizador.comprobarSiToca(this)
        // Una vez al día, con la app en el menú, se vuelve a buscar la versión más estable de cada canal.
        // (Sin repintar: cada pantalla se actualiza sola la próxima vez que se muestra.)
        if (::lista.isInitialized && Almacen.lista(this, lista.id) != null) Comprobador.automatico(this, lista) {}
        if (::lista.isInitialized && Almacen.lista(this, lista.id) == null) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        Comprobador.pararAutomatico()   // al abrir un canal o salir, no se sigue probando
    }

    private fun marcar() = entradas.forEach { (k, v) -> v.isSelected = k == actual }

    private fun ajustes() {
        val opciones = listOf<Pair<String, () -> Unit>>(
            "Ocultar lo que no está en castellano" to { conTodo { Idioma.ocultarNoCastellano(this, lista) { repintar() } } },
            "Ocultar grupos y canales" to { organizar() },
            "Buscar versión más estable de canales" to { Carga.asegurar(this, lista, "tv") { Comprobador.elegirEstables(this, lista) { repintar() } } },
            "Actualizar la lista" to { Datos.borrarCache(this, lista.id); repintar() },
            "Gestionar listas" to { startActivity(Intent(this, MainActivity::class.java).putExtra("gestionar", true)) },
            "Buscar actualizaciones de la app" to { Actualizador.comprobar(this, avisarSiNoHay = true) },
        )
        Dialogos.menu(this, "Ajustes · " + lista.nombre + " · v1." + BuildConfig.VERSION_CODE, opciones.map { it.first }) { i -> opciones[i].second() }
    }

    /** Asegura que estén cargadas todas las secciones (TV y, en Xtream, películas y series). */
    private fun conTodo(despues: () -> Unit) {
        Carga.asegurar(this, lista, "tv") {
            if (lista.tipo == "xtream") Carga.asegurar(this, lista, "pelis") { Carga.asegurar(this, lista, "series") { despues() } }
            else despues()
        }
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
        Dialogos.menu(this, "¿Qué quieres organizar?", secs.map { Secciones.titulo(it) }) { i -> abrirOrganizar(secs[i]) }
    }

    private fun abrirOrganizar(sec: String) {
        startActivity(
            Intent(this, GruposActivity::class.java)
                .putExtra("lista", lista.id).putExtra("seccion", sec).putExtra("editar", true)
        )
    }
}
