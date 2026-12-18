package es.iptv.reproductor

import android.content.Context
import android.util.Base64
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

data class Programa(val inicio: Long, val fin: Long, val titulo: String, val desc: String)

/**
 * Guía de programación (EPG).
 * Xtream: get_short_epg por canal. M3U: archivo XMLTV (.xml o .xml.gz), guardado 12 horas.
 */
object Guia {
    val hilos = Executors.newFixedThreadPool(3)
    private val cortas = ConcurrentHashMap<String, Pair<Long, List<Programa>>>()
    private val cerrojo = Any()
    @Volatile private var xmlLista: String? = null
    @Volatile private var xmlHora = 0L
    @Volatile private var programas: Map<String, List<Programa>> = emptyMap()
    @Volatile private var alias: Map<String, String> = emptyMap()

    private const val DOCE_HORAS = 12 * 3600 * 1000L

    fun disponible(l: Lista) = l.tipo == "xtream" || l.epg.isNotBlank()

    fun hora(ms: Long): String = SimpleDateFormat("HH:mm", Locale("es", "ES")).format(Date(ms))

    fun olvidar(c: Context, id: String) {
        File(c.filesDir, "guia_$id.json").delete()
        cortas.keys.filter { it.startsWith("$id|") }.forEach { cortas.remove(it) }
        synchronized(cerrojo) { if (xmlLista == id) { xmlLista = null; programas = emptyMap(); alias = emptyMap() } }
    }

    /** Programas de un canal desde ahora. Bloquea: llamar fuera del hilo principal. */
    fun de(c: Context, l: Lista, item: Item): List<Programa> {
        val ahora = System.currentTimeMillis()
        val todos = try {
            if (l.tipo == "xtream") corta(l, item.id) else delXml(c, l, item)
        } catch (e: Exception) {
            if (l.tipo == "xtream") cortas["${l.id}|${item.id}"] = System.currentTimeMillis() to emptyList()
            emptyList()
        }
        return todos.filter { it.fin > ahora }.sortedBy { it.inicio }
    }

    /** Programas ya cargados, sin esperar a la red; null si aún no están. */
    fun rapida(l: Lista, item: Item): List<Programa>? {
        val ahora = System.currentTimeMillis()
        val todos: List<Programa> = if (l.tipo == "xtream") {
            val c = cortas["${l.id}|${item.id}"] ?: return null
            if (ahora - c.first > 15 * 60000) return null
            c.second
        } else {
            if (l.epg.isBlank()) return emptyList()
            if (xmlLista != l.id || ahora - xmlHora > DOCE_HORAS) return null
            val p = programas
            val al = alias
            val clave = if (item.epg.isNotEmpty() && p.containsKey(item.epg)) item.epg
            else al[Datos.normalizar(item.epg)] ?: al[Datos.normalizar(item.nombre)]
            p[clave] ?: emptyList()
        }
        return todos.filter { it.fin > ahora }.sortedBy { it.inicio }
    }

    fun actual(ps: List<Programa>?): Programa? {
        val ahora = System.currentTimeMillis()
        return ps?.firstOrNull { it.inicio <= ahora && it.fin > ahora }
    }

    fun siguiente(ps: List<Programa>?): Programa? {
        val ahora = System.currentTimeMillis()
        val a = actual(ps)
        return ps?.firstOrNull { it !== a && it.inicio >= (a?.fin ?: ahora) - 60000 }
    }

    /** Parte emitida del programa, de 0 a 1000. */
    fun progreso(p: Programa): Int {
        val total = (p.fin - p.inicio).coerceAtLeast(1)
        return (((System.currentTimeMillis() - p.inicio) * 1000) / total).toInt().coerceIn(0, 1000)
    }

    /** "Ahora: … · 22:30 …" o null si no hay guía. */
    fun resumen(ps: List<Programa>): String? {
        val ahora = System.currentTimeMillis()
        val a = ps.firstOrNull { it.inicio <= ahora && it.fin > ahora }
        val d = ps.firstOrNull { it.inicio >= (a?.fin ?: ahora) - 60000 && it !== a }
        if (a == null && d == null) return null
        val partes = mutableListOf<String>()
        if (a != null) partes.add("Ahora: " + a.titulo)
        if (d != null) partes.add(hora(d.inicio) + " " + d.titulo)
        return partes.joinToString("  ·  ")
    }

    private fun b64(s: String): String = try {
        String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
    } catch (e: Exception) {
        s
    }

    private fun corta(l: Lista, streamId: String): List<Programa> {
        val clave = "${l.id}|$streamId"
        cortas[clave]?.let { (cuando, ps) -> if (System.currentTimeMillis() - cuando < 15 * 60000) return ps }
        val o = JSONObject(Fuente.leer(Fuente.api(l, "get_short_epg", "&stream_id=$streamId&limit=12"), Fuente.agente(l)))
        val arr = o.optJSONArray("epg_listings") ?: JSONArray()
        val ps = ArrayList<Programa>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val ini = p.optString("start_timestamp").toLongOrNull() ?: continue
            val fin = p.optString("stop_timestamp").toLongOrNull() ?: continue
            ps.add(Programa(ini * 1000, fin * 1000, b64(p.optString("title")), b64(p.optString("description"))))
        }
        cortas[clave] = System.currentTimeMillis() to ps
        return ps
    }

    private fun delXml(c: Context, l: Lista, item: Item): List<Programa> {
        if (l.epg.isBlank()) return emptyList()
        synchronized(cerrojo) {
            if (xmlLista != l.id || System.currentTimeMillis() - xmlHora > DOCE_HORAS) cargarXml(c, l)
            val clave = when {
                item.epg.isNotEmpty() && programas.containsKey(item.epg) -> item.epg
                else -> alias[Datos.normalizar(item.epg)] ?: alias[Datos.normalizar(item.nombre)]
            }
            return programas[clave] ?: emptyList()
        }
    }

    private fun cargarXml(c: Context, l: Lista) {
        // xmlLista y xmlHora se marcan al terminar: mientras se descarga, la pantalla sigue sin esperar.
        val f = File(c.filesDir, "guia_${l.id}.json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < DOCE_HORAS) {
            try {
                leerJson(f.readText())
                xmlLista = l.id
                xmlHora = System.currentTimeMillis()
                return
            } catch (e: Exception) { /* se descarga de nuevo */ }
        }
        try {
            val bytes = Fuente.leerBytes(l.epg.trim(), Fuente.agente(l))
            val entrada: InputStream =
                if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) GZIPInputStream(ByteArrayInputStream(bytes))
                else ByteArrayInputStream(bytes)
            entrada.use { parsear(it) }
            f.writeText(aJson())
            xmlLista = l.id
            xmlHora = System.currentTimeMillis()
        } catch (e: Exception) {
            programas = emptyMap()
            alias = emptyMap()
            xmlLista = l.id
            xmlHora = System.currentTimeMillis() - DOCE_HORAS + 10 * 60000   // reintenta en 10 minutos
        }
    }

    private fun fecha(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        val t = s.trim()
        return try {
            if (t.length >= 20) SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).parse(t)?.time
            else SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(t.take(14))?.time
        } catch (e: Exception) {
            null
        }
    }

    private fun parsear(entrada: InputStream) {
        val desde = System.currentTimeMillis() - 3600 * 1000L
        val hasta = System.currentTimeMillis() + 36 * 3600 * 1000L
        val mapa = HashMap<String, MutableList<Programa>>()
        val nombres = HashMap<String, String>()
        val x = Xml.newPullParser()
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        x.setInput(entrada, null)
        var canal: String? = null
        var prCanal: String? = null
        var ini: Long? = null
        var fin: Long? = null
        var titulo = ""
        var desc = ""
        var ev = x.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (x.name) {
                    "channel" -> canal = x.getAttributeValue(null, "id")
                    "display-name" -> {
                        val n = x.nextText()
                        if (canal != null) {
                            nombres[Datos.normalizar(n)] = canal
                            nombres[Datos.normalizar(canal)] = canal
                        }
                    }
                    "programme" -> {
                        prCanal = x.getAttributeValue(null, "channel")
                        ini = fecha(x.getAttributeValue(null, "start"))
                        fin = fecha(x.getAttributeValue(null, "stop"))
                        titulo = ""
                        desc = ""
                    }
                    "title" -> if (prCanal != null && titulo.isEmpty()) titulo = x.nextText().trim()
                    "desc" -> if (prCanal != null && desc.isEmpty()) desc = x.nextText().trim().take(400)
                }
            } else if (ev == XmlPullParser.END_TAG) {
                when (x.name) {
                    "channel" -> canal = null
                    "programme" -> {
                        val i = ini
                        val f = fin
                        val ch = prCanal
                        if (ch != null && i != null && f != null && f > desde && i < hasta) {
                            mapa.getOrPut(ch) { ArrayList() }.add(Programa(i, f, titulo, desc))
                        }
                        prCanal = null
                    }
                }
            }
            ev = x.next()
        }
        mapa.keys.forEach { k -> val n = Datos.normalizar(k); if (!nombres.containsKey(n)) nombres[n] = k }
        programas = mapa.mapValues { (_, v) -> v.sortedBy { it.inicio } }
        alias = nombres
    }

    private fun aJson(): String {
        val o = JSONObject()
        val p = JSONObject()
        programas.forEach { (k, v) ->
            p.put(k, JSONArray().apply { v.forEach { put(JSONArray().put(it.inicio).put(it.fin).put(it.titulo).put(it.desc)) } })
        }
        o.put("p", p)
        o.put("a", JSONObject(alias as Map<*, *>))
        return o.toString()
    }

    private fun leerJson(texto: String) {
        val o = JSONObject(texto)
        val p = o.getJSONObject("p")
        val mapa = HashMap<String, List<Programa>>()
        p.keys().forEach { k ->
            val arr = p.getJSONArray(k)
            mapa[k] = (0 until arr.length()).map {
                val e = arr.getJSONArray(it)
                Programa(e.getLong(0), e.getLong(1), e.getString(2), e.getString(3))
            }
        }
        val a = o.getJSONObject("a")
        val al = HashMap<String, String>()
        a.keys().forEach { k -> al[k] = a.getString(k) }
        programas = mapa
        alias = al
    }
}
