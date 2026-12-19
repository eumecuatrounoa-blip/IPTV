package es.iptv.reproductor

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Contenido(val grupos: List<Grupo>, val items: List<Item>, val epg: String? = null)

data class Temporada(val numero: String, val episodios: List<Item>)

data class FichaSerie(val sinopsis: String, val portada: String, val datos: String, val temporadas: List<Temporada>)

/** Descarga de listas: servidores Xtream Codes (player_api.php) y listas M3U. */
object Fuente {
    /** Por defecto la app se identifica como VLC, que es lo que más servidores aceptan. */
    const val AGENTE = "VLC/3.0.20 LibVLC/3.0.20"

    /** Opciones de "Identificarse como": nombre visible y User-Agent que se envía ("" = por defecto, VLC). */
    val AGENTES = listOf(
        "VLC (por defecto)" to "",
        "Reproductor IPTV" to "ReproductorIPTV/1.0",
        "Navegador (Chrome)" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
        "OkHttp (genérico de Android)" to "okhttp/4.12.0",
        "Otro (escríbelo abajo)" to "*",
    )

    fun agente(l: Lista): String = l.agente.ifBlank { AGENTE }

    fun base(l: Lista): String {
        val s = l.servidor.trim().trimEnd('/')
        return if (s.startsWith("http://", true) || s.startsWith("https://", true)) s else "http://$s"
    }

    fun api(l: Lista, accion: String?, extra: String = ""): String =
        base(l) + "/player_api.php?username=" + Uri.encode(l.usuario) + "&password=" + Uri.encode(l.clave) +
            (if (accion != null) "&action=$accion" else "") + extra

    private fun ruta(l: Lista, tipo: String) = base(l) + "/" + tipo + "/" + Uri.encode(l.usuario) + "/" + Uri.encode(l.clave) + "/"

    /** Dirección para reproducir un elemento. sec: "tv", "pelis" o "episodio". */
    fun url(l: Lista, sec: String, it: Item): String = when {
        l.tipo == "m3u" -> it.url
        sec == "pelis" -> ruta(l, "movie") + it.id + "." + it.ext.ifEmpty { "mp4" }
        sec == "episodio" -> ruta(l, "series") + it.id + "." + it.ext.ifEmpty { "mp4" }
        else -> ruta(l, "live") + it.id + "." + l.formato
    }

    fun leerBytes(direccion: String, agente: String = AGENTE): ByteArray {
        var url = direccion
        repeat(6) {
            val con = URL(url).openConnection() as HttpURLConnection
            con.connectTimeout = 20000
            con.readTimeout = 90000
            con.instanceFollowRedirects = false
            con.setRequestProperty("User-Agent", agente)
            con.setRequestProperty("Accept", "*/*")
            val codigo = con.responseCode
            if (codigo in 300..399) {
                val destino = con.getHeaderField("Location") ?: throw Exception("Redirección sin destino")
                url = URL(URL(url), destino).toString()
                con.disconnect()
            } else {
                if (codigo != 200) {
                    val detalle = detalleError(con, url, agente)
                    con.disconnect()
                    if (codigo == 403) throw Exception(
                        "El servidor ha denegado el acceso (error 403).\n\n" +
                            "Prueba otra opción en Opciones de la lista → Editar datos → «Identificarse como».\n\n" + detalle
                    )
                    throw Exception("El servidor respondió con el código $codigo.\n\n$detalle")
                }
                return con.inputStream.use { it.readBytes() }
            }
        }
        throw Exception("Demasiadas redirecciones")
    }

    /** Datos para diagnosticar un error, sin mostrar el usuario ni la contraseña. */
    private fun detalleError(con: HttpURLConnection, url: String, agente: String): String {
        val u = try { URL(url) } catch (e: Exception) { null }
        val ruta = (u?.path ?: "") + (u?.query?.let { q -> "?" + q.replace(Regex("(username|password)=[^&]*"), "$1=***") } ?: "")
        val cuerpo = try {
            (con.errorStream ?: con.inputStream)?.use { String(it.readBytes().take(600).toByteArray(), Charsets.UTF_8) }.orEmpty()
        } catch (e: Exception) { "" }
        val texto = cuerpo.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(200)
        return "Detalles para soporte:\n" +
            "Servidor: ${u?.host ?: "?"}:${u?.port?.takeIf { it > 0 } ?: u?.defaultPort ?: "?"}\n" +
            "Petición: ${ruta.replace(Regex("/live/[^/]+/[^/]+/"), "/live/***/***/")}\n" +
            "Responde: ${con.getHeaderField("Server") ?: "?"}\n" +
            "Identificado como: $agente" +
            (if (texto.isNotEmpty()) "\nMensaje: $texto" else "")
    }

    fun leer(direccion: String, agente: String = AGENTE): String = String(leerBytes(direccion, agente), Charsets.UTF_8)

    private fun arreglo(texto: String): JSONArray {
        val t = texto.trim()
        return if (t.startsWith("[")) JSONArray(t) else JSONArray()
    }

    fun descargar(l: Lista, sec: String): Contenido =
        if (l.tipo == "m3u") m3u(l) else xtream(l, sec)

    /**
     * Conexiones en uso y máximas de una cuenta Xtream (user_info: active_cons / max_connections),
     * o null si no es Xtream o el servidor no lo dice.
     */
    fun conexiones(l: Lista): Pair<Int, Int>? = try {
        if (l.tipo != "xtream") null else {
            val u = JSONObject(leer(api(l, null), agente(l))).optJSONObject("user_info")
            val enUso = u?.optString("active_cons")?.trim()?.toIntOrNull()
            val maximo = u?.optString("max_connections")?.trim()?.toIntOrNull()
            if (enUso == null || maximo == null || maximo <= 0) null else enUso to maximo
        }
    } catch (e: Exception) { null }

    /**
     * Fecha de caducidad de una cuenta Xtream (user_info.exp_date), en milisegundos; 0 si no caduca.
     * null si no se ha podido saber. Se guarda para mostrarla al momento la próxima vez.
     */
    fun caducidad(c: android.content.Context, l: Lista): Long? {
        if (l.tipo != "xtream") return null
        val u = try { JSONObject(leer(api(l, null), agente(l))).optJSONObject("user_info") } catch (e: Exception) { null } ?: return null
        val exp = u.optString("exp_date").trim()
        val ms = if (exp.isEmpty() || exp == "null" || exp == "0") 0L else (exp.toLongOrNull() ?: return null) * 1000L
        c.getSharedPreferences("iptv", android.content.Context.MODE_PRIVATE).edit()
            .putLong("venc_" + l.id, ms).putLong("venc_t_" + l.id, System.currentTimeMillis()).apply()
        return ms
    }

    /** La última caducidad conocida (sin conectarse): ms, 0 = sin caducidad, null = aún no se sabe. */
    fun caducidadGuardada(c: android.content.Context, l: Lista): Long? {
        val p = c.getSharedPreferences("iptv", android.content.Context.MODE_PRIVATE)
        return if (p.contains("venc_" + l.id)) p.getLong("venc_" + l.id, 0L) else null
    }

    /** Texto para mostrar la caducidad y si hay que avisar (caducada o quedan 15 días o menos). */
    fun textoCaducidad(ms: Long?): Pair<String, Boolean>? {
        if (ms == null) return null
        if (ms == 0L) return "Sin caducidad" to false
        val fecha = java.text.SimpleDateFormat("d 'de' MMMM 'de' yyyy", java.util.Locale("es", "ES")).format(java.util.Date(ms))
        val dias = Math.ceil((ms - System.currentTimeMillis()) / 86_400_000.0).toLong()
        return when {
            dias < 0 -> "Caducada el $fecha" to true
            dias == 0L -> "Caduca hoy" to true
            dias <= 15 -> "Caduca el $fecha · quedan $dias días" to true
            else -> "Caduca el $fecha" to false
        }
    }

    private fun comprobarCuenta(l: Lista) {
        val info = try {
            JSONObject(leer(api(l, null), agente(l)))
        } catch (e: org.json.JSONException) {
            throw Exception("El servidor no parece un servidor Xtream")
        }
        val usuario = info.optJSONObject("user_info")
        if (usuario == null || usuario.optInt("auth", 0) != 1) throw Exception("Usuario o contraseña incorrectos")
        if (usuario.optString("status").equals("Expired", true)) throw Exception("La suscripción ha caducado")
    }

    private fun xtream(l: Lista, sec: String): Contenido {
        comprobarCuenta(l)
        val (accionGrupos, accionItems) = when (sec) {
            "pelis" -> "get_vod_categories" to "get_vod_streams"
            "series" -> "get_series_categories" to "get_series"
            else -> "get_live_categories" to "get_live_streams"
        }
        val cats = arreglo(leer(api(l, accionGrupos), agente(l)))
        val grupos = mutableListOf<Grupo>()
        for (i in 0 until cats.length()) {
            val o = cats.getJSONObject(i)
            grupos.add(Grupo(o.optString("category_id"), o.optString("category_name", "Sin nombre")))
        }
        val ids = grupos.map { it.id }.toHashSet()

        val lista = arreglo(leer(api(l, accionItems), agente(l)))
        val items = ArrayList<Item>(lista.length())
        val fondos = HashMap<String, String>()
        var sinGrupo = false
        for (i in 0 until lista.length()) {
            val o = lista.getJSONObject(i)
            var g = if (o.isNull("category_id")) "" else o.optString("category_id")
            if (g !in ids) { g = ""; sinGrupo = true }
            val id = if (sec == "series") o.optString("series_id") else o.optString("stream_id")
            val ext = if (sec == "pelis") o.optString("container_extension", "mp4") else ""
            val epg = if (sec == "tv" && !o.isNull("epg_channel_id")) o.optString("epg_channel_id") else ""
            val logo = if (sec == "series") o.optString("cover") else o.optString("stream_icon")
            val nota = if (sec == "tv") 0f else
                o.optString("rating").replace(",", ".").toFloatOrNull()?.takeIf { it > 0f }
                    ?: o.optString("rating_5based").replace(",", ".").toFloatOrNull()?.times(2) ?: 0f
            if (sec == "series") Fondos.primera(o.opt("backdrop_path")).takeIf { it.isNotEmpty() }?.let { fondos[id] = it }
            items.add(Item(id, o.optString("name", "Sin título"), g, epg = epg, ext = ext, logo = if (logo == "null") "" else logo, nota = nota.coerceIn(0f, 10f)))
        }
        if (sinGrupo) grupos.add(Grupo("", "Sin grupo"))
        Fondos.ponerVarios(l.id, sec, fondos)
        return Contenido(grupos, items)
    }

    /** Temporadas y episodios de una serie Xtream, con su sinopsis. */
    fun serie(l: Lista, serieId: String): FichaSerie {
        val o = JSONObject(leer(api(l, "get_series_info", "&series_id=$serieId"), agente(l)))
        val info = o.optJSONObject("info")
        val sinopsis = info?.optString("plot").orEmpty().let { if (it == "null") "" else it }
        val portada = info?.optString("cover").orEmpty().let { if (it == "null") "" else it }
        val datos = listOf(info?.optString("releaseDate").orEmpty().take(4), info?.optString("genre").orEmpty(), info?.optString("rating").orEmpty().let { if (it.isNotBlank() && it != "0") "★ $it" else "" })
            .filter { it.isNotBlank() && it != "null" }.joinToString("  ·  ")
        val temporadas = mutableListOf<Temporada>()
        fun leerEpisodios(numero: String, arr: JSONArray) {
            val eps = ArrayList<Item>()
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val n = e.optString("episode_num", (i + 1).toString())
                val t = limpiarTitulo(e.optString("title", ""), n)
                val inf = e.optJSONObject("info")
                val img = inf?.optString("movie_image").orEmpty().let { if (it == "null") "" else it }
                val plot = inf?.optString("plot").orEmpty().let { if (it == "null") "" else it }
                eps.add(Item(
                    e.optString("id"), "T$numero · E$n  $t", numero, ext = e.optString("container_extension", "mp4"),
                    logo = img, num = n, titulo = t, desc = plot, dur = duracion(inf),
                ))
            }
            if (eps.isNotEmpty()) temporadas.add(Temporada(numero, eps))
        }
        when (val eps = o.opt("episodes")) {
            is JSONObject -> eps.keys().asSequence().toList()
                .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                .forEach { k -> eps.optJSONArray(k)?.let { leerEpisodios(k, it) } }
            is JSONArray -> for (i in 0 until eps.length()) {
                val arr = eps.optJSONArray(i) ?: continue
                val num = arr.optJSONObject(0)?.optString("season", (i + 1).toString()) ?: (i + 1).toString()
                leerEpisodios(num, arr)
            }
        }
        return FichaSerie(sinopsis, portada, datos, temporadas)
    }

    /** "Mi serie - S01E03 - El viaje" -> "El viaje". Si no queda nada, "Episodio 3". */
    private fun limpiarTitulo(t: String, n: String): String {
        val sinCodigo = t.replace(Regex("(?i).*?s\\d{1,2}\\s*e\\d{1,3}\\s*[-–:]?\\s*"), "").trim()
        val r = Logos.titulo(if (sinCodigo.isNotEmpty() && sinCodigo != t) sinCodigo else t.trim())
        return if (r.isEmpty() || r == "null") "Episodio $n" else r
    }

    /** Duración legible: "45 min" o "1 h 05 min". */
    private fun duracion(inf: JSONObject?): String {
        if (inf == null) return ""
        var seg = inf.optInt("duration_secs", 0)
        if (seg <= 0) {
            val p = inf.optString("duration").split(":").mapNotNull { it.trim().toIntOrNull() }
            if (p.size == 3) seg = p[0] * 3600 + p[1] * 60 + p[2]
        }
        if (seg <= 0) return ""
        val min = (seg + 30) / 60
        return if (min >= 60) "${min / 60} h ${"%02d".format(min % 60)} min" else "$min min"
    }

    private fun atributo(linea: String, clave: String): String? =
        Regex("$clave=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(linea)?.groupValues?.get(1)

    /** Lista M3U: #EXTINF con group-title, tvg-id y el enlace en la línea siguiente. */
    private fun m3u(l: Lista): Contenido {
        val texto = leer(l.url.trim(), agente(l))
        if (!texto.trimStart().startsWith("#EXTM3U")) throw Exception("El enlace no es una lista M3U")
        val grupos = LinkedHashMap<String, Grupo>()
        val items = ArrayList<Item>()
        val usados = HashMap<String, Int>()
        var epg: String? = null
        var nombre: String? = null
        var grupo = ""
        var tvgId = ""
        var logo = ""
        var extgrp: String? = null
        for (bruta in texto.lineSequence()) {
            val linea = bruta.trim()
            when {
                linea.startsWith("#EXTM3U") -> epg = atributo(linea, "url-tvg") ?: atributo(linea, "x-tvg-url")
                linea.startsWith("#EXTINF") -> {
                    val coma = linea.indexOf(',', maxOf(linea.lastIndexOf('"'), 0))
                    nombre = if (coma >= 0) linea.substring(coma + 1).trim() else "Canal"
                    grupo = atributo(linea, "group-title") ?: ""
                    tvgId = atributo(linea, "tvg-id") ?: ""
                    logo = atributo(linea, "tvg-logo") ?: ""
                }
                linea.startsWith("#EXTGRP:") -> extgrp = linea.substringAfter(':').trim()
                linea.isNotEmpty() && !linea.startsWith("#") && nombre != null -> {
                    val g = grupo.ifEmpty { extgrp ?: "" }
                    if (g !in grupos) grupos[g] = Grupo(g, g.ifEmpty { "Sin grupo" })
                    val base = "$g|$nombre"
                    val n = (usados[base] ?: 0) + 1
                    usados[base] = n
                    items.add(Item(if (n == 1) base else "$base#$n", nombre ?: "Canal", g, url = linea, epg = tvgId, logo = logo))
                    nombre = null
                }
            }
        }
        if (items.isEmpty()) throw Exception("La lista no tiene canales")
        return Contenido(grupos.values.toList(), items, epg)
    }
}
