package es.iptv.reproductor

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Una lista: cuenta Xtream (servidor, usuario, clave) o lista M3U (url y guía EPG opcional).
 * tipo: "xtream" o "m3u".
 */
data class Lista(
    val id: String,
    val nombre: String,
    val tipo: String = "xtream",
    val servidor: String = "",
    val usuario: String = "",
    val clave: String = "",
    val formato: String = "ts",
    val url: String = "",
    val epg: String = "",
    /** Cómo se identifica la app ante el servidor (User-Agent). Vacío: el de la app. */
    val agente: String = "",
)

data class Grupo(val id: String, val nombre: String)

/** Un canal, película, serie o episodio. url: enlace directo (M3U). epg: id de la guía. ext: extensión (VOD). */
data class Item(
    val id: String,
    val nombre: String,
    val grupoId: String,
    val url: String = "",
    val epg: String = "",
    val ext: String = "",
    val logo: String = "",
    /** Calificación de 0 a 10 (películas y series de Xtream). 0 = sin nota. */
    val nota: Float = 0f,
)

/** Secciones: "tv", "pelis", "series". Para reproducir episodios se usa "episodio". */
object Secciones {
    fun titulo(sec: String) = when (sec) { "pelis" -> "Películas"; "series" -> "Series"; else -> "TV en directo" }
    fun todos(sec: String) = when (sec) { "pelis" -> "Todas las películas"; "series" -> "Todas las series"; else -> "Todos los canales" }
    fun unidades(sec: String, n: Int) = "$n " + when (sec) {
        "pelis" -> if (n == 1) "película" else "películas"
        "series" -> if (n == 1) "serie" else "series"
        else -> if (n == 1) "canal" else "canales"
    }
}

/** Listas guardadas y lo que está oculto, en las preferencias del dispositivo. */
object Almacen {
    /** Sube cada vez que cambia lo oculto o se descarga algo: las pantallas saben si deben repintarse. */
    @Volatile var version = 0

    private fun p(c: Context) = c.getSharedPreferences("iptv", Context.MODE_PRIVATE)

    fun listas(c: Context): MutableList<Lista> {
        val a = JSONArray(p(c).getString("listas", "[]") ?: "[]")
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Lista(
                o.getString("id"), o.optString("nombre"), o.optString("tipo", "xtream"),
                o.optString("servidor"), o.optString("usuario"), o.optString("clave"),
                o.optString("formato", "ts"), o.optString("url"), o.optString("epg"), o.optString("agente"),
            )
        }.toMutableList()
    }

    fun lista(c: Context, id: String?): Lista? = listas(c).find { it.id == id }

    private fun guardarListas(c: Context, ls: List<Lista>) {
        val a = JSONArray()
        ls.forEach {
            a.put(
                JSONObject().put("id", it.id).put("nombre", it.nombre).put("tipo", it.tipo)
                    .put("servidor", it.servidor).put("usuario", it.usuario).put("clave", it.clave)
                    .put("formato", it.formato).put("url", it.url).put("epg", it.epg).put("agente", it.agente)
            )
        }
        p(c).edit().putString("listas", a.toString()).apply()
    }

    fun guardarLista(c: Context, l: Lista) {
        val ls = listas(c)
        val i = ls.indexOfFirst { it.id == l.id }
        if (i >= 0) ls[i] = l else ls.add(l)
        guardarListas(c, ls)
    }

    fun borrarLista(c: Context, id: String) {
        guardarListas(c, listas(c).filter { it.id != id })
        val e = p(c).edit()
        p(c).all.keys.filter { it.startsWith("og_${id}_") || it.startsWith("oc_${id}_") || it == "fx_$id" }.forEach { e.remove(it) }
        e.apply()
        Datos.borrarCache(c, id)
    }

    /** Última lista abierta y último contenido reproducido (para abrir la app donde se dejó). */
    fun guardarUltimaLista(c: Context, id: String) = p(c).edit().putString("ultima_lista", id).apply()
    fun ultimaLista(c: Context): String? = p(c).getString("ultima_lista", null)

    fun guardarUltimo(c: Context, listaId: String, sec: String, itemId: String) =
        p(c).edit().putString("ultimo_lista", listaId).putString("ultimo_sec", sec).putString("ultimo_item", itemId).apply()

    /** (lista, sección, elemento) de lo último que se reprodujo, o null. */
    fun ultimo(c: Context): Triple<String, String, String>? {
        val l = p(c).getString("ultimo_lista", null) ?: return null
        val s = p(c).getString("ultimo_sec", null) ?: return null
        val i = p(c).getString("ultimo_item", null) ?: return null
        return Triple(l, s, i)
    }

    /** Canales fijados arriba, en su orden. null si aún no se han preparado para esta lista. */
    fun fijos(c: Context, id: String): MutableList<String>? {
        val t = p(c).getString("fx_$id", null) ?: return null
        val a = JSONArray(t)
        return (0 until a.length()).map { a.getString(it) }.toMutableList()
    }

    fun guardarFijos(c: Context, id: String, l: List<String>) {
        p(c).edit().putString("fx_$id", JSONArray(l).toString()).apply()
        version++
    }

    /** que: "g" grupos, "c" elementos. */
    fun ocultos(c: Context, id: String, sec: String, que: String): MutableSet<String> =
        HashSet(p(c).getStringSet("o${que}_${id}_$sec", emptySet()) ?: emptySet())

    fun guardarOcultos(c: Context, id: String, sec: String, que: String, s: Set<String>) {
        p(c).edit().putStringSet("o${que}_${id}_$sec", HashSet(s)).apply()
        version++
    }
}

/** Grupos y elementos de la lista abierta, por sección, con copia en archivo. */
object Datos {
    var listaId: String? = null
    private val grupos = HashMap<String, List<Grupo>>()
    private val items = HashMap<String, List<Item>>()
    var reproduccion: List<Item> = emptyList()
    private val normalizados = HashMap<String, Map<String, String>>()

    /** Nombre de cada elemento ya normalizado (sin tildes ni mayúsculas), calculado una vez por sección. */
    @Synchronized
    fun nombresNormalizados(sec: String): Map<String, String> =
        normalizados.getOrPut(sec) { items(sec).associate { it.id to normalizar(it.nombre) } }

    fun grupos(sec: String): List<Grupo> = grupos[sec] ?: emptyList()
    fun items(sec: String): List<Item> = items[sec] ?: emptyList()
    fun tiene(id: String, sec: String) = listaId == id && items.containsKey(sec)

    private fun archivo(c: Context, id: String, sec: String) = File(c.filesDir, "cache_${id}_$sec.json")

    private fun cambiarA(id: String) {
        if (listaId != id) {
            listaId = id
            grupos.clear()
            items.clear()
            normalizados.clear()
        }
    }

    @Synchronized
    fun cargar(c: Context, id: String, sec: String): Boolean {
        cambiarA(id)
        if (items.containsKey(sec)) return true
        val f = archivo(c, id, sec)
        if (!f.exists()) return false
        return try {
            val o = JSONObject(f.readText())
            val g = o.getJSONArray("grupos")
            val k = o.getJSONArray("items")
            grupos[sec] = (0 until g.length()).map { val x = g.getJSONObject(it); Grupo(x.getString("id"), x.getString("n")) }
            items[sec] = (0 until k.length()).map {
                val x = k.getJSONObject(it)
                Item(x.getString("id"), x.getString("n"), x.getString("g"), x.optString("u"), x.optString("e"), x.optString("x"), x.optString("l"), x.optDouble("r", 0.0).toFloat())
            }
            normalizados.remove(sec)
            true
        } catch (e: Exception) {
            false
        }
    }

    @Synchronized
    fun guardar(c: Context, id: String, sec: String, g: List<Grupo>, k: List<Item>) {
        cambiarA(id)
        val o = JSONObject()
        o.put("grupos", JSONArray().apply { g.forEach { put(JSONObject().put("id", it.id).put("n", it.nombre)) } })
        o.put("items", JSONArray().apply {
            k.forEach {
                val x = JSONObject().put("id", it.id).put("n", it.nombre).put("g", it.grupoId)
                if (it.url.isNotEmpty()) x.put("u", it.url)
                if (it.epg.isNotEmpty()) x.put("e", it.epg)
                if (it.ext.isNotEmpty()) x.put("x", it.ext)
                if (it.logo.isNotEmpty()) x.put("l", it.logo)
                if (it.nota > 0f) x.put("r", it.nota.toDouble())
                put(x)
            }
        })
        archivo(c, id, sec).writeText(o.toString())
        grupos[sec] = g
        items[sec] = k
        normalizados.remove(sec)
        Almacen.version++
    }

    @Synchronized
    fun borrarCache(c: Context, id: String) {
        c.filesDir.listFiles()?.filter { it.name.startsWith("cache_${id}_") }?.forEach { it.delete() }
        if (listaId == id) {
            grupos.clear()
            items.clear()
            normalizados.clear()
        }
        Guia.olvidar(c, id)
    }

    /** Grupos que no están ocultos. */
    fun gruposVisibles(c: Context, listaId: String, sec: String): List<Grupo> {
        val og = Almacen.ocultos(c, listaId, sec, "g")
        return grupos(sec).filter { it.id !in og }
    }

    /** Elementos visibles (ni ellos ni su grupo están ocultos). grupoId null o "*": todos. */
    fun visibles(c: Context, listaId: String, sec: String, grupoId: String? = null): List<Item> {
        val og = Almacen.ocultos(c, listaId, sec, "g")
        val oc = Almacen.ocultos(c, listaId, sec, "c")
        val lista = items(sec).filter {
            it.id !in oc && it.grupoId !in og && (grupoId == null || grupoId == "*" || it.grupoId == grupoId)
        }
        // Películas y series: de mejor a peor calificación (las que no tienen nota, al final).
        if (sec != "tv") return lista.sortedByDescending { it.nota }
        // Primero los fijados (al principio, las generalistas); el resto, en el orden de la lista.
        val fijos = Almacen.fijos(c, listaId) ?: Orden.principales(items(sec)).also {
            // Primera vez: una versión de cada generalista (la más estable por su nombre); las demás, ocultas.
            Almacen.guardarFijos(c, listaId, it)
            val dup = Orden.duplicadas(items(sec))
            if (dup.isNotEmpty()) Almacen.guardarOcultos(c, listaId, sec, "c", Almacen.ocultos(c, listaId, sec, "c") + dup)
        }
        val ocultosAhora = Almacen.ocultos(c, listaId, sec, "c")
        val visiblesAhora = lista.filter { it.id !in ocultosAhora }
        if (fijos.isEmpty()) return visiblesAhora
        val puesto = fijos.withIndex().associate { it.value to it.index }
        return visiblesAhora.sortedBy { puesto[it.id] ?: Int.MAX_VALUE }
    }

    /** Para buscar sin importar mayúsculas ni tildes. */
    fun normalizar(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").trim()
}
