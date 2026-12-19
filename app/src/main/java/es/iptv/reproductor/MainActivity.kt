package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ArrayAdapter
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.UUID

/** Pantalla "Mis listas": añadir, editar, actualizar y borrar listas. */
class MainActivity : AppCompatActivity() {

    private lateinit var adaptador: FilaAdapter
    private lateinit var vacio: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        Tema.aplicar(this)
        super.onCreate(savedInstanceState)
        Tema.barras(this)
        setContentView(R.layout.activity_listas)
        vacio = findViewById(R.id.vacio)
        adaptador = FilaAdapter({ _, f -> abrir(f.id) }, { f -> opciones(f.id) })
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = adaptador
        }
        findViewById<Button>(R.id.anadir).setOnClickListener { anadir() }
        findViewById<TextView>(R.id.version).apply {
            text = "Versión 1.${BuildConfig.VERSION_CODE}  ·  Buscar actualizaciones"
            setOnClickListener { Actualizador.comprobar(this@MainActivity, avisarSiNoHay = true) }
        }
        // Al abrir la app no se muestra esta pantalla: solo desde Ajustes → Gestionar listas, o si aún no hay ninguna.
        if (savedInstanceState == null && !intent.getBooleanExtra("gestionar", false) && arrancarDondeSeDejo()) {
            finish()
            return
        }
    }

    /**
     * Al abrir la app no se muestran las listas: si lo último fue un canal, vuelve a ponerse;
     * si fue una película o una serie (o no hay nada), se abre el menú principal de la última lista.
     * "Ajustes → Cambiar de lista" vuelve aquí.
     */
    private fun arrancarDondeSeDejo(): Boolean {
        val listas = Almacen.listas(this)
        if (listas.isEmpty()) return false
        val l = listas.find { it.id == Almacen.ultimaLista(this) } ?: listas.first()
        val inicio = Intent(this, InicioActivity::class.java).putExtra("lista", l.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val ult = Almacen.ultimo(this)
        if (ult != null && ult.first == l.id && ult.second == "tv" && Datos.cargar(this, l.id, "tv")) {
            val canales = Datos.visibles(this, l.id, "tv")
            val i = canales.indexOfFirst { it.id == ult.third }
            if (i >= 0) {
                Datos.reproduccion = canales
                val ver = Intent(this, PlayerActivity::class.java).putExtra("seccion", "tv").putExtra("indice", i)
                // Al salir del canal se llega al menú principal de la lista, no a "Mis listas".
                startActivities(arrayOf(inicio, ver))
                return true
            }
        }
        startActivity(inicio)
        return true
    }

    override fun onResume() {
        super.onResume()
        refrescar()
    }

    private fun refrescar() {
        val ls = Almacen.listas(this)
        adaptador.mostrar(ls.map {
            val sub = if (it.tipo == "m3u") "Lista M3U" + (if (it.epg.isNotBlank()) " · con guía" else "") else it.usuario + " · " + it.servidor
            val venc = Fuente.textoCaducidad(Fuente.caducidadGuardada(this, it))
            Fila(it.id, it.nombre, sub, estado = venc?.first, alerta = venc?.second ?: false)
        })
        // Caducidad al día: se consulta al servidor de cada cuenta Xtream y se repinta al llegar.
        if (!consultando) {
            consultando = true
            val ctx = applicationContext
            Thread {
                ls.filter { it.tipo == "xtream" }.forEach { Fuente.caducidad(ctx, it) }
                runOnUiThread { consultando = false; if (!isDestroyed) repintarCaducidad() }
            }.start()
        }
        vacio.visibility = if (ls.isEmpty()) View.VISIBLE else View.GONE
    }

    private var consultando = false

    private fun repintarCaducidad() {
        val ls = Almacen.listas(this)
        adaptador.mostrar(ls.map {
            val sub = if (it.tipo == "m3u") "Lista M3U" + (if (it.epg.isNotBlank()) " · con guía" else "") else it.usuario + " · " + it.servidor
            val venc = Fuente.textoCaducidad(Fuente.caducidadGuardada(this, it))
            Fila(it.id, it.nombre, sub, estado = venc?.first, alerta = venc?.second ?: false)
        })
    }

    private fun anadir() {
        Dialogos.menu(this, "Añadir lista", listOf("Cuenta Xtream (usuario y contraseña)", "Lista M3U (enlace)")) { i ->
            if (i == 0) editarXtream(null) else editarM3u(null)
        }
    }

    private fun abrir(id: String) {
        val l = Almacen.lista(this, id) ?: return
        startActivity(
            Intent(this, InicioActivity::class.java).putExtra("lista", l.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    private fun opciones(id: String) {
        val l = Almacen.lista(this, id) ?: return
        Dialogos.menu(this, l.nombre, listOf("Abrir", "Editar datos", "Actualizar (descargar de nuevo)", "Eliminar lista")) { i ->
                when (i) {
                    0 -> abrir(id)
                    1 -> if (l.tipo == "m3u") editarM3u(l) else editarXtream(l)
                    2 -> { Datos.borrarCache(this, id); abrir(id) }
                    3 -> AlertDialog.Builder(this).setTitle("¿Eliminar «${l.nombre}»?")
                        .setMessage("Se borrará también lo que tenías oculto en esta lista.")
                        .setPositiveButton("Eliminar") { _, _ -> Almacen.borrarLista(this, id); refrescar() }
                        .setNegativeButton("Cancelar", null).show()
                }
            }
    }

    private fun editarXtream(actual: Lista?) {
        val v = layoutInflater.inflate(R.layout.dialog_lista, null)
        val nombre = v.findViewById<EditText>(R.id.e_nombre)
        val servidor = v.findViewById<EditText>(R.id.e_servidor)
        val usuario = v.findViewById<EditText>(R.id.e_usuario)
        val clave = v.findViewById<EditText>(R.id.e_clave)
        val m3u8 = v.findViewById<RadioButton>(R.id.r_m3u8)
        val ts = v.findViewById<RadioButton>(R.id.r_ts)
        if (actual != null) {
            nombre.setText(actual.nombre)
            servidor.setText(actual.servidor)
            usuario.setText(actual.usuario)
            clave.setText(actual.clave)
        }
        if (actual?.formato == "m3u8") m3u8.isChecked = true else ts.isChecked = true
        val agente = prepararAgente(v, actual)

        val dialogo = AlertDialog.Builder(this)
            .setTitle(if (actual == null) "Nueva cuenta Xtream" else "Editar lista")
            .setView(v)
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar", null)
            .show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val s = servidor.text.toString().trim()
            val u = usuario.text.toString().trim()
            val c = clave.text.toString()
            if (s.isEmpty() || u.isEmpty() || c.isEmpty()) {
                servidor.error = if (s.isEmpty()) "Obligatorio" else null
                usuario.error = if (u.isEmpty()) "Obligatorio" else null
                clave.error = if (c.isEmpty()) "Obligatorio" else null
                return@setOnClickListener
            }
            val l = Lista(
                actual?.id ?: UUID.randomUUID().toString(),
                nombre.text.toString().trim().ifEmpty { "Mi lista" }, "xtream", s, u, c,
                if (m3u8.isChecked) "m3u8" else "ts",
                agente = agente(),
            )
            if (actual == null || actual.servidor != l.servidor || actual.usuario != l.usuario || actual.clave != l.clave || actual.agente != l.agente) {
                Datos.borrarCache(this, l.id)
            }
            Almacen.guardarLista(this, l)
            dialogo.dismiss()
            refrescar()
            if (actual == null) abrir(l.id)
        }
    }

    /** Desplegable "Identificarse como", con la opción guardada elegida; "Otro" muestra un campo de texto. */
    private fun prepararAgente(v: View, actual: Lista?): () -> String {
        val sp = v.findViewById<Spinner>(R.id.s_agente)
        val otro = v.findViewById<EditText>(R.id.e_agente)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, Fuente.AGENTES.map { it.first })
        val guardado = actual?.agente ?: ""
        var i = Fuente.AGENTES.indexOfFirst { it.second == guardado }
        if (i < 0) { i = Fuente.AGENTES.indexOfFirst { it.second == "*" }; otro.setText(guardado) }
        sp.setSelection(i)
        sp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, vista: View?, pos: Int, id: Long) {
                otro.visibility = if (Fuente.AGENTES[pos].second == "*") View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        return {
            val valor = Fuente.AGENTES[sp.selectedItemPosition].second
            if (valor == "*") otro.text.toString().trim() else valor
        }
    }

    private fun editarM3u(actual: Lista?) {
        val v = layoutInflater.inflate(R.layout.dialog_m3u, null)
        val nombre = v.findViewById<EditText>(R.id.e_nombre)
        val url = v.findViewById<EditText>(R.id.e_url)
        val epg = v.findViewById<EditText>(R.id.e_epg)
        val agente = prepararAgente(v, actual)
        if (actual != null) {
            nombre.setText(actual.nombre)
            url.setText(actual.url)
            epg.setText(actual.epg)
        }
        val dialogo = AlertDialog.Builder(this)
            .setTitle(if (actual == null) "Nueva lista M3U" else "Editar lista")
            .setView(v)
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar", null)
            .show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val u = url.text.toString().trim()
            if (u.isEmpty()) { url.error = "Obligatorio"; return@setOnClickListener }
            val l = Lista(
                actual?.id ?: UUID.randomUUID().toString(),
                nombre.text.toString().trim().ifEmpty { "Lista M3U" }, "m3u",
                url = u, epg = epg.text.toString().trim(),
                agente = agente(),
            )
            if (actual == null || actual.url != l.url || actual.epg != l.epg || actual.agente != l.agente) Datos.borrarCache(this, l.id)
            Almacen.guardarLista(this, l)
            dialogo.dismiss()
            refrescar()
            if (actual == null) abrir(l.id)
        }
    }
}
