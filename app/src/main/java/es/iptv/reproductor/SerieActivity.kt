package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Ficha de una serie: cartel, datos, sinopsis y episodios por temporada. Al acabar uno sigue el siguiente. */
class SerieActivity : AppCompatActivity() {

    private var episodios: List<Item> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val l = Almacen.lista(this, intent.getStringExtra("lista")) ?: run { finish(); return }
        val serieId = intent.getStringExtra("serie") ?: run { finish(); return }
        setContentView(R.layout.activity_serie)
        val nombre = intent.getStringExtra("nombre") ?: "Serie"
        findViewById<TextView>(R.id.titulo).text = nombre
        val logo = findViewById<ImageView>(R.id.logo)
        val inicial = findViewById<TextView>(R.id.inicial)
        val datos = findViewById<TextView>(R.id.datos)
        val sinopsis = findViewById<TextView>(R.id.sinopsis)
        Ui.logo(logo, inicial, intent.getStringExtra("portada") ?: "", nombre, cartel = true)

        val adaptador = FilaAdapter({ _, f ->
            val i = episodios.indexOfFirst { it.id == f.id }
            if (i >= 0) {
                Datos.reproduccion = episodios
                startActivity(Intent(this, PlayerActivity::class.java).putExtra("seccion", "episodio").putExtra("indice", i))
            }
        })
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@SerieActivity)
            adapter = adaptador
        }

        val espera = Dialogos.progreso(this, "Cargando episodios…")
        Thread {
            try {
                val ficha = Fuente.serie(l, serieId)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    if (ficha.portada.isNotBlank()) Ui.logo(logo, inicial, ficha.portada, nombre, cartel = true)
                    datos.text = ficha.datos
                    datos.visibility = if (ficha.datos.isBlank()) View.GONE else View.VISIBLE
                    sinopsis.text = ficha.sinopsis
                    sinopsis.visibility = if (ficha.sinopsis.isBlank()) View.GONE else View.VISIBLE
                    episodios = ficha.temporadas.flatMap { it.episodios }
                    val filas = mutableListOf<Fila>()
                    ficha.temporadas.forEach { t ->
                        filas.add(Fila("t:" + t.numero, "Temporada " + t.numero, Secciones.unidades("x", t.episodios.size).replace("canales", "episodios").replace("canal", "episodio"), cabecera = true))
                        t.episodios.forEach { e -> filas.add(Fila(e.id, e.nombre)) }
                    }
                    adaptador.mostrar(filas)
                    if (filas.isEmpty()) Dialogos.error(this, "Sin episodios", "Esta serie no tiene episodios disponibles.")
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
}
