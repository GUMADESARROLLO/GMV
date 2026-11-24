package com.unimarksa.gmv.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.unimarksa.gmv.tools.Config
import com.unimarksa.gmv.tools.FechasRango
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Descarga las promociones activas de SAC (`GET {BASE_AWS}/api/Promociones`), se queda con las
 * vigentes hoy (fechaInicio ≤ hoy ≤ fechaFinal), baja y reduce sus imágenes al teléfono y
 * refresca el widget.
 *
 * Las imágenes se descargan en el momento porque SAC entrega URLs temporales (expiran en minutos):
 * guardar solo la URL dejaría el widget sin imágenes.
 *
 * Si no hay conexión: si ya hay promociones guardadas de hoy se siguen mostrando; si no, el
 * widget muestra "Sin conexión" con opción de reintentar.
 */
class PromocionesWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val anterior = PromocionesRepositorio.leer(ctx)
        try {
            descargar(ctx, anterior)
        } finally {
            // Pase lo que pase, el botón de refrescar deja de girar
            PromocionesRepositorio.marcarRefrescando(ctx, false)
            PromocionesWidget.actualizarTodos(ctx)
        }
    }

    private fun descargar(ctx: Context, anterior: PromocionesRepositorio.Datos): Result {
        try {
            val url = Config.BASE_AWS.trimEnd('/') + "/api/Promociones"
            val cuerpo = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
            val promos = filtrarVigentes(JSONArray(cuerpo))
            limpiarImagenes(ctx)
            val conImagen = promos.mapIndexed { i, p -> p.copy(imagen = descargarImagen(ctx, p.imagen, i)) }
            PromocionesRepositorio.guardar(
                ctx,
                PromocionesRepositorio.Datos(
                    if (conImagen.isEmpty()) PromocionesRepositorio.Estado.VACIO else PromocionesRepositorio.Estado.OK,
                    System.currentTimeMillis(),
                    conImagen
                )
            )
            return Result.success()
        } catch (e: Exception) {
            // Sin red o servidor caído: conservar lo de hoy si existe
            val deHoy = anterior.promos.isNotEmpty() && esDeHoy(anterior.actualizado)
            if (!deHoy) {
                PromocionesRepositorio.guardar(
                    ctx,
                    PromocionesRepositorio.Datos(PromocionesRepositorio.Estado.SIN_CONEXION, anterior.actualizado, emptyList())
                )
            }
            // Reintento automático con espera creciente solo en la ejecución manual/única
            return if (runAttemptCount < 3 && tags.contains(TAG_UNICO)) Result.retry() else Result.success()
        }
    }

    /** Solo promos con título y vigentes hoy. SAC devuelve todas las activas y, sin datos, un registro vacío. */
    private fun filtrarVigentes(arr: JSONArray): List<PromocionesRepositorio.Promo> {
        val hoy = FechasRango.hoySinHora()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val titulo = o.optString("titulo").trim()
            if (titulo.isEmpty()) return@mapNotNull null
            val inicio = FechasRango.diaDe(o.optString("fechaInicio"))
            val fin = FechasRango.diaDe(o.optString("fechaFinal"))
            if (inicio != null && inicio.time > hoy) return@mapNotNull null
            if (fin != null && fin.time < hoy) return@mapNotNull null
            PromocionesRepositorio.Promo(
                articulo = o.optString("articulo"),
                titulo = titulo,
                descripcion = o.optString("descripcion").trim(),
                fechaFinal = fin?.let { FechasRango.FECHA_CORTA.format(it) }.orEmpty(),
                imagen = o.optString("Imagen")
            )
        }
    }

    /** Descarga y reduce la imagen (≈640 px de ancho, JPEG) para usarla de fondo sin exceder el límite de los widgets. */
    private fun descargarImagen(ctx: Context, url: String, indice: Int): String {
        if (url.isBlank()) return ""
        return runCatching {
            val bytes = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return ""
                r.body?.bytes() ?: return ""
            }
            val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
            var muestra = 1
            while (limites.outWidth / (muestra * 2) >= ANCHO && limites.outHeight / (muestra * 2) >= ALTO) muestra *= 2
            val leida = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = muestra }) ?: return ""
            // Recorte central a 16:9 (480×270, la proporción del widget) y escala exacta.
            // Cada promoción viaja al launcher por IPC con límite ~1 MB: una foto de 640 px
            // cuadrada o vertical lo superaba y el launcher mostraba "Couldn't add widget".
            val proporcion = ANCHO.toFloat() / ALTO
            val (cw, ch) = if (leida.width.toFloat() / leida.height > proporcion)
                (leida.height * proporcion).toInt() to leida.height
            else leida.width to (leida.width / proporcion).toInt()
            val recorte = Bitmap.createBitmap(leida, (leida.width - cw) / 2, (leida.height - ch) / 2, cw, ch)
            val bmp = Bitmap.createScaledBitmap(recorte, ANCHO, ALTO, true)
            if (recorte != bmp) recorte.recycle()
            if (leida != recorte && leida != bmp) leida.recycle()
            val f = File(PromocionesRepositorio.dirImagenes(ctx), "promo_$indice.jpg")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            bmp.recycle()
            f.absolutePath
        }.getOrDefault("")
    }

    private fun limpiarImagenes(ctx: Context) {
        PromocionesRepositorio.dirImagenes(ctx).listFiles { f -> f.name.startsWith("promo_") }?.forEach { it.delete() }
    }

    private fun esDeHoy(millis: Long) =
        millis > 0 && FechasRango.ISO.format(Date(millis)) == FechasRango.ISO.format(Date())

    companion object {
        private const val TRABAJO_PERIODICO = "promociones_periodico"
        private const val TRABAJO_UNICO = "promociones_ahora"
        private const val TAG_UNICO = "promociones_unico"

        /** Tamaño de la imagen de fondo guardada: 480×270 en RGB_565 ≈ 250 KB por promoción. */
        private const val ANCHO = 480
        private const val ALTO = 270

        private val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Actualización cada 6 h mientras haya un widget en pantalla. */
        fun programar(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<PromocionesWorker>(6, TimeUnit.HOURS)
                .setConstraints(conRed)
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork(TRABAJO_PERIODICO, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** Descarga inmediata (al agregar el widget o al tocar "Reintentar"). Sin exigir red para poder marcar "Sin conexión". */
        fun ejecutarAhora(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<PromocionesWorker>().addTag(TAG_UNICO).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(TRABAJO_UNICO, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancelar(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(TRABAJO_PERIODICO)
            WorkManager.getInstance(ctx).cancelUniqueWork(TRABAJO_UNICO)
        }
    }
}
