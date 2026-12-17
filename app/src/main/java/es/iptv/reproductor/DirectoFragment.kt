package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Canales en directo por grupo, con logo, programa actual y progreso. */
class DirectoFragment : Fragment() {

    private lateinit var chips: ChipAdapter
    private lateinit var canales: CanalAdapter
    private lateinit var vacio: TextView
    private lateinit var reloj: TextView
    private var grupo = "*"
    private var visto = -1
    private val tiempo = Handler(Looper.getMainLooper())
    private val tic = object : Runnable {
        override fun run() {
            if (!isAdded) return
            reloj.text = Guia.hora(System.currentTimeMillis())
            canales.notifyItemRangeChanged(0, canales.itemCount)
            tiempo.postDelayed(this, 60000)
        }
    }

    private val ini get() = requireActivity() as InicioActivity

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View =
        inflater.inflate(R.layout.fragment_directo, container, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        val a = ini
        grupo = s?.getString("grupo") ?: "*"
        v.findViewById<TextView>(R.id.titulo).text = "Directo"
        vacio = v.findViewById(R.id.vacio)
        reloj = v.findViewById(R.id.reloj)
        chips = ChipAdapter { g -> grupo = g.id; pintar() }
        v.findViewById<RecyclerView>(R.id.chips).apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = chips
        }
        canales = CanalAdapter(a, a.lista, false, { pos -> reproducir(pos) }, { pos -> Orden.opcionesCanal(a, a.lista, canales.items[pos]) { if (isAdded) pintar() } })
        v.findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = canales
            itemAnimator = null
        }
        Carga.asegurar(a, a.lista, "tv") { if (isAdded) pintar() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("grupo", grupo)
    }

    override fun onResume() {
        super.onResume()
        if (Datos.tiene(ini.lista.id, "tv") && visto != Almacen.version) pintar()
        tic.run()
    }

    override fun onPause() {
        super.onPause()
        tiempo.removeCallbacks(tic)
    }

    private fun pintar() {
        val a = ini
        visto = Almacen.version
        val gs = listOf(Grupo("*", "Todos")) + Datos.gruposVisibles(a, a.lista.id, "tv")
        if (gs.none { it.id == grupo }) grupo = "*"
        chips.mostrar(gs, grupo)
        canales.mostrar(Datos.visibles(a, a.lista.id, "tv", grupo))
        vacio.visibility = if (canales.itemCount == 0) View.VISIBLE else View.GONE
    }

    private fun reproducir(pos: Int) {
        Datos.reproduccion = canales.items
        startActivity(Intent(requireContext(), PlayerActivity::class.java).putExtra("seccion", "tv").putExtra("indice", pos))
    }
}
