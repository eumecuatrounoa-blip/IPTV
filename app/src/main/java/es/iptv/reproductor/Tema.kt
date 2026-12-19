package es.iptv.reproductor

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat

/** Tema de la app: oscuro (por defecto), claro o según el sistema. Se elige en Ajustes → Apariencia. */
object Tema {
    private val OPCIONES = listOf("oscuro" to "Oscuro", "claro" to "Claro", "sistema" to "Según el sistema")

    private fun clave(c: Context) = c.getSharedPreferences("iptv", Context.MODE_PRIVATE).getString("tema", "oscuro") ?: "oscuro"

    fun nombre(c: Context) = OPCIONES.firstOrNull { it.first == clave(c) }?.second ?: "Oscuro"

    private fun modo(c: Context) = when (clave(c)) {
        "claro" -> AppCompatDelegate.MODE_NIGHT_NO
        "sistema" -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        else -> AppCompatDelegate.MODE_NIGHT_YES
    }

    /** Llamar antes de super.onCreate en cada pantalla (menos el reproductor, que siempre es oscuro). */
    fun aplicar(c: Context) {
        val m = modo(c)
        if (AppCompatDelegate.getDefaultNightMode() != m) AppCompatDelegate.setDefaultNightMode(m)
    }

    /** Iconos de la barra de estado oscuros con el tema claro, y claros con el oscuro. */
    fun barras(a: Activity) {
        val oscuro = (a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(a.window, a.window.decorView).apply {
            isAppearanceLightStatusBars = !oscuro
            isAppearanceLightNavigationBars = !oscuro
        }
    }

    fun elegir(a: Activity) {
        Dialogos.menu(a, "Apariencia", OPCIONES.map { (k, t) -> if (k == clave(a)) "✓  $t" else t }) { i ->
            a.getSharedPreferences("iptv", Context.MODE_PRIVATE).edit().putString("tema", OPCIONES[i].first).apply()
            aplicar(a)   // las pantallas abiertas se repintan solas con el tema nuevo
        }
    }
}
