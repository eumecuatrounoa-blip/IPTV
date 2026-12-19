package es.iptv.reproductor

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Orden de los canales: los "fijados" van primero; al principio, las cadenas generalistas. */
object Orden {
    private val ETIQUETAS = setOf(
        "es", "esp", "spain", "espana", "hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "h265", "h264",
        "1080", "1080p", "720", "720p", "50fps", "60fps", "fps", "backup", "bk", "ott", "vip", "live", "tv",
    )

    /** "|ES| ANTENA 3 FHD" -> "antena 3". */
    fun limpiar(nombre: String): String =
        Datos.normalizar(nombre).replace(Regex("[^a-z0-9]+"), " ").trim()
            .split(" ").filter { it.isNotEmpty() && it !in ETIQUETAS }.joinToString(" ")

    /**
     * Estabilidad estimada por el nombre (menos es mejor): HD (720) primero, luego SD, FHD y 4K,
     * que piden más conexión; las copias de reserva y HEVC (que algunos Fire TV no decodifican) al final.
     */
    fun rango(nombre: String): Int {
        val t = Datos.normalizar(nombre).replace(Regex("[^a-z0-9]+"), " ").trim().split(" ").toSet()
        var r = when {
            "uhd" in t || "4k" in t || "8k" in t -> 3
            "fhd" in t || "1080" in t || "1080p" in t -> 2
            "hd" in t || "720" in t || "720p" in t -> 0
            else -> 1
        }
        if (t.any { it in setOf("backup", "bk", "multi", "hevc", "h265") }) r += 5
        return r
    }

    /**
     * Todas las versiones de cada canal de los diales de Movistar Plus+ (ver Diales), en el orden de los diales;
     * cada grupo, de más a menos estable. Primero se buscan los nombres exactos y, para los diales que no
     * aparezcan así, los que empiezan por ese nombre ("la 1 catalunya"), sin confundir "liga 2" con "liga".
     */
    fun candidatas(items: List<Item>): List<List<Item>> {
        val limpios = items.map { it to limpiar(it.nombre) }
        val porNombre = limpios.groupBy({ it.second }, { it.first })
        val asignados = HashSet<String>()
        val res = List(Diales.LISTA.size) { mutableListOf<Item>() }
        Diales.ALIAS.forEachIndexed { i, alias ->
            alias.forEach { a -> porNombre[a]?.forEach { if (asignados.add(it.id)) res[i].add(it) } }
        }
        Diales.ALIAS.forEachIndexed { i, alias ->
            if (res[i].isNotEmpty()) return@forEachIndexed
            val largos = alias.filter { it.length > 4 }
            limpios.forEach { (it, n) ->
                if (it.id in asignados) return@forEach
                val vale = largos.any { a -> n.startsWith("$a ") && !n.removePrefix("$a ").trim().take(1).all { c -> c.isDigit() } }
                if (vale) { asignados.add(it.id); res[i].add(it) }
            }
        }
        return res.map { l -> l.sortedBy { rango(it.nombre) } }.filter { it.isNotEmpty() }
    }

    /** Cuántos de los primeros grupos se prueban por la red al elegir la versión más estable (diales 1 a 9). */
    fun cuantosProbar(grupos: List<List<Item>>, items: List<Item>): Int {
        val primeros = Diales.ALIAS.take(9).flatten().toSet()
        return grupos.takeWhile { g -> g.any { limpiar(it.nombre) in primeros } }.size.coerceAtLeast(0)
    }

    /** Una versión de cada canal de los diales, en su orden. */
    fun principales(items: List<Item>): List<String> = candidatas(items).map { it.first().id }

    /** Las demás versiones de esos canales, que se ocultan para no repetir cadenas. */
    fun duplicadas(items: List<Item>): List<String> = candidatas(items).flatMap { g -> g.drop(1).map { it.id } }

    /** Menú del canal (pulsación larga): guía, fijar arriba, subir, bajar u ocultar. */
    fun opcionesCanal(a: Activity, l: Lista, item: Item, alCambiar: () -> Unit) {
        val fijos = Almacen.fijos(a, l.id) ?: mutableListOf()
        val i = fijos.indexOf(item.id)
        val acciones = mutableListOf<Pair<String, () -> Unit>>()
        acciones.add("Ver la programación" to { Dialogos.guia(a, l, item) })
        if (i < 0) {
            acciones.add("Poner entre los primeros" to { fijos.add(item.id); Almacen.guardarFijos(a, l.id, fijos); alCambiar() })
        } else {
            if (i > 0) acciones.add("Subir un puesto" to { fijos.removeAt(i); fijos.add(i - 1, item.id); Almacen.guardarFijos(a, l.id, fijos); alCambiar() })
            if (i < fijos.size - 1) acciones.add("Bajar un puesto" to { fijos.removeAt(i); fijos.add(i + 1, item.id); Almacen.guardarFijos(a, l.id, fijos); alCambiar() })
            acciones.add("Quitar de los primeros" to { fijos.removeAt(i); Almacen.guardarFijos(a, l.id, fijos); alCambiar() })
        }
        acciones.add("Ocultar este canal" to {
            val oc = Almacen.ocultos(a, l.id, "tv", "c")
            oc.add(item.id)
            Almacen.guardarOcultos(a, l.id, "tv", "c", oc)
            alCambiar()
        })
        Dialogos.menu(a, item.nombre, acciones.map { it.first }) { k -> acciones[k].second() }
    }
}

/** Prueba si cada canal emite: pide el principio de la emisión y mira que llegue vídeo o una lista HLS. */
object Comprobador {

    fun funciona(l: Lista, item: Item): Boolean {
        var url = Fuente.url(l, "tv", item)
        repeat(5) {
            val con = try { URL(url).openConnection() as HttpURLConnection } catch (e: Exception) { return false }
            try {
                con.connectTimeout = 7000
                con.readTimeout = 7000
                con.instanceFollowRedirects = false
                con.setRequestProperty("User-Agent", Fuente.agente(l))
                val codigo = con.responseCode
                if (codigo in 300..399) {
                    url = URL(URL(url), con.getHeaderField("Location") ?: return false).toString()
                    return@repeat
                }
                if (codigo !in 200..299) return false
                val buf = ByteArray(2048)
                var n = 0
                con.inputStream.use { ent ->
                    while (n < buf.size) {
                        val r = ent.read(buf, n, buf.size - n)
                        if (r <= 0) break
                        n += r
                    }
                }
                if (n == 0) return false
                val inicio = String(buf, 0, minOf(n, 512), Charsets.ISO_8859_1)
                if (inicio.contains("#EXTM3U")) return inicio.contains("#EXT-X-") || inicio.contains("#EXTINF")
                val tipo = con.contentType.orEmpty().lowercase()
                if (tipo.contains("text/html")) return false
                return true
            } catch (e: Exception) {
                return false
            } finally {
                con.disconnect()
            }
        }
        return false
    }

    /**
     * Comprueba los canales visibles con un aviso de progreso y ofrece ocultar los que no responden.
     * Con Xtream va de uno en uno, porque las cuentas suelen permitir pocas conexiones a la vez.
     */
    fun comprobarTodos(a: Activity, l: Lista, alAcabar: () -> Unit) {
        val canales = Datos.visibles(a, l.id, "tv")
        if (canales.isEmpty()) return
        val pad = a.dp(20)
        val texto = TextView(a).apply { textSize = 16f; text = "Comprobando 0 de ${canales.size}…" }
        val barra = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply { max = canales.size }
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(texto)
            addView(barra)
        }
        val cancelado = AtomicBoolean(false)
        val dialogo = AlertDialog.Builder(a).setTitle("Comprobando canales").setView(caja).setCancelable(false)
            .setNegativeButton("Cancelar") { _, _ -> cancelado.set(true) }
            .show()
        val hilos = if (l.tipo == "xtream") 1 else 6
        val ejecutor = Executors.newFixedThreadPool(hilos)
        val hechos = AtomicInteger(0)
        val fallan = java.util.Collections.synchronizedList(mutableListOf<Item>())
        val principal = Handler(Looper.getMainLooper())
        canales.forEach { c ->
            ejecutor.execute {
                if (cancelado.get()) return@execute
                if (!funciona(l, c)) fallan.add(c)
                // Pausa entre pruebas para que el servidor dé por cerrada la conexión anterior antes de abrir otra.
                if (l.tipo == "xtream") Thread.sleep(2000)
                val n = hechos.incrementAndGet()
                principal.post {
                    texto.text = "Comprobando $n de ${canales.size}…  (no responden: ${fallan.size})"
                    barra.progress = n
                }
            }
        }
        ejecutor.shutdown()
        Thread {
            ejecutor.awaitTermination(2, TimeUnit.HOURS)
            principal.post {
                if (a.isDestroyed) return@post
                dialogo.dismiss()
                if (cancelado.get()) return@post
                resultado(a, l, canales.size, fallan.toList(), alAcabar)
            }
        }.start()
    }

    /**
     * Prueba todas las versiones de cada generalista y se queda con la que responde y lo hace más rápido.
     * Esa va entre las primeras; las demás versiones se ocultan.
     */
    fun elegirEstables(a: Activity, l: Lista, alAcabar: () -> Unit) {
        val grupos = Orden.candidatas(Datos.items("tv"))
        if (grupos.isEmpty()) {
            Dialogos.error(a, "Canales", "No he encontrado en esta lista ningún canal de los diales de Movistar Plus+ por su nombre. Puedes fijar cualquier canal manteniéndolo pulsado.")
            return
        }
        val pruebas = grupos.take(Orden.cuantosProbar(grupos, Datos.items("tv"))).sumOf { if (it.size > 1) it.size else 0 }
        val espera = Dialogos.progreso(a, "Buscando la versión más estable de cada canal…")
        val principal = Handler(Looper.getMainLooper())
        Thread {
            val elegidos = calcular(l, grupos, AtomicBoolean(false)) ?: return@Thread
            principal.post {
                if (a.isDestroyed) return@post
                espera.dismiss()
                aplicar(a, l, grupos, elegidos)
                alAcabar()
                Dialogos.error(a, "Canales ordenados", "Orden de los diales de Movistar Plus+, una versión de cada canal ($pruebas versiones probadas en los primeros diales). Los primeros:\n\n" +
                    elegidos.take(12).joinToString("\n") { "• " + it.nombre } +
                    "\n\nLas otras versiones quedan ocultas (puedes mostrarlas en Ajustes → Canales y grupos visibles). Se repite sola con cada actualización automática de la lista.")
            }
        }.start()
    }

    /** Elige la mejor versión de cada canal. null si se canceló a medias. Bloquea: fuera del hilo principal. */
    /** Hay alguna conexión libre en la cuenta (o no se puede saber: lista M3U o servidor que no lo dice). */
    private fun hayConexionLibre(l: Lista): Boolean {
        val c = Fuente.conexiones(l) ?: return true
        return c.first < c.second
    }

    /**
     * Prueba las versiones de cada canal. Con [vigilar] (la prueba automática), antes de cada canal se mira que
     * la cuenta tenga una conexión libre: si alguien está viendo la lista en otro aparato, se deja para otro momento.
     */
    private fun calcular(l: Lista, grupos: List<List<Item>>, cancelado: AtomicBoolean, vigilar: Boolean = false): List<Item>? {
        val aProbar = Orden.cuantosProbar(grupos, Datos.items("tv"))
        val elegidos = ArrayList<Item>()
        grupos.forEachIndexed { gi, cands ->
            if (cands.size == 1 || gi >= aProbar) { elegidos.add(cands[0]); return@forEachIndexed }
            if (vigilar && !hayConexionLibre(l)) return null
            // De las versiones que emiten, la de mejor calidad estable (HD antes que SD, FHD o 4K);
            // a igualdad, la que responde más rápido.
            val buenas = ArrayList<Pair<Item, Long>>()
            for (c in cands) {
                if (cancelado.get()) return null
                val t0 = System.nanoTime()
                val ok = funciona(l, c)
                val ms = (System.nanoTime() - t0) / 1_000_000
                if (ok) buenas.add(c to ms)
                if (l.tipo == "xtream") Thread.sleep(1200)
            }
            elegidos.add(buenas.minWithOrNull(compareBy<Pair<Item, Long>>({ Orden.rango(it.first.nombre) }, { it.second }))?.first ?: cands[0])
        }
        return elegidos
    }

    /** Guarda el orden (una versión por canal) y oculta las demás versiones. */
    private fun aplicar(c: android.content.Context, l: Lista, grupos: List<List<Item>>, elegidos: List<Item>) {
        val todasCand = grupos.flatten().map { it.id }.toSet()
        val idsElegidos = elegidos.map { it.id }.toSet()
        val otrosFijos = (Almacen.fijos(c, l.id) ?: mutableListOf()).filter { it !in todasCand }
        Almacen.guardarFijos(c, l.id, elegidos.map { it.id } + otrosFijos)
        val oc = Almacen.ocultos(c, l.id, "tv", "c")
        oc.addAll(todasCand - idsElegidos)
        oc.removeAll(idsElegidos)
        Almacen.guardarOcultos(c, l.id, "tv", "c", oc)
        c.getSharedPreferences("iptv", android.content.Context.MODE_PRIVATE).edit()
            .putLong("estables_${l.id}", System.currentTimeMillis()).apply()
    }

    private var enMarcha: AtomicBoolean? = null

    /**
     * Repite la prueba sola, sin avisos, si hace más de un día de la última. Solo con la app en el menú:
     * al abrir un canal se cancela (stopAutomatico), para no gastar la conexión que se está viendo.
     */
    // ---- Actualización de la lista (descargar de nuevo + ordenar y optimizar canales) ----

    private fun prefs(c: android.content.Context) = c.getSharedPreferences("iptv", android.content.Context.MODE_PRIVATE)

    val INTERVALOS = listOf(12 to "Cada 12 horas", 24 to "Cada 24 horas", 168 to "Una vez a la semana")

    fun horas(c: android.content.Context, l: Lista) = prefs(c).getInt("auto_horas_${l.id}", 24)
    fun ponerHoras(c: android.content.Context, l: Lista, h: Int) = prefs(c).edit().putInt("auto_horas_${l.id}", h).apply()
    fun textoIntervalo(c: android.content.Context, l: Lista) = INTERVALOS.firstOrNull { it.first == horas(c, l) }?.second ?: "Cada 24 horas"

    /** "hace 3 h", "hace 2 días"... desde la última actualización; null si nunca. */
    fun ultima(c: android.content.Context, l: Lista): String? {
        val t = prefs(c).getLong("actualizada_${l.id}", 0L)
        if (t == 0L) return null
        val min = (System.currentTimeMillis() - t) / 60000
        return when {
            min < 2 -> "ahora mismo"
            min < 60 -> "hace $min min"
            min < 48 * 60 -> "hace ${min / 60} h"
            else -> "hace ${min / 1440} días"
        }
    }

    private fun secciones(l: Lista) = if (l.tipo == "xtream") listOf("tv", "pelis", "series") else listOf("tv")

    /** Descarga de nuevo todas las secciones. Devuelve false si no se pudo (sin conexión, error del servidor...). */
    private fun descargarTodo(c: android.content.Context, l: Lista): Boolean = try {
        for (sec in secciones(l)) {
            val cont = Fuente.descargar(l, sec)
            Datos.guardar(c, l.id, sec, cont.grupos, cont.items)
        }
        prefs(c).edit().putLong("actualizada_${l.id}", System.currentTimeMillis()).apply()
        true
    } catch (e: Exception) { false }

    /** Ajustes → Actualizar lista: descarga y después ordena y optimiza los canales (con aviso de progreso). */
    fun actualizarLista(a: Activity, l: Lista, alAcabar: () -> Unit) {
        val espera = Dialogos.progreso(a, "Actualizando la lista…")
        val ctx = a.applicationContext
        Thread {
            val ok = descargarTodo(ctx, l)
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                espera.dismiss()
                if (!ok) { Dialogos.error(a, "No se pudo actualizar", "Comprueba la conexión e inténtalo de nuevo."); return@runOnUiThread }
                if (Orden.candidatas(Datos.items("tv")).isEmpty()) alAcabar() else elegirEstables(a, l, alAcabar)
            }
        }.start()
    }

    /**
     * Actualización automática según el intervalo elegido (12 h, 24 h o semanal), con la app en el menú.
     * Descarga la lista en todos los aparatos; la prueba de canales solo en la tele / Fire TV (en el móvil es fácil
     * que la lista se esté viendo a la vez en la tele) y solo si la cuenta tiene una conexión libre.
     */
    fun automatico(a: Activity, l: Lista, alAcabar: () -> Unit) {
        // Si nunca se ha actualizado con esta versión, se cuenta desde la última optimización de canales.
        val ultimaVez = prefs(a).getLong("actualizada_${l.id}", prefs(a).getLong("estables_${l.id}", 0L))
        val desde = System.currentTimeMillis() - ultimaVez
        if (desde < horas(a, l) * 3600_000L) return
        if (enMarcha != null) return
        val cancelado = AtomicBoolean(false)
        enMarcha = cancelado
        val ctx = a.applicationContext
        val tele = !Ui.esTactil(a)
        val principal = Handler(Looper.getMainLooper())
        Thread {
            var elegidos: List<Item>? = null
            var grupos: List<List<Item>> = emptyList()
            if (descargarTodo(ctx, l) && tele && !cancelado.get()) {
                grupos = Orden.candidatas(Datos.items("tv"))
                if (grupos.isNotEmpty() && hayConexionLibre(l)) elegidos = calcular(l, grupos, cancelado, vigilar = true)
            }
            principal.post {
                enMarcha = null
                val e = elegidos
                if (e != null && !cancelado.get()) aplicar(ctx, l, grupos, e)
                if (!a.isDestroyed) alAcabar()
            }
        }.start()
    }

    fun pararAutomatico() {
        enMarcha?.set(true)
        enMarcha = null
    }

    private fun resultado(a: Activity, l: Lista, total: Int, fallan: List<Item>, alAcabar: () -> Unit) {
        if (fallan.isEmpty()) {
            Dialogos.error(a, "Todo correcto", "Los $total canales responden.")
            return
        }
        val nombres = fallan.take(40).joinToString("\n") { "• " + it.nombre } + if (fallan.size > 40) "\n… y ${fallan.size - 40} más" else ""
        AlertDialog.Builder(a)
            .setTitle("No responden ${fallan.size} de $total canales")
            .setMessage(nombres + "\n\nPuede ser una caída momentánea. Si los ocultas, puedes volver a mostrarlos en Ajustes → Ocultar grupos y canales.")
            .setPositiveButton("Ocultarlos") { _, _ ->
                val oc = Almacen.ocultos(a, l.id, "tv", "c")
                oc.addAll(fallan.map { it.id })
                Almacen.guardarOcultos(a, l.id, "tv", "c", oc)
                alAcabar()
            }
            .setNegativeButton("Dejarlos", null)
            .show()
    }
}
