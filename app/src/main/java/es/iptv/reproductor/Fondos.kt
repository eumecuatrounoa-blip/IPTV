package es.iptv.reproductor

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Imágenes panorámicas (fondos) de películas y series para las tarjetas horizontales.
 * - Series: el servidor Xtream las da en la lista (backdrop_path), se guardan al descargarla.
 * - Películas: se piden una a una (get_vod_info) a medida que aparecen en pantalla, y se guardan.
 * Se guardan en un archivo por lista para no volver a pedirlas. "" = no tiene fondo.
 */
object Fondos {
    private var ctx: Context? = null
    private val mapa = ConcurrentHashMap<String, String>()
    private val cargadas = ConcurrentHashMap.newKeySet<String>()
    private val pedidas = ConcurrentHashMap.newKeySet<String>()
    private val hilos = Executors.newFixedThreadPool(2)
    private val principal = Handler(Looper.getMainLooper())
    @Volatile private var pendienteGuardar = false

    fun iniciar(c: Context) { ctx = c.applicationContext }

    private fun archivo(lista: String) = File(ctx!!.filesDir, "fondos_$lista.json")

    private fun cargarLista(lista: String) {
        if (!cargadas.add(lista) || ctx == null) return
        try {
            val f = archivo(lista)
            if (f.exists()) {
                val o = JSONObject(f.readText())
                o.keys().forEach { k -> mapa.putIfAbsent("$lista|$k", o.optString(k)) }
            }
        } catch (e: Exception) { }
    }

    private fun guardarLuego(lista: String) {
        if (pendienteGuardar || ctx == null) return
        pendienteGuardar = true
        principal.postDelayed({
            pendienteGuardar = false
            hilos.execute {
                try {
                    val o = JSONObject()
                    val pre = "$lista|"
                    mapa.forEach { (k, v) -> if (k.startsWith(pre)) o.put(k.removePrefix(pre), v) }
                    archivo(lista).writeText(o.toString())
                } catch (e: Exception) { }
            }
        }, 3000)
    }

    /** Fondos que llegan con la lista (series). */
    fun ponerVarios(lista: String, sec: String, fondos: Map<String, String>) {
        if (fondos.isEmpty()) return
        cargarLista(lista)
        fondos.forEach { (id, url) -> mapa["$lista|$sec:$id"] = url }
        guardarLuego(lista)
    }

    /**
     * El fondo si ya se conoce (null si aún no). Si no se conoce y es una película de una cuenta Xtream,
     * se pide al servidor y se avisa con [alLlegar] (en el hilo principal) cuando llega.
     */
    fun de(l: Lista, sec: String, id: String, alLlegar: (String) -> Unit): String? {
        cargarLista(l.id)
        val clave = "${l.id}|$sec:$id"
        mapa[clave]?.let { return it }
        if (l.tipo != "xtream" || sec != "pelis" || !pedidas.add(clave)) return null
        hilos.execute {
            val url = try {
                val o = JSONObject(Fuente.leer(Fuente.api(l, "get_vod_info", "&vod_id=$id"), Fuente.agente(l)))
                primera(o.optJSONObject("info")?.opt("backdrop_path"))
            } catch (e: Exception) { null }
            if (url != null) {
                mapa[clave] = url
                guardarLuego(l.id)
                principal.post { alLlegar(url) }
            } else pedidas.remove(clave)   // error de red: se reintentará la próxima vez
        }
        return null
    }

    /** backdrop_path puede venir como lista o como texto; "" si no hay. */
    fun primera(v: Any?): String = when (v) {
        is org.json.JSONArray -> (0 until v.length()).map { v.optString(it) }.firstOrNull { it.startsWith("http") } ?: ""
        is String -> if (v.startsWith("http")) v else ""
        else -> ""
    }
}
