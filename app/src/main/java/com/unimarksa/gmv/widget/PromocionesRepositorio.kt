package com.unimarksa.gmv.widget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Caché local de las promociones del widget (archivo JSON + imágenes ya descargadas).
 * El widget nunca llama a la API: solo lee esto, así rota sin internet y sin gastar datos.
 */
object PromocionesRepositorio {

    enum class Estado { CARGANDO, OK, VACIO, SIN_CONEXION }

    data class Promo(
        val articulo: String,
        val titulo: String,
        val descripcion: String,
        val fechaFinal: String,
        /** Ruta local de la imagen (PNG ya reducido) o vacío. */
        val imagen: String
    )

    data class Datos(val estado: Estado, val actualizado: Long, val promos: List<Promo>)

    private fun dir(ctx: Context) = File(ctx.filesDir, "promos").apply { mkdirs() }
    private fun archivo(ctx: Context) = File(dir(ctx), "promos.json")

    fun dirImagenes(ctx: Context) = dir(ctx)

    /** Marca de "descargando ahora" (para mostrar el indicador en el botón de refrescar). */
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget_promociones", Context.MODE_PRIVATE)
    /** Se guarda la hora de inicio: si el proceso muere a medio descargar, a los 60 s deja de contar como "refrescando". */
    fun refrescando(ctx: Context): Boolean {
        val desde = prefs(ctx).getLong("refrescando_desde", 0L)
        return desde > 0 && System.currentTimeMillis() - desde < 60_000
    }
    fun marcarRefrescando(ctx: Context, valor: Boolean) =
        prefs(ctx).edit().putLong("refrescando_desde", if (valor) System.currentTimeMillis() else 0L).apply()

    fun leer(ctx: Context): Datos {
        val f = archivo(ctx)
        if (!f.exists()) return Datos(Estado.CARGANDO, 0L, emptyList())
        return runCatching {
            val o = JSONObject(f.readText())
            val arr = o.optJSONArray("items") ?: JSONArray()
            val promos = (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                Promo(
                    articulo = p.optString("articulo"),
                    titulo = p.optString("titulo"),
                    descripcion = p.optString("descripcion"),
                    fechaFinal = p.optString("fechaFinal"),
                    imagen = p.optString("imagen")
                )
            }
            Datos(
                runCatching { Estado.valueOf(o.optString("estado")) }.getOrDefault(Estado.SIN_CONEXION),
                o.optLong("actualizado"),
                promos
            )
        }.getOrDefault(Datos(Estado.SIN_CONEXION, 0L, emptyList()))
    }

    fun guardar(ctx: Context, datos: Datos) {
        val arr = JSONArray()
        datos.promos.forEach { p ->
            arr.put(JSONObject().apply {
                put("articulo", p.articulo)
                put("titulo", p.titulo)
                put("descripcion", p.descripcion)
                put("fechaFinal", p.fechaFinal)
                put("imagen", p.imagen)
            })
        }
        val o = JSONObject().apply {
            put("estado", datos.estado.name)
            put("actualizado", datos.actualizado)
            put("items", arr)
        }
        // Escritura atómica: el widget puede estar leyendo al mismo tiempo
        val tmp = File(dir(ctx), "promos.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(archivo(ctx))
    }
}
