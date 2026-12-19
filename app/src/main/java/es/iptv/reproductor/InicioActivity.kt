package es.iptv.reproductor

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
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

    // Copia de seguridad: selector de archivos (móvil) o carpeta Descargas con permiso (Fire TV / Android 9 o anterior).
    private val crearCopia = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) Copia.escribir(this, uri)
    }
    private val abrirCopia = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Copia.leer(this, uri)
    }
    private var trasPermiso: (() -> Unit)? = null
    private val pedirPermiso = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) trasPermiso?.invoke() else Dialogos.error(this, "Copia de seguridad", "Sin permiso para usar la carpeta Descargas no se puede guardar ni recuperar la copia.")
        trasPermiso = null
    }

    // Cambio de canal por número desde Directo (teclas 0-9 del mando)
    private var numero = ""
    private val tiempo = android.os.Handler(android.os.Looper.getMainLooper())
    private val irANumero = Runnable {
        val n = numero.toIntOrNull()
        numero = ""
        val canales = Datos.visibles(this, lista.id, "tv")
        if (n != null && n in 1..canales.size) {
            Datos.reproduccion = canales
            startActivity(Intent(this, PlayerActivity::class.java).putExtra("seccion", "tv").putExtra("indice", n - 1))
        } else Toast.makeText(this, "No hay canal ${n ?: ""}", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Tema.aplicar(this)
        super.onCreate(savedInstanceState)
        Tema.barras(this)
        lista = Almacen.lista(this, intent.getStringExtra("lista")) ?: run { finish(); return }
        Fondos.iniciar(this)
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

        // En TV y tablet: menú lateral flotante de cristal. En el móvil: cápsula flotante abajo con iconos.
        val lateral = menu.tag == "lateral"
        if (lateral) findViewById<TextView>(R.id.menu_lista)?.text = lista.nombre
        opciones.forEach { (clave, texto, icono) ->
            val v: View
            if (lateral) {
                // Ajustes, abajo del todo, como en Apple TV
                if (clave == "ajustes") menu.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
                v = layoutInflater.inflate(R.layout.item_lateral, menu, false)
            } else {
                v = layoutInflater.inflate(R.layout.item_menu, menu, false)
                v.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { topMargin = dp(6); bottomMargin = dp(6) }
            }
            v.findViewById<ImageView>(R.id.icono).setImageResource(icono)
            v.findViewById<TextView>(R.id.etiqueta).text = texto
            v.setOnClickListener { elegir(clave) }
            menu.addView(v)
            entradas.add(clave to v)
        }

        // Menú lateral: arriba/abajo siempre van a la opción anterior/siguiente del menú. Si no, al bajar desde
        // "Buscar" el foco saltaba a los resultados (lo más cercano hacia abajo) en vez de a "Ajustes", que está al fondo.
        if (lateral) {
            val vs = entradas.map { it.second }
            vs.forEach { if (it.id == View.NO_ID) it.id = View.generateViewId() }
            vs.forEachIndexed { i, v ->
                v.nextFocusUpId = vs[maxOf(i - 1, 0)].id
                v.nextFocusDownId = vs[minOf(i + 1, vs.size - 1)].id
            }
        }

        // "Atrás" desde el menú principal sale de la app; la gestión de listas está en Ajustes.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Desde Ajustes (o cualquier otra sección) "Atrás" vuelve a Directo; solo desde Directo se sale.
                if (actual != "directo") {
                    elegir("directo")
                    entradas.firstOrNull { it.first == "directo" }?.second?.requestFocus()
                } else finishAffinity()
            }
        })

        if (savedInstanceState == null) {
            elegir("directo")
            // Prepara en segundo plano películas, series y el índice de búsqueda, para que Buscar responda al momento.
            val ctx = applicationContext
            val l = lista
            Thread {
                try {
                    Thread.sleep(2500)
                    Fuente.caducidad(ctx, l)   // para mostrar la caducidad en Ajustes
                    val secs = if (l.tipo == "xtream") listOf("tv", "pelis", "series") else listOf("tv")
                    for (s in secs) if (Datos.tiene(l.id, s) || Datos.cargar(ctx, l.id, s)) Datos.nombresNormalizados(s)
                } catch (e: Exception) { /* se cargará al abrir la sección */ }
            }.start()
        }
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
        if (clave == actual) return
        actual = clave
        marcar()
        val f: Fragment = when (clave) {
            "guia" -> GuiaFragment()
            "pelis" -> VodFragment.nuevo("pelis")
            "series" -> VodFragment.nuevo("series")
            "buscar" -> BuscarFragment()
            "ajustes" -> AjustesFragment()
            else -> DirectoFragment()
        }
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
            .replace(R.id.contenido, f).commit()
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

    private fun dentroDelMenu(v: View): Boolean {
        var p: android.view.ViewParent? = v.parent
        if (v === menu) return true
        while (p != null) { if (p === menu) return true; p = p.parent }
        return false
    }

    private fun marcar() = entradas.forEach { (k, v) -> v.isSelected = k == actual }

    fun nombreLista(): String = lista.nombre

    fun textoCaducidad(): String? = Fuente.textoCaducidad(Fuente.caducidadGuardada(this, lista))?.first

    /** Opciones de Ajustes, por secciones (las muestra AjustesFragment). */
    fun opcionesAjustes(): List<Pair<String, List<OpcionAjuste>>> {
        val contenido = mutableListOf(
            OpcionAjuste("Solo contenido en español", "Oculta los grupos y canales en otros idiomas", R.drawable.ic_a_idioma) {
                conTodo { Idioma.ocultarNoCastellano(this, lista) { repintar() } }
            },
            OpcionAjuste("Canales y grupos visibles", "Elige qué aparece en cada sección", R.drawable.ic_a_visibles) { organizar() },
            OpcionAjuste("Actualizar lista", "Descarga la lista y ordena y optimiza los canales" + (Comprobador.ultima(this, lista)?.let { " · Última: $it" } ?: ""), R.drawable.ic_a_recargar) {
                avisoConexiones { Comprobador.actualizarLista(this, lista) { repintar() } }
            },
            OpcionAjuste("Actualización automática", Comprobador.textoIntervalo(this, lista), R.drawable.ic_a_reloj) {
                val ops = Comprobador.INTERVALOS
                Dialogos.menu(this, "Actualizar la lista", ops.map { (h, t) -> if (h == Comprobador.horas(this, lista)) "✓  $t" else t }) { k ->
                    Comprobador.ponerHoras(this, lista, ops[k].first)
                    repintar()
                }
            },
        )
        val listas = listOf(
            OpcionAjuste("Mis listas", "Añade, edita o cambia de lista", R.drawable.ic_m_listas) {
                startActivity(Intent(this, MainActivity::class.java).putExtra("gestionar", true))
            },
            OpcionAjuste("Exportar copia de seguridad", "Guarda tus listas y preferencias en un archivo", R.drawable.ic_a_exportar) { guardarCopia() },
            OpcionAjuste("Importar copia de seguridad", "Restaura una copia guardada", R.drawable.ic_a_importar) { recuperarCopia() },
        )
        val app = listOf(
            OpcionAjuste("Apariencia", "Tema " + Tema.nombre(this).lowercase(), R.drawable.ic_a_apariencia) { Tema.elegir(this) },
            OpcionAjuste("Buscar actualizaciones", "Versión instalada: 1." + BuildConfig.VERSION_CODE, R.drawable.ic_a_actualizar) {
                Actualizador.comprobar(this, avisarSiNoHay = true)
            },
        )
        return listOf("Contenido" to contenido, "Listas y copias" to listas, "Aplicación" to app)
    }

    /** La búsqueda abre conexiones de prueba: si la lista se está viendo en otro aparato, el servidor podría cortarla. */
    private fun avisoConexiones(seguir: () -> Unit) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Actualizar lista")
            .setMessage("Después de descargarla se prueban los canales de uno en uno. Si estás viendo esta lista en otro aparato, para la emisión antes: el servidor podría cortarla al ver varias conexiones.")
            .setPositiveButton("Empezar") { _, _ -> seguir() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun guardarCopia() {
        if (Build.VERSION.SDK_INT >= 29) {
            try { crearCopia.launch(Copia.NOMBRE) } catch (e: ActivityNotFoundException) { Copia.escribirEnDescargas(this) }
        } else conPermiso { Copia.escribirEnDescargas(this) }
    }

    private fun recuperarCopia() {
        if (Build.VERSION.SDK_INT >= 29) {
            try { abrirCopia.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }
            catch (e: ActivityNotFoundException) { Dialogos.error(this, "Copia de seguridad", "Este aparato no tiene selector de archivos. Recupera la copia desde un móvil o pásala a la carpeta Descargas.") }
        } else conPermiso { Copia.leerDeDescargas(this) }
    }

    private fun conPermiso(accion: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) accion()
        else { trasPermiso = accion; pedirPermiso.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
    }

    /** En Directo, las cifras del mando llevan al canal con ese número. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Al entrar en el menú lateral con la izquierda desde el contenido, el foco va a la sección actual
        // (en Directo, a "Directo") y no a la opción que quede más cerca, que solía ser "Ajustes".
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && menu.tag == "lateral") {
            val foco = currentFocus
            if (foco != null && !dentroDelMenu(foco)) {
                val raiz = window.decorView as ViewGroup
                val siguiente = android.view.FocusFinder.getInstance().findNextFocus(raiz, foco, View.FOCUS_LEFT)
                if (siguiente != null && dentroDelMenu(siguiente)) {
                    (entradas.firstOrNull { it.first == actual } ?: entradas.first()).second.requestFocus()
                    return true
                }
            }
        }
        if (actual == "directo" && event.action == KeyEvent.ACTION_DOWN) {
            val cifra = when (event.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> event.keyCode - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> event.keyCode - KeyEvent.KEYCODE_NUMPAD_0
                else -> -1
            }
            if (cifra >= 0 && Datos.tiene(lista.id, "tv")) {
                if (numero.length >= 4) numero = ""
                numero += cifra
                Toast.makeText(this, "Canal $numero", Toast.LENGTH_SHORT).show()
                tiempo.removeCallbacks(irANumero)
                tiempo.postDelayed(irANumero, 1500)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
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
