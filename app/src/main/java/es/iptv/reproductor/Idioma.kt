package es.iptv.reproductor

import android.app.Activity
import androidx.appcompat.app.AlertDialog

/**
 * Detecta, por el nombre de los grupos y de cada canal, película o serie, lo que no está en castellano.
 * Las listas suelen marcarlo con un prefijo ("EN |", "|UK|", "FR:", "[VOSE]") o con el nombre del país en el grupo
 * ("ENGLISH MOVIES", "FRANCE", "ARABIC"). Lo que no lleva marca se deja como está.
 */
object Idioma {
    private val CASTELLANO = setOf("es", "esp", "spa", "spain", "espana", "castellano", "cast", "spanish")
    private val OTROS = setOf(
        "en", "eng", "uk", "us", "usa", "gb", "english", "fr", "fra", "fre", "france", "french", "de", "ger", "deu", "german",
        "deutsch", "deutschland", "it", "ita", "italia", "italy", "italian", "pt", "por", "portugal", "br", "brasil", "brazil",
        "ar", "ara", "arab", "arabic", "tr", "tur", "turk", "turkey", "turkiye", "nl", "ned", "dutch", "holland", "pl", "pol",
        "polska", "poland", "ru", "rus", "russia", "ro", "rom", "romania", "al", "alb", "albania", "gr", "greece", "greek",
        "in", "ind", "india", "hindi", "pk", "pak", "pakistan", "cat", "catala", "mx", "mex", "mexico", "lat", "latino",
        "latam", "latin", "exyu", "ex-yu", "yu", "se", "swe", "sweden", "no", "nor", "norway", "dk", "den", "denmark", "fi",
        "fin", "finland", "be", "bel", "belgium", "ch", "swiss", "at", "austria", "au", "aus", "australia", "ir", "iran",
        "persian", "kr", "korea", "kurd", "kurdish", "cn", "china", "chinese", "jp", "japan", "japanese", "ph", "filipino",
        "afr", "africa", "ca", "canada", "il", "israel", "hu", "hun", "hungary", "cz", "czech", "sk", "bg", "bulgaria",
        "hr", "croatia", "rs", "serbia", "ua", "ukraine", "vose", "vos", "vo", "sub", "subs", "subtitulado", "multisub",
    )
    /** En nombres de grupo también se mira la primera palabra (solo nombres largos de idioma o país, sin ambigüedad). */
    private val GRUPO_OTROS = OTROS.filter { it.length >= 4 || it in setOf("uk", "usa") }.toSet()
    private val GRUPO_CASTELLANO = setOf("spain", "espana", "castellano", "spanish", "espanol", "es")

    private val PREFIJO = Regex("^[\\[(|\\s]*([a-z\\-]{2,12})\\s*[\\])|:\\-]+")
    private val ENTRE_CORCHETES = Regex("[\\[(]([a-z\\-]{2,12})[\\])]")

    /** "es", "otro" o null si no se sabe. */
    fun de(texto: String, esGrupo: Boolean): String? {
        val n = Datos.normalizar(texto)
        val marcas = mutableListOf<String>()
        PREFIJO.find(n)?.let { marcas.add(it.groupValues[1]) }
        ENTRE_CORCHETES.findAll(n).forEach { marcas.add(it.groupValues[1]) }
        for (m in marcas) {
            val k = m.replace("-", "")
            if (k in CASTELLANO) return "es"
            if (k in OTROS || m in OTROS) return "otro"
        }
        if (esGrupo) {
            val primera = n.replace(Regex("[^a-z0-9 ]+"), " ").trim().split(" ").firstOrNull().orEmpty()
            if (primera in GRUPO_CASTELLANO) return "es"
            if (primera in GRUPO_OTROS) return "otro"
        }
        return null
    }

    data class Propuesta(val sec: String, val grupos: List<Grupo>, val items: List<Item>)

    /** Qué se ocultaría en cada sección (solo lo que ahora está visible). */
    fun propuesta(a: Activity, l: Lista): List<Propuesta> {
        val secs = if (l.tipo == "xtream") listOf("tv", "pelis", "series") else listOf("tv")
        return secs.filter { Datos.tiene(l.id, it) }.map { sec ->
            val og = Almacen.ocultos(a, l.id, sec, "g")
            val oc = Almacen.ocultos(a, l.id, sec, "c")
            val idiomaGrupo = Datos.grupos(sec).associate { it.id to de(it.nombre, true) }
            val grupos = Datos.grupos(sec).filter { it.id !in og && idiomaGrupo[it.id] == "otro" }
            val gruposFuera = grupos.map { it.id }.toSet()
            val items = Datos.items(sec).filter {
                it.id !in oc && it.grupoId !in og && it.grupoId !in gruposFuera && de(it.nombre, false) == "otro"
            }
            Propuesta(sec, grupos, items)
        }
    }

    /** Ajustes → "Ocultar lo que no está en castellano": resume lo que se ocultará y pide confirmación. */
    fun ocultarNoCastellano(a: Activity, l: Lista, alAcabar: () -> Unit) {
        val espera = Dialogos.progreso(a, "Revisando idiomas…")
        Thread {
            val ps = propuesta(a, l)
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                espera.dismiss()
                val total = ps.sumOf { it.grupos.size + it.items.size }
                if (total == 0) {
                    Dialogos.error(a, "Idioma", "No he encontrado grupos ni contenidos marcados en otro idioma.")
                    return@runOnUiThread
                }
                val resumen = ps.filter { it.grupos.isNotEmpty() || it.items.isNotEmpty() }.joinToString("\n\n") { p ->
                    val ejemplos = p.grupos.take(6).joinToString(", ") { it.nombre }
                    Secciones.titulo(p.sec) + ": " + p.grupos.size + " grupos y " + p.items.size + " elementos sueltos" +
                        if (ejemplos.isNotEmpty()) "\n(" + ejemplos + if (p.grupos.size > 6) "…)" else ")" else ""
                }
                AlertDialog.Builder(a)
                    .setTitle("¿Ocultar lo que no está en castellano?")
                    .setMessage(resumen + "\n\nSe ocultan también los marcados como latino, VOSE o subtitulados. " +
                        "Puedes volver a mostrarlo en Ajustes → Ocultar grupos y canales.")
                    .setPositiveButton("Ocultar") { _, _ ->
                        ps.forEach { p ->
                            if (p.grupos.isNotEmpty()) Almacen.guardarOcultos(a, l.id, p.sec, "g", Almacen.ocultos(a, l.id, p.sec, "g") + p.grupos.map { it.id })
                            if (p.items.isNotEmpty()) Almacen.guardarOcultos(a, l.id, p.sec, "c", Almacen.ocultos(a, l.id, p.sec, "c") + p.items.map { it.id })
                        }
                        alAcabar()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }.start()
    }
}
