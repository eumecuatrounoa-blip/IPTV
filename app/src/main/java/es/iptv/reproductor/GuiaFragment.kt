package es.iptv.reproductor

import androidx.core.content.ContextCompat
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MEDIA_HORA = 30 * 60000L
private const val VENTANA = 3 * 3600000L

/** Guía en rejilla: canales en filas y 3 horas en columnas. */
class GuiaFragment : Fragment() {

    private lateinit var chips: ChipAdapter
    private lateinit var filas: FilasGuiaAdapter
    private lateinit var regla: FrameLayout
    private lateinit var dia: TextView
    private lateinit var vacio: TextView
    private var grupo = "*"
    private var inicio = 0L
    private var visto = -1

    private val ini get() = requireActivity() as InicioActivity

    private fun ventanaAhora(): Long = (System.currentTimeMillis() / MEDIA_HORA) * MEDIA_HORA - MEDIA_HORA

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View =
        inflater.inflate(R.layout.fragment_guia, container, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        val a = ini
        grupo = s?.getString("grupo") ?: "*"
        inicio = s?.getLong("inicio") ?: ventanaAhora()
        v.findViewById<TextView>(R.id.titulo).text = "Guía TV"
        regla = v.findViewById(R.id.regla)
        dia = v.findViewById(R.id.dia)
        vacio = v.findViewById(R.id.vacio)
        v.findViewById<Button>(R.id.antes).setOnClickListener {
            inicio = maxOf(ventanaAhora(), inicio - 3600000L); refrescar()
        }
        v.findViewById<Button>(R.id.ahora).setOnClickListener { inicio = ventanaAhora(); refrescar() }
        v.findViewById<Button>(R.id.despues).setOnClickListener {
            inicio = minOf(ventanaAhora() + 30 * 3600000L, inicio + 3600000L); refrescar()
        }
        chips = ChipAdapter { g -> grupo = g.id; pintar() }
        v.findViewById<RecyclerView>(R.id.chips).apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = chips
        }
        filas = FilasGuiaAdapter(a, a.lista) { pos -> reproducir(pos) }
        v.findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = filas
            itemAnimator = null
        }
        Carga.asegurar(a, a.lista, "tv") { if (isAdded) pintar() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("grupo", grupo)
        outState.putLong("inicio", inicio)
    }

    override fun onResume() {
        super.onResume()
        if (Datos.tiene(ini.lista.id, "tv") && visto != Almacen.version) pintar()
    }

    private fun pintar() {
        val a = ini
        visto = Almacen.version
        val gs = listOf(Grupo("*", "Todos")) + Datos.gruposVisibles(a, a.lista.id, "tv")
        if (gs.none { it.id == grupo }) grupo = "*"
        chips.mostrar(gs, grupo)
        filas.items = Datos.visibles(a, a.lista.id, "tv", grupo)
        vacio.visibility = if (filas.items.isEmpty()) View.VISIBLE else View.GONE
        if (!Guia.disponible(a.lista)) {
            vacio.text = "Esta lista no tiene guía de programación."
            vacio.visibility = View.VISIBLE
        }
        refrescar()
    }

    private fun refrescar() {
        filas.inicio = inicio
        filas.notifyDataSetChanged()
        dia.text = SimpleDateFormat("EEE d", Locale("es", "ES")).format(Date(inicio)).replaceFirstChar { it.uppercase() }
        regla.post {
            if (!isAdded) return@post
            regla.removeAllViews()
            val w = regla.width
            for (k in 0 until 6) {
                val t = TextView(requireContext())
                t.text = Guia.hora(inicio + k * MEDIA_HORA)
                t.setTextColor(ContextCompat.getColor(requireContext(), R.color.suave))
                t.textSize = 12f
                t.gravity = Gravity.CENTER_VERTICAL
                regla.addView(t, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                    leftMargin = w * k / 6 + requireContext().dp(4)
                })
            }
        }
    }

    private fun reproducir(pos: Int) {
        Datos.reproduccion = filas.items
        startActivity(Intent(requireContext(), PlayerActivity::class.java).putExtra("seccion", "tv").putExtra("indice", pos))
    }
}

/** Una fila por canal: su logo y los programas como bloques proporcionales a su duración. */
class FilasGuiaAdapter(
    private val act: Activity,
    private val lista: Lista,
    private val alVerAhora: (Int) -> Unit,
) : RecyclerView.Adapter<FilasGuiaAdapter.VH>() {

    var items: List<Item> = emptyList()
    var inicio = 0L
    private val pedidos = HashSet<String>()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val logo: ImageView = v.findViewById(R.id.logo)
        val inicial: TextView = v.findViewById(R.id.inicial)
        val nombre: TextView = v.findViewById(R.id.nombre)
        val franja: FrameLayout = v.findViewById(R.id.franja)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_guia_fila, parent, false))

    override fun onBindViewHolder(h: VH, position: Int) {
        val it = items[position]
        h.nombre.text = Logos.nombre(it.nombre)
        Ui.logo(h.logo, h.inicial, Logos.de(it), it.nombre)
        h.franja.tag = it.id
        val ps = Guia.rapida(lista, it)
        if (ps == null) {
            h.franja.removeAllViews()
            h.franja.addView(bloque("Cargando…", false, null).apply { isFocusable = false },
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            pedir(it)
        } else {
            h.franja.post { if (h.franja.tag == it.id) dibujar(h.franja, it, ps, h.bindingAdapterPosition) }
        }
    }

    private fun bloque(texto: CharSequence, ahora: Boolean, alPulsar: (() -> Unit)?): TextView =
        TextView(act).apply {
            text = texto
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            textSize = 13f
            setTextColor(ContextCompat.getColorStateList(act, R.color.texto_pastilla)!!)
            setPadding(act.dp(8), act.dp(4), act.dp(8), act.dp(4))
            gravity = Gravity.CENTER_VERTICAL
            background = act.getDrawable(R.drawable.programa_bg)
            isSelected = ahora
            isFocusable = true
            isClickable = true
            if (alPulsar != null) setOnClickListener { alPulsar() }
        }

    private fun dibujar(fr: FrameLayout, item: Item, ps: List<Programa>, pos: Int) {
        fr.removeAllViews()
        val w = fr.width
        if (w <= 0) return
        val fin = inicio + VENTANA
        val ahora = System.currentTimeMillis()
        val visibles = ps.filter { it.fin > inicio && it.inicio < fin }
        if (visibles.isEmpty()) {
            fr.addView(bloque("Sin información", false) { alVerAhora(pos) },
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            return
        }
        visibles.forEach { p ->
            val x0 = maxOf(p.inicio, inicio)
            val x1 = minOf(p.fin, fin)
            val izq = ((x0 - inicio) * w / VENTANA).toInt()
            val ancho = (((x1 - x0) * w / VENTANA).toInt() - act.dp(3)).coerceAtLeast(act.dp(6))
            val enEmision = p.inicio <= ahora && p.fin > ahora
            val texto = if (ancho > act.dp(70)) p.titulo + "\n" + Guia.hora(p.inicio) else p.titulo
            val b = bloque(texto, enEmision) { if (enEmision) alVerAhora(pos) else Dialogos.programa(act, item.nombre, p) }
            fr.addView(b, FrameLayout.LayoutParams(ancho, FrameLayout.LayoutParams.MATCH_PARENT).apply { leftMargin = izq })
        }
        if (ahora in inicio until fin) {
            val linea = View(act).apply { setBackgroundColor(ContextCompat.getColor(act, R.color.directo)) }
            fr.addView(linea, FrameLayout.LayoutParams(act.dp(2), FrameLayout.LayoutParams.MATCH_PARENT).apply {
                leftMargin = ((ahora - inicio) * w / VENTANA).toInt()
            })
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
