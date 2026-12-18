package es.iptv.reproductor

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Copia de seguridad: listas (con sus contraseñas), lo oculto, el orden, "Seguir viendo" y los ajustes,
 * en un archivo JSON. Sirve para no perder nada al reinstalar o para pasarlo de la tele al móvil.
 */
object Copia {
    const val NOMBRE = "ReproductorIPTV-copia.json"
    private val PREFERENCIAS = listOf("iptv", "iptv_historial")

    /** Carpeta Descargas (Fire TV y Android hasta el 9 la usan directamente). */
    fun archivoDescargas(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), NOMBRE)

    fun contenido(c: Context): String {
        val o = JSONObject().put("app", "ReproductorIPTV").put("version", 1).put("fecha", System.currentTimeMillis())
        PREFERENCIAS.forEach { nombre ->
            val datos = JSONObject()
            c.getSharedPreferences(nombre, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                val e = when (v) {
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    else -> null
                }
                if (e != null) datos.put(k, e)
            }
            o.put(nombre, datos)
        }
        return o.toString()
    }

    /** Escribe la copia en lo que el usuario eligió (selector de archivos). */
    fun escribir(a: Activity, uri: Uri) {
        try {
            a.contentResolver.openOutputStream(uri, "wt")?.use { it.write(contenido(a).toByteArray()) }
            Dialogos.error(a, "Copia guardada", "La copia de seguridad se ha guardado. Contiene las contraseñas de tus listas: no la compartas.")
        } catch (e: Exception) {
            Dialogos.error(a, "No se pudo guardar", e.message)
        }
    }

    /** Sin selector de archivos (muchas Fire TV no tienen): directamente en Descargas. */
    fun escribirEnDescargas(a: Activity) {
        try {
            val texto = contenido(a).toByteArray()
            if (Build.VERSION.SDK_INT >= 29) {
                val valores = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, NOMBRE)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = a.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, valores)
                    ?: throw Exception("No se pudo crear el archivo")
                a.contentResolver.openOutputStream(uri)?.use { it.write(texto) }
            } else {
                archivoDescargas().apply { parentFile?.mkdirs() }.writeBytes(texto)
            }
            Dialogos.error(a, "Copia guardada", "Guardada en la carpeta Descargas como «$NOMBRE».\n\nContiene las contraseñas de tus listas: no la compartas.")
        } catch (e: Exception) {
            Dialogos.error(a, "No se pudo guardar", e.message)
        }
    }

    fun leer(a: Activity, uri: Uri) {
        try {
            val texto = a.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: throw Exception("No se pudo abrir")
            confirmar(a, texto)
        } catch (e: Exception) {
            Dialogos.error(a, "No se pudo leer la copia", e.message)
        }
    }

    fun leerDeDescargas(a: Activity) {
        try {
            val f = archivoDescargas()
            if (!f.exists()) throw Exception("No hay ninguna copia «$NOMBRE» en la carpeta Descargas.")
            confirmar(a, f.readText())
        } catch (e: Exception) {
            Dialogos.error(a, "No se pudo leer la copia", e.message)
        }
    }

    private fun confirmar(a: Activity, texto: String) {
        val o = JSONObject(texto)
        if (o.optString("app") != "ReproductorIPTV") throw Exception("Este archivo no es una copia de esta app.")
        val fecha = java.text.SimpleDateFormat("d 'de' MMMM 'de' yyyy, HH:mm", java.util.Locale("es", "ES")).format(java.util.Date(o.optLong("fecha")))
        AlertDialog.Builder(a)
            .setTitle("¿Recuperar la copia?")
            .setMessage("Copia del $fecha.\n\nSe sustituirán tus listas, lo oculto, el orden y «Seguir viendo» por los de la copia. La app se reiniciará.")
            .setPositiveButton("Recuperar") { _, _ -> restaurar(a, o) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun restaurar(a: Activity, o: JSONObject) {
        PREFERENCIAS.forEach { nombre ->
            val datos = o.optJSONObject(nombre) ?: return@forEach
            val e = a.getSharedPreferences(nombre, Context.MODE_PRIVATE).edit().clear()
            datos.keys().forEach { k ->
                val x = datos.getJSONObject(k)
                when (x.optString("t")) {
                    "s" -> e.putString(k, x.getString("v"))
                    "set" -> { val arr = x.getJSONArray("v"); e.putStringSet(k, (0 until arr.length()).map { arr.getString(it) }.toHashSet()) }
                    "l" -> e.putLong(k, x.getLong("v"))
                    "i" -> e.putInt(k, x.getInt("v"))
                    "b" -> e.putBoolean(k, x.getBoolean("v"))
                    "f" -> e.putFloat(k, x.getDouble("v").toFloat())
                }
            }
            e.commit()
        }
        // Se borran las copias de canales descargados y se reinicia la app para empezar limpia con la copia.
        a.filesDir.listFiles()?.filter { it.name.startsWith("cache_") || it.name.startsWith("guia_") }?.forEach { it.delete() }
        a.startActivity(Intent(a, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ Runtime.getRuntime().exit(0) }, 400)
    }
}
