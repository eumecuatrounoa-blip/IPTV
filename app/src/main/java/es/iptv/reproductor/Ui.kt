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
    fun logo(img: ImageView, inicial: TextView, url: String, nombre: String, cartel: Boolean = false, fondoLogo: Int? = null) {
        val caja = img.parent as? View
        // Logo de canal: se recupera el recuadro normal (la fila puede venir reciclada de otro canal).
        if (!cartel && caja != null) {
            if (fondoLogo == null) caja.setBackgroundResource(R.drawable.logo_bg)
            caja.clipToOutline = true
        }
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
            if (cartel) transformations(coil.transform.RoundedCornersTransformation(img.context.dp(12).toFloat()))
            if (!cartel) allowHardware(false)   // para poder leer el color del borde del logo
            listener(
                onError = { _, _ -> inicial.visibility = View.VISIBLE },
                onSuccess = { _, r ->
                    if (!cartel && caja != null) {
                        val bmp = (r.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                        val borde = colorBorde(bmp)
                        if (borde != null) {
                            // El logo llena el alto del recuadro y a los lados su color de fondo se funde con el de la caja.
                            val fin = fondoLogo ?: androidx.core.content.ContextCompat.getColor(img.context, R.color.superficie2)
                            caja.background = android.graphics.drawable.GradientDrawable(
                                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                                intArrayOf(fin, borde, borde, borde, fin)
                            ).apply { cornerRadius = img.context.dp(12).toFloat() }
                            img.setPadding(0, 0, 0, 0)
                        } else img.setPadding(img.context.dp(6), img.context.dp(6), img.context.dp(6), img.context.dp(6))
                    }
                },
            )
        }
    }

    /**
     * Color de fondo del logo, leído en sus bordes izquierdo y derecho. null si el logo es transparente
     * por los lados o no tiene un color uniforme (entonces se deja el recuadro normal).
     */
    private fun colorBorde(b: android.graphics.Bitmap?): Int? {
        if (b == null || b.width < 8 || b.height < 8) return null
        var r = 0L; var g = 0L; var bl = 0L; var n = 0; var total = 0
        val paso = maxOf(1, b.height / 24)
        for (x in intArrayOf(1, b.width - 2)) {
            var y = 0
            while (y < b.height) {
                val p = b.getPixel(x, y)
                total++
                if (android.graphics.Color.alpha(p) > 200) {
                    r += android.graphics.Color.red(p); g += android.graphics.Color.green(p); bl += android.graphics.Color.blue(p); n++
                }
                y += paso
            }
        }
        if (n < total * 0.8) return null
        val c = android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
        // Uniforme: si los bordes varían mucho (una foto, un degradado), mejor no rellenar.
        var lejos = 0
        for (x in intArrayOf(1, b.width - 2)) {
            var y = 0
            while (y < b.height) {
                val p = b.getPixel(x, y)
                if (Math.abs(android.graphics.Color.red(p) - android.graphics.Color.red(c)) + Math.abs(android.graphics.Color.green(p) - android.graphics.Color.green(c)) + Math.abs(android.graphics.Color.blue(p) - android.graphics.Color.blue(c)) > 60) lejos++
                y += paso
            }
        }
        return if (lejos > total * 0.2) null else c
    }

    /** Agranda un poco lo que tiene el foco del mando. */
    /** Al recibir el foco, la tarjeta crece un poco y se eleva con sombra, como en las teles modernas. */
    private val suave = android.view.animation.DecelerateInterpolator()

    private val muelle = android.view.animation.OvershootInterpolator(0.8f)

    /**
     * Carteles como en Apple TV: esquinas redondeadas, y con el foco crecen con un pequeño rebote y se marcan
     * con un borde redondeado (sin sombra: con el tema claro se veía como un recuadro gris).
     */
    fun animarCartel(zona: View, cartel: View, escala: Float = 1.08f) {
        cartel.clipToOutline = true
        zona.outlineProvider = null
        // Sin el recuadro gris que Android pone por defecto al enfocar (tapaba las esquinas redondeadas).
        if (android.os.Build.VERSION.SDK_INT >= 26) zona.defaultFocusHighlightEnabled = false
        zona.setOnFocusChangeListener { x, foco ->
            x.translationZ = if (foco) 6f else 0f
            x.animate().scaleX(if (foco) escala else 1f).scaleY(if (foco) escala else 1f)
                .setInterpolator(if (foco) muelle else suave).setDuration(if (foco) 260 else 180).start()
        }
    }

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
        h.nombre.text = Logos.nombre(it.nombre)
        Ui.logo(h.logo, h.inicial, Logos.de(it), it.nombre)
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
        val cartel: View = v.findViewById(R.id.cartel)
        val logo: ImageView = v.findViewById(R.id.logo)
        val inicial: TextView = v.findViewById(R.id.inicial)
        val titulo: TextView = v.findViewById(R.id.titulo)
        val nota: TextView = v.findViewById(R.id.nota)
        val progreso: ProgressBar = v.findViewById(R.id.progreso)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val h = VH(LayoutInflater.from(parent.context).inflate(R.layout.item_poster, parent, false))
        Ui.animarCartel(h.zona, h.cartel)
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
