package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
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
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_listas)
        vacio = findViewById(R.id.vacio)
        adaptador = FilaAdapter({ _, f -> abrir(f.id) }, { f -> opciones(f.id) })
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = adaptador
        }
        findViewById<Button>(R.id.anadir).setOnClickListener { anadir() }
    }

    override fun onResume() {
        super.onResume()
        refrescar()
    }

    private fun refrescar() {
        val ls = Almacen.listas(this)
        adaptador.mostrar(ls.map {
            val sub = if (it.tipo == "m3u") "Lista M3U" + (if (it.epg.isNotBlank()) " · con guía" else "") else it.usuario + " · " + it.servidor
            Fila(it.id, it.nombre, sub)
        })
        vacio.visibility = if (ls.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun anadir() {
        AlertDialog.Builder(this).setTitle("Añadir lista")
            .setItems(arrayOf("Cuenta Xtream (usuario y contraseña)", "Lista M3U (enlace)", "TDT España (canales gratis)")) { _, i ->
                when (i) {
                    0 -> editarXtream(null)
                    1 -> editarM3u(null)
                    2 -> {
                        val l = Lista(UUID.randomUUID().toString(), "TDT España", "m3u", url = Almacen.TDT_LISTA, epg = Almacen.TDT_GUIA)
                        Almacen.guardarLista(this, l)
                        refrescar()
                        abrir(l.id)
                    }
                }
            }.show()
    }

    private fun abrir(id: String) {
        val l = Almacen.lista(this, id) ?: return
        startActivity(Intent(this, InicioActivity::class.java).putExtra("lista", l.id))
    }

    private fun opciones(id: String) {
        val l = Almacen.lista(this, id) ?: return
        AlertDialog.Builder(this).setTitle(l.nombre)
            .setItems(arrayOf("Abrir", "Editar datos", "Actualizar (descargar de nuevo)", "Eliminar lista")) { _, i ->
                when (i) {
                    0 -> abrir(id)
                    1 -> if (l.tipo == "m3u") editarM3u(l) else editarXtream(l)
                    2 -> { Datos.borrarCache(this, id); abrir(id) }
                    3 -> AlertDialog.Builder(this).setTitle("¿Eliminar «${l.nombre}»?")
                        .setMessage("Se borrará también lo que tenías oculto en esta lista.")
                        .setPositiveButton("Eliminar") { _, _ -> Almacen.borrarLista(this, id); refrescar() }
                        .setNegativeButton("Cancelar", null).show()
                }
            }.show()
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
            )
            if (actual == null || actual.servidor != l.servidor || actual.usuario != l.usuario || actual.clave != l.clave) {
                Datos.borrarCache(this, l.id)
            }
            Almacen.guardarLista(this, l)
            dialogo.dismiss()
            refrescar()
            if (actual == null) abrir(l.id)
        }
    }

    private fun editarM3u(actual: Lista?) {
        val v = layoutInflater.inflate(R.layout.dialog_m3u, null)
        val nombre = v.findViewById<EditText>(R.id.e_nombre)
        val url = v.findViewById<EditText>(R.id.e_url)
        val epg = v.findViewById<EditText>(R.id.e_epg)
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
            )
            if (actual == null || actual.url != l.url || actual.epg != l.epg) Datos.borrarCache(this, l.id)
            Almacen.guardarLista(this, l)
            dialogo.dismiss()
            refrescar()
            if (actual == null) abrir(l.id)
        }
    }
}
