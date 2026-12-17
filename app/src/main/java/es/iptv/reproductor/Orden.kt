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
    /**
     * Orden de los diales de Movistar Plus+: 1 La 1, 2 La 2, 3 Antena 3, 4 Cuatro, 5 Telecinco, 6 laSexta,
     * 7 Movistar Plus+, 8 Vamos, 9 la autonómica (7 Región de Murcia) y, después, 24 Horas.
     * Primero se busca el nombre exacto.
     */
    private val PRINCIPALES = listOf(
        listOf("la 1", "la1", "tve 1", "tve1", "tve la 1", "tve"),
        listOf("la 2", "la2", "tve 2", "tve2", "tve la 2"),
        listOf("antena 3", "antena3"),
        listOf("cuatro"),
        listOf("telecinco", "tele 5", "tele5"),
        listOf("la sexta", "lasexta", "sexta"),
        // Dial 7: Movistar Plus+ (antes #0)
        listOf("movistar plus", "movistar", "movistarplus", "m plus", "0", "movistar plus 0", "movistar 0", "m 0"),
        // Dial 8: Vamos por M+
        listOf("vamos", "m vamos", "vamos por m", "movistar vamos", "movistar plus vamos"),
        // Dial 9: autonómica. 7 Región de Murcia ("7RM", "La 7", "7TV Región de Murcia"…)
        listOf("7rm", "7 rm", "la 7", "la7", "7tv", "7", "7 region de murcia", "7tv region de murcia", "la 7 region de murcia", "7 murcia"),
        // Canal 24 Horas de TVE
        listOf("24h", "24 h", "24 horas", "canal 24 horas", "canal 24h", "tve 24h", "tve 24 horas", "24h tve", "la 24h"),
    )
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

    /** Todas las versiones de cada generalista (La 1, La 2…), cada grupo ordenado de más a menos estable. */
    fun candidatas(items: List<Item>): List<List<Item>> {
        val limpios = items.map { it to limpiar(it.nombre) }
        return PRINCIPALES.mapNotNull { alias ->
            var hallados = limpios.filter { (_, n) -> n in alias }
            if (hallados.isEmpty()) {
                hallados = limpios.filter { (_, n) -> alias.filter { it.length > 4 }.any { n.startsWith("$it ") } }
            }
            hallados.map { it.first }.sortedBy { rango(it.nombre) }.takeIf { it.isNotEmpty() }
        }
    }

    /** Una versión de cada generalista, en su orden. */
    fun principales(items: List<Item>): List<String> = candidatas(items).map { it.first().id }

    /** Las demás versiones de las generalistas, que se ocultan para no repetir cadenas. */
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
        AlertDialog.Builder(a).setTitle(item.nombre)
            .setItems(acciones.map { it.first }.toTypedArray()) { _, k -> acciones[k].second() }
            .show()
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
                if (l.tipo == "xtream") Thread.sleep(1200)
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
            Dialogos.error(a, "Generalistas", "No he encontrado las generalistas (La 1, La 2, Antena 3, Cuatro, Telecinco, laSexta, Movistar Plus+, Vamos, 7RM, 24 Horas) por su nombre en esta lista. Puedes fijar cualquier canal manteniéndolo pulsado.")
            return
        }
        val pruebas = grupos.sumOf { if (it.size > 1) it.size else 0 }
        val espera = Dialogos.progreso(a, "Buscando la versión más estable de cada cadena…")
        val principal = Handler(Looper.getMainLooper())
        Thread {
            var hechas = 0
            val elegidos = grupos.map { cands ->
                if (cands.size == 1) return@map cands[0]
                // De las versiones que emiten, la de mejor calidad estable (HD antes que SD, FHD o 4K);
                // a igualdad, la que responde más rápido.
                val buenas = ArrayList<Pair<Item, Long>>()
                for (c in cands) {
                    val t0 = System.nanoTime()
                    val ok = funciona(l, c)
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    if (ok) buenas.add(c to ms)
                    hechas++
                    if (l.tipo == "xtream") Thread.sleep(1200)
                }
                buenas.minWithOrNull(compareBy<Pair<Item, Long>>({ Orden.rango(it.first.nombre) }, { it.second }))?.first ?: cands[0]
            }
            principal.post {
                if (a.isDestroyed) return@post
                espera.dismiss()
                val todasCand = grupos.flatten().map { it.id }.toSet()
                val otrosFijos = (Almacen.fijos(a, l.id) ?: mutableListOf()).filter { it !in todasCand }
                Almacen.guardarFijos(a, l.id, elegidos.map { it.id } + otrosFijos)
                val oc = Almacen.ocultos(a, l.id, "tv", "c")
                oc.addAll(todasCand - elegidos.map { it.id }.toSet())
                oc.removeAll(elegidos.map { it.id }.toSet())
                Almacen.guardarOcultos(a, l.id, "tv", "c", oc)
                alAcabar()
                Dialogos.error(a, "Generalistas listas", "Van primero, una versión de cada una ($pruebas versiones probadas):\n\n" +
                    elegidos.joinToString("\n") { "• " + it.nombre } +
                    "\n\nLas otras versiones quedan ocultas (puedes mostrarlas en Ajustes → Ocultar grupos y canales).")
            }
        }.start()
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
