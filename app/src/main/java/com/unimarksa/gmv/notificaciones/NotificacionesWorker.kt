package com.unimarksa.gmv.notificaciones

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.unimarksa.gmv.R
import com.unimarksa.gmv.activities.DashboardActivity
import com.unimarksa.gmv.activities.OrdenesClienteActivity
import com.unimarksa.gmv.activities.RecibosActivity
import com.unimarksa.gmv.activities.ReporteFacturacionActivity
import com.unimarksa.gmv.activities.SolicitudesActivity
import com.unimarksa.gmv.tools.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Avisos de ntfy (https://ntfy.unimarksa.com) por consulta periódica.
 *
 * Cada vendedor lee el topic `gmv-{ruta en minúsculas}` (ej. gmv-f06) con el access token que devuelve el login
 * (campo `token`). Cada ~15 min pide a ntfy los mensajes nuevos (`poll=1&since=...`) y
 * muestra uno por mensaje. El destino al tocarlo sale del primer tag reconocido:
 *   solicitud → Solicitudes · recibo → Recibos · factura → Reporte de facturación ·
 *   pedido → Órdenes · cualquier otro → Dashboard.
 *
 * ntfy guarda los mensajes 24 h, así que con este intervalo no se pierde ninguno
 * mientras el teléfono tenga red al menos una vez al día.
 */
class NotificacionesWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        SessionManager.init(ctx)
        val token = SessionManager.getNtfyToken()
        val ruta = SessionManager.getUsername()
        if (!SessionManager.isLoggedIn() || token.isBlank() || ruta.isBlank()) return Result.success()

        val desde = SessionManager.getNtfyDesde().takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000)
        val vistos = SessionManager.getNtfyVistos()
        // ntfy distingue mayúsculas: el permiso del usuario f06 es sobre gmv-f06
        val topic = PREFIJO_TOPIC + ruta.lowercase()

        val mensajes = try {
            withContext(Dispatchers.IO) { consultar(topic, token, desde) }
        } catch (e: AccesoDenegado) {
            return Result.success() // token vencido o sin permiso: reintentar no sirve
        } catch (e: IOException) {
            return Result.retry()
        }

        // `since` con un tiempo es inclusivo: los del mismo segundo ya mostrados se saltan por id
        val nuevos = mensajes.filter { it.tiempo > desde || (it.tiempo == desde && it.id !in vistos) }
        nuevos.forEach { mostrar(ctx, it) }

        val ultimo = (mensajes.maxOfOrNull { it.tiempo } ?: desde).coerceAtLeast(desde)
        val idsUltimo = mensajes.filter { it.tiempo == ultimo }.map { it.id }.toSet() +
            (if (ultimo == desde) vistos else emptySet())
        SessionManager.saveNtfyCursor(ultimo, idsUltimo)
        return Result.success()
    }

    private class AccesoDenegado : Exception()

    private data class Mensaje(
        val id: String,
        val tiempo: Long,
        val titulo: String,
        val texto: String,
        val tags: List<String>,
        val prioridad: Int
    )

    private fun consultar(topic: String, token: String, desde: Long): List<Mensaje> {
        val req = Request.Builder()
            .url("$NTFY_URL/$topic/json?poll=1&since=$desde")
            .header("Authorization", "Bearer $token")
            .build()
        cliente.newCall(req).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) throw AccesoDenegado()
            if (!resp.isSuccessful) throw IOException("ntfy ${resp.code}")
            // Respuesta NDJSON: un objeto JSON por línea
            return resp.body?.string().orEmpty().lineSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { linea -> runCatching { JSONObject(linea) }.getOrNull() }
                .filter { it.optString("event") == "message" }
                .map { o ->
                    val tags = o.optJSONArray("tags")
                    Mensaje(
                        id = o.optString("id"),
                        tiempo = o.optLong("time"),
                        titulo = o.optString("title").ifBlank { "GMV" },
                        texto = o.optString("message"),
                        tags = (0 until (tags?.length() ?: 0)).map { tags!!.optString(it).lowercase() },
                        prioridad = o.optInt("priority", 3)
                    )
                }
                .toList()
        }
    }

    private fun mostrar(ctx: Context, m: Mensaje) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        crearCanal(ctx)

        val destino = when {
            "solicitud" in m.tags -> SolicitudesActivity::class.java
            "recibo" in m.tags -> RecibosActivity::class.java
            "factura" in m.tags -> ReporteFacturacionActivity::class.java
            "pedido" in m.tags -> OrdenesClienteActivity::class.java
            else -> null
        }
        // Atrás desde la pantalla destino vuelve al Dashboard
        val pila = TaskStackBuilder.create(ctx).addNextIntent(Intent(ctx, DashboardActivity::class.java))
        if (destino != null) pila.addNextIntent(Intent(ctx, destino))
        val pending = pila.getPendingIntent(
            m.id.hashCode(), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(ContextCompat.getColor(ctx, R.color.umk_royal))
            .setContentTitle(m.titulo)
            .setContentText(m.texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.texto))
            .setPriority(if (m.prioridad >= 4) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setWhen(m.tiempo * 1000)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(ctx).notify(m.id.hashCode(), notif)
    }

    companion object {
        /** Servidor ntfy y prefijo del topic de cada vendedor (gmv-f06, gmv-f10...). */
        const val NTFY_URL = "https://ntfy.unimarksa.com"
        const val PREFIJO_TOPIC = "gmv-"

        private const val CANAL = "avisos_gmv"
        private const val PERIODICO = "ntfy_periodico"
        private const val UNICO = "ntfy_ahora"

        private val cliente by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        private fun crearCanal(ctx: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val canal = NotificationChannel(CANAL, "Avisos", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Solicitudes, recibos, facturas y avisos de la empresa"
            }
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
        }

        /** Consulta cada 15 min (mínimo de WorkManager) con red disponible. */
        fun programar(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<NotificacionesWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun ejecutarAhora(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                UNICO, ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<NotificacionesWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
            )
        }

        fun cancelar(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(PERIODICO)
            WorkManager.getInstance(ctx).cancelUniqueWork(UNICO)
        }
    }
}
