package es.iptv.reproductor

import androidx.core.content.ContextCompat
import android.app.Activity
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

object Ui {
    /** Logo o cartel por enlace; si no hay o falla, las iniciales del nombre. */
    fun logo(img: ImageView, inicial: TextView, url: String, nombre: String, cartel: Boolean = false) {
        inicial.text = if (cartel) nombre else nombre.split(" ", ".", "-").filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.take(1).uppercase() }
        if (url.isBlank() || !url.startsWith("http")) {
            img.setImageDrawable(null)
            inicial.visibility = View.VISIBLE
            return
        }
        inicial.visibility = View.GONE
        img.load(url) {
            crossfade(true)
            listener(onError = { _, _ -> inicial.visibility = View.VISIBLE })
        }
    }

    /** Agranda un poco lo que tiene el foco del mando. */
    /** Al recibir el foco, la tarjeta crece un poco y se eleva con sombra, como en las teles modernas. */
    private val suave = android.view.animation.DecelerateInterpolator()

    fun zoomAlFoco(v: View, escala: Float = 1.05f) {
        if (escala == 1f) return   // filas: el foco se ve por el fondo y el borde, sin animación
        // Sin sombra (pesa en la Fire TV), pero con elevación para dibujarse por encima de las vecinas.
        v.outlineProvider = null
        v.setOnFocusChangeListener { x, foco ->
            x.translationZ = if (foco) 4f else 0f
            x.animate().scaleX(if (foco) escala else 1f).scaleY(if (foco) escala else 1f)
                .setInterpolator(suave).setDuration(140).start()
        }
    }

    private var inter: android.graphics.Typeface? = null
    /** La tipografía de la app (Inter), también para Android 7 o anterior. */
    fun fuente(c: Context): android.graphics.Typeface? {
        if (inter == null) inter = try { androidx.core.content.res.ResourcesCompat.getFont(c, R.font.inter) } catch (e: Exception) { null }
        return inter
    }

    fun esTactil(c: Context) = c.packageManager.hasSystemFeature("android.hardware.touchscreen")
}

object Carga {
    /** Usa la copia guardada o descarga la sección; después llama a [despues]. */
    fun asegurar(a: Activity, l: Lista, sec: String, despues: () -> Unit) {
        // Si ya está en memoria no se espera a nada (otra carga en segundo plano podría tener el cerrojo).
        if (Datos.tiene(l.id, sec) || Datos.cargar(a, l.id, sec)) despues() else Dialogos.descargar(a, l, sec, despues)
    }
}

/** Fila horizontal de grupos ("chips"). */
class ChipAdapter(private val alElegir: (Grupo) -> Unit) : RecyclerView.Adapter<ChipAdapter.VH>() {
    var grupos: List<Grupo> = emptyList()
        private set
    var elegido = "*"
        private set

    init { setHasStableIds(true) }

    fun mostrar(g: List<Grupo>, sel: String) {
        grupos = g
        elegido = sel
        notifyDataSetChanged()
    }

    class VH(val t: TextView) : RecyclerView.ViewHolder(t)

    override fun getItemId(position: Int) = position.toLong()
    override fun getItemCount() = grupos.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_chip, parent, false) as TextView)

    override fun onBindViewHolder(h: VH, position: Int) {
        val g = grupos[position]
        h.t.text = g.nombre
        h.t.isSelected = g.id == elegido
        h.t.setTypeface(Ui.fuente(h.t.context), if (g.id == elegido) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        h.t.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p == RecyclerView.NO_POSITION) return@setOnClickListener
            elegido = grupos[p].id
            notifyDataSetChanged()
            alElegir(grupos[p])
        }
    }
}

/** Canales con logo, número, programa actual con su progreso y el siguiente. */
class CanalAdapter(
    private val act: Activity,
    private val lista: Lista,
    private val compacto: Boolean,
    private val alPulsar: (Int) -> Unit,
    private val alMantener: ((Int) -> Unit)? = null,
) : RecyclerView.Adapter<CanalAdapter.VH>() {

    var items: List<Item> = emptyList()
        private set
    var marcado = -1
    private val pedidos = HashSet<String>()
    private val ancho = act.resources.configuration.screenWidthDp >= 600

    fun mostrar(l: List<Item>) {
        items = l
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val zona: View = v.findViewById(R.id.zona)
        val logo: ImageView = v.findViewById(R.id.logo)
        val inicial: TextView = v.findViewById(R.id.inicial)
        val num: TextView = v.findViewById(R.id.num)
        val nombre: TextView = v.findViewById(R.id.nombre)
        val ahora: TextView = v.findViewById(R.id.ahora)
        val barra: ProgressBar = v.findViewById(R.id.barra)
        val bloqueSig: View = v.findViewById(R.id.bloque_sig)
        val siguiente: TextView = v.findViewById(R.id.siguiente)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val h = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_canal, parent, false))
        Ui.zoomAlFoco(h.zona, 1f)
        h.bloqueSig.visibility = if (ancho && !compacto) View.VISIBLE else View.GONE
        if (compacto) h.ahora.maxLines = 1
        return h
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val it = items[position]
        h.num.text = (position + 1).toString()
        h.nombre.text = it.nombre
        Ui.logo(h.logo, h.inicial, it.logo, it.nombre)
        h.zona.isSelected = position == marcado
        val ps = Guia.rapida(lista, it)
        if (ps == null) {
            h.ahora.text = "Cargando programación…"
            h.barra.visibility = View.INVISIBLE
            h.siguiente.text = ""
            pedir(it)
        } else {
            val a = Guia.actual(ps)
            val s = Guia.siguiente(ps)
            h.ahora.text = a?.titulo ?: if (Guia.disponible(lista)) "Sin información de programación" else ""
            h.ahora.setTextColor(ContextCompat.getColor(act, if (a != null) R.color.texto else R.color.suave))
            h.barra.visibility = if (a != null) View.VISIBLE else View.INVISIBLE
            h.barra.progress = if (a != null) Guia.progreso(a) else 0
            h.siguiente.text = if (s != null) Guia.hora(s.inicio) + "  " + s.titulo else "—"
        }
        h.zona.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) alPulsar(p)
        }
        h.zona.setOnLongClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION && alMantener != null) { alMantener.invoke(p); true } else false
        }
    }

    private fun pedir(it: Item) {
        if (!Guia.disponible(lista) || !pedidos.add(it.id)) return
        Guia.hilos.execute {
            Guia.de(act, lista, it)
            act.runOnUiThread {
                if (act.isDestroyed) return@runOnUiThread
                val i = items.indexOf(it)
                if (i >= 0) notifyItemChanged(i)
            }
        }
    }
}

/** Carteles de películas o series. */
class PosterAdapter(private val alPulsar: (Item) -> Unit) : RecyclerView.Adapter<PosterAdapter.VH>() {
    var items: List<Item> = emptyList()
        private set
    /** Solo en "Seguir viendo": parte vista de cada elemento (0 a 1). */
    var progreso: Map<String, Float> = emptyMap()

    fun mostrar(l: List<Item>) {
        items = l
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val zona: View = v.findViewById(R.id.zona)
        val logo: ImageView = v.findViewById(R.id.logo)
        val inicial: TextView = v.findViewById(R.id.inicial)
        val titulo: TextView = v.findViewById(R.id.titulo)
        val nota: TextView = v.findViewById(R.id.nota)
        val progreso: ProgressBar = v.findViewById(R.id.progreso)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val h = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_poster, parent, false))
        Ui.zoomAlFoco(h.zona, 1.08f)
        return h
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val it = items[position]
        h.titulo.text = it.nombre
        Ui.logo(h.logo, h.inicial, it.logo, it.nombre, cartel = true)
        h.nota.visibility = if (it.nota > 0f) View.VISIBLE else View.GONE
        h.nota.text = "★ " + String.format("%.1f", it.nota)
        val visto = progreso[it.id]
        h.progreso.visibility = if (visto != null) View.VISIBLE else View.GONE
        h.progreso.progress = ((visto ?: 0f) * 1000).toInt()
        h.zona.setOnClickListener {
            val p = h.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) alPulsar(items[p])
        }
    }
}
