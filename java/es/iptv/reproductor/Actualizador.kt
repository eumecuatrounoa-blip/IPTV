package es.iptv.reproductor

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File

/**
 * Aviso de actualización: mira la última versión publicada en GitHub (Releases).
 * Si es más nueva, ofrece descargarla e instalarla encima (Android pide confirmar).
 */
object Actualizador {
    private const val UNA_HORA = 3600 * 1000L

    /** Al abrir la app y al volver a ella; como mucho una vez cada hora para no pedirlo sin parar. */
    fun comprobarSiToca(a: Activity) {
        val p = a.getSharedPreferences("iptv", Activity.MODE_PRIVATE)
        if (System.currentTimeMillis() - p.getLong("ultima_comprobacion", 0) < UNA_HORA) return
        p.edit().putLong("ultima_comprobacion", System.currentTimeMillis()).apply()
        comprobar(a, avisarSiNoHay = false)
    }

    fun comprobar(a: Activity, avisarSiNoHay: Boolean) {
        val repo = BuildConfig.REPO_GITHUB
        if (repo.isBlank()) {
            if (avisarSiNoHay) Dialogos.error(a, "Actualizaciones", "Esta copia no se compiló en GitHub, así que no puede buscar versiones nuevas.")
            return
        }
        Thread {
            try {
                val o = JSONObject(Fuente.leer("https://api.github.com/repos/$repo/releases/latest"))
                val numero = o.optString("tag_name").removePrefix("v").toIntOrNull() ?: 0
                val assets = o.optJSONArray("assets")
                var url = ""
                if (assets != null) for (i in 0 until assets.length()) {
                    val x = assets.getJSONObject(i)
                    if (x.optString("name").endsWith(".apk")) { url = x.optString("browser_download_url"); break }
                }
                a.runOnUiThread {
                    if (a.isDestroyed) return@runOnUiThread
                    if (numero > BuildConfig.VERSION_CODE && url.isNotEmpty()) ofrecer(a, numero, url)
                    else if (avisarSiNoHay) Dialogos.error(a, "Actualizaciones", "Tienes la última versión (1.${BuildConfig.VERSION_CODE}).")
                }
            } catch (e: Exception) {
                if (avisarSiNoHay) a.runOnUiThread {
                    Dialogos.error(a, "Actualizaciones", "No se pudo comprobar. Si el repositorio de GitHub es privado, la app no puede ver las versiones nuevas.\n\n" + (e.message ?: ""))
                }
            }
        }.start()
    }

    private fun ofrecer(a: Activity, numero: Int, url: String) {
        AlertDialog.Builder(a)
            .setTitle("Hay una versión nueva")
            .setMessage("Tienes la 1.${BuildConfig.VERSION_CODE} y está disponible la 1.$numero. ¿La descargo e instalo? Tus listas y ajustes se mantienen.")
            .setPositiveButton("Actualizar") { _, _ -> descargar(a, url) }
            .setNegativeButton("Ahora no", null)
            .show()
    }

    private fun descargar(a: Activity, url: String) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(a)
                .setTitle("Falta un permiso")
                .setMessage("Para instalar la actualización, permite a esta app «Instalar apps desconocidas» y vuelve a pulsar Actualizar.")
                .setPositiveButton("Abrir ajustes") { _, _ ->
                    a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
                }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        val espera = Dialogos.progreso(a, "Descargando actualización…")
        Thread {
            try {
                val bytes = Fuente.leerBytes(url)
                val carpeta = File(a.cacheDir, "actualizaciones").apply { mkdirs() }
                val apk = File(carpeta, "actualizacion.apk")
                apk.writeBytes(bytes)
                a.runOnUiThread {
                    if (a.isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    // Android 7 o más: enlace seguro (FileProvider). Android 5-6 (Fire TV antiguos): archivo en almacenamiento externo.
                    val uri = if (android.os.Build.VERSION.SDK_INT >= 24) FileProvider.getUriForFile(a, a.packageName + ".archivos", apk)
                    else {
                        val fuera = File(a.getExternalFilesDir(null) ?: a.cacheDir, "actualizacion.apk")
                        apk.copyTo(fuera, overwrite = true)
                        Uri.fromFile(fuera)
                    }
                    val instalar = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    a.startActivity(instalar)
                }
            } catch (e: Exception) {
                a.runOnUiThread {
                    if (a.isDestroyed) return@runOnUiThread
                    espera.dismiss()
                    Dialogos.error(a, "No se pudo descargar", e.message)
                }
            }
        }.start()
    }
}
