package es.iptv.reproductor

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** Películas o series en cuadrícula de carteles, por grupo. */
class VodFragment : Fragment() {

    companion object {
        fun nuevo(sec: String) = VodFragment().apply { arguments = Bundle().apply { putString("sec", sec) } }
    }

    private lateinit var sec: String
    private lateinit var chips: ChipAdapter
    private lateinit var carteles: PosterAdapter
    private lateinit var vacio: TextView
    private var grupo = "*"
    private var visto = -1

    private val ini get() = requireActivity() as InicioActivity

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, s: Bundle?): View =
        inflater.inflate(R.layout.fragment_vod, container, false)

    override fun onViewCreated(v: View, s: Bundle?) {
        val a = ini
        sec = arguments?.getString("sec") ?: "pelis"
        grupo = s?.getString("grupo") ?: "*"
        v.findViewById<TextView>(R.id.titulo).text = Secciones.titulo(sec)
        vacio = v.findViewById(R.id.vacio)
        chips = ChipAdapter { g -> grupo = g.id; pintar() }
        v.findViewById<RecyclerView>(R.id.chips).apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = chips
        }
        carteles = PosterAdapter { item -> abrir(item) }
        val rejilla = v.findViewById<RecyclerView>(R.id.lista)
        val lm = GridLayoutManager(context, 3)
        rejilla.layoutManager = lm
        rejilla.adapter = carteles
        rejilla.post { if (isAdded) lm.spanCount = maxOf(2, rejilla.width / requireContext().dp(136)) }
        Carga.asegurar(a, a.lista, sec) { if (isAdded) pintar() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("grupo", grupo)
    }

    override fun onResume() {
        super.onResume()
        if (::sec.isInitialized && Datos.tiene(ini.lista.id, sec) && visto != Almacen.version) pintar()
    }

    private fun pintar() {
        val a = ini
        visto = Almacen.version
        val gs = listOf(Grupo("*", "Todas")) + Datos.gruposVisibles(a, a.lista.id, sec)
        if (gs.none { it.id == grupo }) grupo = "*"
        chips.mostrar(gs, grupo)
        carteles.mostrar(Datos.visibles(a, a.lista.id, sec, grupo))
        vacio.visibility = if (carteles.itemCount == 0) View.VISIBLE else View.GONE
    }

    private fun abrir(item: Item) {
        val a = ini
        if (sec == "series") {
            startActivity(
                Intent(a, SerieActivity::class.java)
                    .putExtra("lista", a.lista.id).putExtra("serie", item.id)
                    .putExtra("nombre", item.nombre).putExtra("portada", item.logo)
            )
        } else {
            Datos.reproduccion = listOf(item)
            startActivity(Intent(a, PlayerActivity::class.java).putExtra("seccion", "pelis").putExtra("indice", 0))
        }
    }
}
