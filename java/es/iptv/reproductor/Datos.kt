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
    /** Solo episodios: número, título, sinopsis y duración. */
    val num: String = "",
    val titulo: String = "",
    val desc: String = "",
    val dur: String = "",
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
        p(c).all.keys.filter { it.startsWith("og_${id}_") || it.startsWith("oc_${id}_") || it == "fx_$id" }.forEach { e.remove(it); cacheOcultos.remove(it) }
        cacheFijos.remove(id)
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
    private val cacheFijos = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private val cacheOcultos = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    fun fijos(c: Context, id: String): MutableList<String>? {
        cacheFijos[id]?.let { return it.toMutableList() }
        val t = p(c).getString("fx_$id", null) ?: return null
        val a = JSONArray(t)
        val l = (0 until a.length()).map { a.getString(it) }
        cacheFijos[id] = l
        return l.toMutableList()
    }

    fun guardarFijos(c: Context, id: String, l: List<String>) {
        cacheFijos[id] = l.toList()
        p(c).edit().putString("fx_$id", JSONArray(l).toString()).apply()
        version++
    }

    /** Solo lectura y sin copiar: para filtrar listas grandes rápido. */
    fun ocultosLectura(c: Context, id: String, sec: String, que: String): Set<String> {
        val clave = "o${que}_${id}_$sec"
        return cacheOcultos[clave] ?: HashSet(p(c).getStringSet(clave, emptySet()) ?: emptySet()).also { cacheOcultos[clave] = it }
    }

    /** que: "g" grupos, "c" elementos. */
    fun ocultos(c: Context, id: String, sec: String, que: String): MutableSet<String> =
        HashSet(ocultosLectura(c, id, sec, que))

    fun guardarOcultos(c: Context, id: String, sec: String, que: String, s: Set<String>) {
        val copia = HashSet(s)
        cacheOcultos["o${que}_${id}_$sec"] = copia
        p(c).edit().putStringSet("o${que}_${id}_$sec", copia).apply()
        version++
    }
}

/** Grupos y elementos de la lista abierta, por sección, con copia en archivo. */
object Datos {
    var listaId: String? = null
    private val grupos = HashMap<String, List<Grupo>>()
    private val items = HashMap<String, List<Item>>()
    var reproduccion: List<Item> = emptyList()
    private val normalizados = java.util.concurrent.ConcurrentHashMap<String, Map<String, String>>()

    /** Nombre de cada elemento ya normalizado (sin tildes ni mayúsculas), calculado una vez por sección. */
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
            memoria.clear()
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
            memoria.clear()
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
            memoria.clear()
        }
        Guia.olvidar(c, id)
    }

    /** Grupos que no están ocultos. */
    fun gruposVisibles(c: Context, listaId: String, sec: String): List<Grupo> {
        val og = Almacen.ocultosLectura(c, listaId, sec, "g")
        return grupos(sec).filter { it.id !in og }
    }

    // Resultado de visibles() recordado: se recalcula solo si cambia algo (Almacen.version).
    private val memoria = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, List<Item>>>()

    /** Elementos visibles (ni ellos ni su grupo están ocultos). grupoId null o "*": todos. */
    fun visibles(c: Context, listaId: String, sec: String, grupoId: String? = null): List<Item> {
        val clave = "$listaId|$sec|${grupoId ?: "*"}"
        val v = Almacen.version
        memoria[clave]?.let { (ver, l) -> if (ver == v && items.containsKey(sec)) return l }
        val r = calcularVisibles(c, listaId, sec, grupoId)
        memoria[clave] = Almacen.version to r
        return r
    }

    private fun calcularVisibles(c: Context, listaId: String, sec: String, grupoId: String?): List<Item> {
        val og = Almacen.ocultosLectura(c, listaId, sec, "g")
        val oc = Almacen.ocultosLectura(c, listaId, sec, "c")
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
        val ocultosAhora = Almacen.ocultosLectura(c, listaId, sec, "c")
        val visiblesAhora = lista.filter { it.id !in ocultosAhora }
        if (fijos.isEmpty()) return visiblesAhora
        val puesto = fijos.withIndex().associate { it.value to it.index }
        return visiblesAhora.sortedBy { puesto[it.id] ?: Int.MAX_VALUE }
    }

    /** Para buscar sin importar mayúsculas ni tildes. */
    fun normalizar(s: String): String {
        // Rápido (sin expresiones regulares): minúsculas y sin tildes. Se usa con decenas de miles de nombres.
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val c = Character.toLowerCase(ch)
            sb.append(
                when (c) {
                    'á', 'à', 'â', 'ä', 'ã', 'å' -> 'a'
                    'é', 'è', 'ê', 'ë' -> 'e'
                    'í', 'ì', 'î', 'ï' -> 'i'
                    'ó', 'ò', 'ô', 'ö', 'õ' -> 'o'
                    'ú', 'ù', 'û', 'ü' -> 'u'
                    'ñ' -> 'n'
                    'ç' -> 'c'
                    else -> c
                }
            )
        }
        return sb.toString().trim()
    }
}

/** Una entrada de "Seguir viendo": la película o la serie (con su episodio) y por dónde se iba. */
data class Visto(
    val sec: String,            // "pelis" o "series"
    val id: String,             // película o serie
    val nombre: String,
    val logo: String,
    val episodio: String = "",  // solo series: episodio en curso
    val episodioNombre: String = "",
    val pos: Long = 0,
    val dur: Long = 0,
    val fecha: Long = System.currentTimeMillis(),
) {
    val progreso: Float get() = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
}

/**
 * Historial de películas y series para seguir donde se dejó.
 * También guarda el punto de cada episodio, para marcar los vistos y los empezados.
 */
object Historial {
    private const val MAXIMO = 40
    @Volatile var version = 0
    private fun p(c: Context) = c.getSharedPreferences("iptv_historial", Context.MODE_PRIVATE)

    fun todos(c: Context, listaId: String): List<Visto> {
        val a = JSONArray(p(c).getString("h_$listaId", "[]") ?: "[]")
        return (0 until a.length()).mapNotNull {
            val o = a.optJSONObject(it) ?: return@mapNotNull null
            Visto(
                o.optString("s"), o.optString("i"), o.optString("n"), o.optString("l"),
                o.optString("e"), o.optString("en"), o.optLong("p"), o.optLong("d"), o.optLong("f"),
            )
        }.sortedByDescending { it.fecha }
    }

    fun de(c: Context, listaId: String, sec: String, id: String): Visto? =
        todos(c, listaId).firstOrNull { it.sec == sec && it.id == id }

    private fun escribir(c: Context, listaId: String, l: List<Visto>) {
        val a = JSONArray()
        l.sortedByDescending { it.fecha }.take(MAXIMO).forEach {
            a.put(JSONObject().put("s", it.sec).put("i", it.id).put("n", it.nombre).put("l", it.logo)
                .put("e", it.episodio).put("en", it.episodioNombre).put("p", it.pos).put("d", it.dur).put("f", it.fecha))
        }
        p(c).edit().putString("h_$listaId", a.toString()).apply()
        version++
    }

    fun guardar(c: Context, listaId: String, v: Visto) =
        escribir(c, listaId, todos(c, listaId).filterNot { it.sec == v.sec && it.id == v.id } + v)

    fun quitar(c: Context, listaId: String, sec: String, id: String) =
        escribir(c, listaId, todos(c, listaId).filterNot { it.sec == sec && it.id == id })

    /** Punto de cada episodio de una serie: id -> (posición, duración). Duración = posición: visto entero. */
    fun episodios(c: Context, listaId: String, serieId: String): Map<String, Pair<Long, Long>> {
        val o = JSONObject(p(c).getString("e_${listaId}_$serieId", "{}") ?: "{}")
        val r = HashMap<String, Pair<Long, Long>>()
        o.keys().forEach { k -> o.optJSONArray(k)?.let { r[k] = it.optLong(0) to it.optLong(1) } }
        return r
    }

    fun guardarEpisodio(c: Context, listaId: String, serieId: String, episodioId: String, pos: Long, dur: Long) {
        val clave = "e_${listaId}_$serieId"
        val o = JSONObject(p(c).getString(clave, "{}") ?: "{}")
        o.put(episodioId, JSONArray().put(pos).put(dur))
        p(c).edit().putString(clave, o.toString()).apply()
    }

    /** Se reanuda si se vio más de 30 segundos y menos del 95 %. */
    fun reanudable(pos: Long, dur: Long) = pos > 30_000 && (dur <= 0 || pos < dur * 0.95)
    fun terminado(pos: Long, dur: Long) = dur > 0 && pos >= dur * 0.95
}
