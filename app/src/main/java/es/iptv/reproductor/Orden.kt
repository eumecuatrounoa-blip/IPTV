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
    /** Por orden: La 1, La 2, Antena 3, Cuatro, Telecinco, laSexta. Primero se busca el nombre exacto. */
    private val PRINCIPALES = listOf(
        listOf("la 1", "la1", "tve 1", "tve1", "tve la 1", "tve"),
        listOf("la 2", "la2", "tve 2", "tve2", "tve la 2"),
        listOf("antena 3", "antena3"),
        listOf("cuatro"),
        listOf("telecinco", "tele 5", "tele5"),
        listOf("la sexta", "lasexta", "sexta"),
    )
    private val ETIQUETAS = setOf(
        "es", "esp", "spain", "espana", "hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "h265", "h264",
        "1080", "1080p", "720", "720p", "50fps", "60fps", "fps", "backup", "bk", "ott", "vip", "live", "tv",
    )

    /** "|ES| ANTENA 3 FHD" -> "antena 3". */
    fun limpiar(nombre: String): String =
        Datos.normalizar(nombre).replace(Regex("[^a-z0-9]+"), " ").trim()
            .split(" ").filter { it.isNotEmpty() && it !in ETIQUETAS }.joinToString(" ")

    /** Ids de las generalistas en la lista, en su orden (hasta 3 versiones de cada una: HD, SD…). */
    fun principales(items: List<Item>): List<String> {
        val limpios = items.map { it to limpiar(it.nombre) }
        val salida = LinkedHashSet<String>()
        PRINCIPALES.forEach { alias ->
            var hallados = limpios.filter { (_, n) -> n in alias }
            if (hallados.isEmpty()) {
                hallados = limpios.filter { (_, n) -> alias.filter { it.length > 4 }.any { n.startsWith("$it ") } }
            }
            hallados.take(3).forEach { salida.add(it.first.id) }
        }
        return salida.toList()
    }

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
