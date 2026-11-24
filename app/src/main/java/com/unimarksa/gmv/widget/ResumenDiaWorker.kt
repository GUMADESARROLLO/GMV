package com.unimarksa.gmv.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.SessionManager
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Llena el widget "Mi día":
 *  - Pedidos de hoy (get_ordenes) y su monto.
 *  - Facturas de hoy (reporte de facturación con desde = hasta = hoy) y su monto.
 *  - % de la meta de ventas del mes (stat_ruta).
 * Las consultas van en paralelo; si alguna falla se conserva el último dato bueno de ese bloque.
 */
class ResumenDiaWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        try {
            SessionManager.init(ctx)
            if (!SessionManager.isLoggedIn()) {
                ResumenDiaRepositorio.guardar(ctx, ResumenDiaRepositorio.Datos(estado = ResumenDiaRepositorio.Estado.SIN_SESION))
                return Result.success()
            }
            val anterior = ResumenDiaRepositorio.leer(ctx)
            val hoy = Calendar.getInstance()
            val hoyIso = FechasRango.ISO.format(hoy.time)
            val mes = hoy.get(Calendar.MONTH) + 1
            val anno = hoy.get(Calendar.YEAR)

            val (pedidos, facturas, ventas) = coroutineScope {
                val p = async { llamar<List<com.unimarksa.gmv.models.ItemPedidoCliente>> { ok, err -> ApiService.fetchOrdenes(ok, err) } }
                val f = async { llamar<List<com.unimarksa.gmv.models.ItemReporteFactura>> { ok, err -> ApiService.fetchReporteFacturacion(hoyIso, hoyIso, ok, err) } }
                val v = async { llamar<com.unimarksa.gmv.models.ItemStatVenta> { ok, err -> ApiService.fetchStatRuta(mes, anno, ok, err) } }
                Triple(p.await(), f.await(), v.await())
            }

            if (pedidos == null && facturas == null && ventas == null) {
                // Nada respondió: sin conexión (se conservan los números anteriores para mostrarlos atenuados)
                ResumenDiaRepositorio.guardar(ctx, anterior.copy(estado = ResumenDiaRepositorio.Estado.SIN_CONEXION))
                return Result.success()
            }

            fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

            var d = anterior.copy(estado = ResumenDiaRepositorio.Estado.OK, actualizado = System.currentTimeMillis())

            pedidos?.let { lista ->
                val deHoy = lista.filter { FechasRango.isoDe(it.fecha) == hoyIso }
                d = d.copy(pedidosHoy = deHoy.size, montoPedidosHoy = deHoy.sumOf { monto(it.monto) })
            }
            facturas?.let { lista ->
                val deHoy = lista.filter { FechasRango.isoDe(it.fecha)?.let { f -> f == hoyIso } ?: true }
                d = d.copy(facturasHoy = deHoy.size, montoFacturasHoy = deHoy.sumOf { monto(it.total) })
            }
            ventas?.let { v ->
                d = d.copy(pctVentasMes = if (v.metaVenta > 0) v.ventaReal / v.metaVenta * 100 else 0.0)
            }
            ResumenDiaRepositorio.guardar(ctx, d)
            return Result.success()
        } finally {
            ResumenDiaRepositorio.marcarRefrescando(ctx, false)
            ResumenDiaWidget.actualizarTodos(ctx)
        }
    }

    /** Convierte una llamada con callbacks de ApiService en suspendida; null si falla. */
    private suspend fun <T> llamar(fn: (ok: (T) -> Unit, err: (String) -> Unit) -> Unit): T? =
        suspendCancellableCoroutine { cont ->
            fn({ if (cont.isActive) cont.resume(it) }, { if (cont.isActive) cont.resume(null) })
        }

    companion object {
        private const val PERIODICO = "resumen_dia_periodico"
        private const val UNICO = "resumen_dia_ahora"

        /** Cada hora: pedidos y facturas cambian durante el día. */
        fun programar(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<ResumenDiaWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODICO, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun ejecutarAhora(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                UNICO, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ResumenDiaWorker>().build()
            )
        }

        fun cancelar(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(PERIODICO)
            WorkManager.getInstance(ctx).cancelUniqueWork(UNICO)
        }
    }
}
