package es.iptv.reproductor

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView

data class Fila(
    val id: String,
    val titulo: String,
    var subtitulo: String? = null,
    var oculto: Boolean = false,
    var estado: String? = null,
    val cabecera: Boolean = false,
    /** Estado en rojo sin atenuar la fila (p. ej. una lista caducada o a punto de caducar). */
    var alerta: Boolean = false,
)

/** Lista sencilla que se maneja igual con el dedo que con el mando. */
class FilaAdapter(
    private val alPulsar: (Int, Fila) -> Unit,
    private val alOpciones: ((Fila) -> Unit)? = null,
    private val textoOpciones: String = "Opciones",
) : RecyclerView.Adapter<FilaAdapter.VH>() {

    val items = mutableListOf<Fila>()
    var mostrarOpciones = true
    /** Se llama al mostrar cada fila (para cargar la guía poco a poco). */
    var alMostrar: ((Fila) -> Unit)? = null

    fun mostrar(nuevas: List<Fila>) {
        items.clear()
        items.addAll(nuevas)
        notifyDataSetChanged()
    }

    fun cambiarSubtitulo(id: String, texto: String) {
        val i = items.indexOfFirst { it.id == id }
        if (i >= 0 && items[i].subtitulo != texto) {
            items[i].subtitulo = texto
            notifyItemChanged(i)
        }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val zona: View = v.findViewById(R.id.zona)
        val titulo: TextView = v.findViewById(R.id.titulo)
        val subtitulo: TextView = v.findViewById(R.id.subtitulo)
        val estado: TextView = v.findViewById(R.id.estado)
        val opciones: Button = v.findViewById(R.id.opciones)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_fila, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val f = items[position]
        h.titulo.text = f.titulo
        h.titulo.textSize = if (f.cabecera) 19f else 17f
        h.subtitulo.text = f.subtitulo ?: ""
        h.subtitulo.visibility = if (f.subtitulo.isNullOrEmpty()) View.GONE else View.VISIBLE
        h.estado.visibility = if (f.estado == null) View.GONE else View.VISIBLE
        h.estado.text = f.estado ?: ""
        h.estado.setTextColor(if (f.oculto || f.alerta) 0xFFFF6B5E.toInt() else 0xFF34C759.toInt())
        h.titulo.alpha = if (f.oculto) 0.45f else 1f
        h.subtitulo.alpha = if (f.oculto) 0.45f else 1f
        h.zona.isFocusable = !f.cabecera
        h.zona.isClickable = !f.cabecera
        h.zona.background = if (f.cabecera) null else h.zona.context.getDrawable(R.drawable.fila_bg)
        h.zona.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION && !items[p].cabecera) alPulsar(p, items[p])
        }
        val conOpciones = alOpciones != null && mostrarOpciones && !f.cabecera
        h.opciones.visibility = if (conOpciones) View.VISIBLE else View.GONE
        h.opciones.text = textoOpciones
        h.opciones.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) alOpciones?.invoke(items[p])
        }
        alMostrar?.invoke(f)
    }
}

object Dialogos {
    fun progreso(a: Activity, texto: String): AlertDialog {
        val pad = (20 * a.resources.displayMetrics.density).toInt()
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(pad, pad, pad, pad)
            addView(ProgressBar(a))
            addView(TextView(a).apply { text = texto; textSize = 16f; setPadding(pad, 0, 0, 0) })
        }
        return AlertDialog.Builder(a).setView(caja).setCancelable(false).show()
    }

    fun error(a: Activity, titulo: String, mensaje: String?) {
        if (a.isFinishing || a.isDestroyed) return
        AlertDialog.Builder(a).setTitle(titulo).setMessage(mensaje ?: "Error desconocido")
            .setPositiveButton("Aceptar", null).show()
    }

    /** Descarga una sección de la lista en segundo plano y llama a [despues] al acabar bien. */
    fun descargar(a: Activity, l: Lista, sec: String, despues: () -> Unit) {
        val espera = progreso(a, "Cargando " + Secciones.titulo(sec).lowercase() + "…")
        Thread {
            try {
                val c = Fuente.descargar(l, sec)
                if (l.tipo == "m3u" && l.epg.isBlank() && !c.epg.isNullOrBlank()) {
                    Almacen.guardarLista(a, l.copy(epg = c.epg))
                }
                Datos.guardar(a, l.id, sec, c.grupos, c.items)
                a.runOnUiThread {
                    if (a.isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    despues()
                }
            } catch (e: Exception) {
                a.runOnUiThread {
                    if (a.isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    error(a, "No se pudo cargar", e.message)
                }
            }
        }.start()
    }

    /**
     * Ventana con una lista de opciones. Cada opción es un botón propio: con el mando, la marcada
     * se pinta en azul (las listas de Android de serie apenas la distinguen en la tele).
     */
    fun menu(a: Activity, titulo: String, opciones: List<String>, alElegir: (Int) -> Unit): AlertDialog {
        val pad = (8 * a.resources.displayMetrics.density).toInt()
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val desplazable = android.widget.ScrollView(a).apply { addView(caja) }
        var dialogo: AlertDialog? = null
        opciones.forEachIndexed { i, texto ->
            val v = a.layoutInflater.inflate(R.layout.item_opcion, caja, false) as TextView
            v.text = texto
            v.setOnClickListener { dialogo?.dismiss(); alElegir(i) }
            caja.addView(v)
        }
        val d = AlertDialog.Builder(a).setTitle(titulo).setView(desplazable).setNegativeButton("Cerrar", null).create()
        dialogo = d
        d.setOnShowListener { caja.getChildAt(0)?.requestFocus() }
        d.show()
        return d
    }

    /** Ficha de un programa: horario, canal y descripción. */
    fun programa(a: Activity, canal: String, p: Programa) {
        if (a.isFinishing || a.isDestroyed) return
        AlertDialog.Builder(a).setTitle(p.titulo)
            .setMessage(canal + "\n" + Guia.hora(p.inicio) + " – " + Guia.hora(p.fin) + "\n\n" + p.desc.ifEmpty { "Sin descripción." })
            .setPositiveButton("Cerrar", null).show()
    }

    /** Programación de un canal: lista de horas y títulos; al tocar uno, su descripción. */
    fun guia(a: Activity, l: Lista, item: Item) {
        val espera = progreso(a, "Cargando guía…")
        Guia.hilos.execute {
            val ps = Guia.de(a, l, item)
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                espera.dismiss()
                if (ps.isEmpty()) {
                    error(a, item.nombre, "No hay guía de programación para este canal.")
                    return@runOnUiThread
                }
                val lineas = ps.map { Guia.hora(it.inicio) + "–" + Guia.hora(it.fin) + "   " + it.titulo }
                menu(a, item.nombre, lineas) { i -> programa(a, item.nombre, ps[i]) }
            }
        }
    }
}
