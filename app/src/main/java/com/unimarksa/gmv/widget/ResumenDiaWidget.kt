package com.unimarksa.gmv.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.unimarksa.gmv.R
import com.unimarksa.gmv.activities.SplashActivity
import java.util.Locale

/**
 * Widget "Mi día" (compacto): % de la meta de ventas del mes, y pedidos y facturas de HOY.
 */
class ResumenDiaWidget : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        ResumenDiaWorker.programar(context)
        ResumenDiaWorker.ejecutarAhora(context)
    }

    override fun onDisabled(context: Context) = ResumenDiaWorker.cancelar(context)

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ResumenDiaWorker.programar(context)
        ids.forEach { actualizar(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACCION_REFRESCAR) {
            if (ResumenDiaRepositorio.refrescando(context)) return
            ResumenDiaRepositorio.marcarRefrescando(context, true)
            actualizarTodos(context)
            ResumenDiaWorker.ejecutarAhora(context)
        }
    }

    companion object {
        const val ACCION_REFRESCAR = "com.unimarksa.gmv.widget.RESUMEN_REFRESCAR"

        fun actualizarTodos(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, ResumenDiaWidget::class.java))
                .forEach { actualizar(context, manager, it) }
        }

        private fun moneda(v: Double) = String.format(Locale.US, "C$ %,.2f", v)

        private fun actualizar(context: Context, manager: AppWidgetManager, id: Int) {
            val d = ResumenDiaRepositorio.leer(context)
            val rv = RemoteViews(context.packageName, R.layout.widget_resumen_dia)

            rv.setOnClickPendingIntent(
                R.id.lyt_resumen_contenido,
                PendingIntent.getActivity(
                    context, 10,
                    Intent(context, SplashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )

            // Refrescar
            val refrescando = ResumenDiaRepositorio.refrescando(context) ||
                d.estado == ResumenDiaRepositorio.Estado.CARGANDO
            rv.setViewVisibility(R.id.iv_resumen_refrescar, if (refrescando) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.pb_resumen_refrescar, if (refrescando) View.VISIBLE else View.GONE)
            rv.setOnClickPendingIntent(
                R.id.btn_resumen_refrescar,
                PendingIntent.getBroadcast(
                    context, 11,
                    Intent(context, ResumenDiaWidget::class.java).setAction(ACCION_REFRESCAR),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )

            // Estado / aviso
            val aviso = when (d.estado) {
                ResumenDiaRepositorio.Estado.SIN_SESION -> "Inicia sesión en GMV"
                ResumenDiaRepositorio.Estado.SIN_CONEXION ->
                    if (d.actualizado > 0) "Sin conexión · datos de las ${hora(d.actualizado)}" else "Sin conexión"
                ResumenDiaRepositorio.Estado.CARGANDO -> "Cargando…"
                ResumenDiaRepositorio.Estado.OK -> "Actualizado ${hora(d.actualizado)}"
            }
            // Sin línea de estado (ocupa espacio): si no hay conexión o sesión se avisa en el % central
            rv.setContentDescription(R.id.btn_resumen_refrescar, "Actualizar. $aviso")

            // % de la meta de ventas del mes (texto, sin gráfica)
            rv.setTextViewText(R.id.tv_resumen_pct, when (d.estado) {
                ResumenDiaRepositorio.Estado.SIN_SESION -> "—"
                ResumenDiaRepositorio.Estado.SIN_CONEXION -> if (d.actualizado > 0) "${d.pctVentasMes.toInt()}%" else "⚠"
                else -> "${d.pctVentasMes.toInt()}%"
            })
            rv.setTextColor(R.id.tv_resumen_pct, ContextCompat.getColor(context,
                if (d.pctVentasMes >= 100) R.color.umk_success_claro else R.color.umk_paper))

            // Fecha a la que corresponden los datos (si quedaron de otro día por falta de conexión, se nota)
            rv.setTextViewText(R.id.tv_resumen_fecha, fechaDatos(d.actualizado))

            // Filas del día
            rv.setTextViewText(R.id.tv_resumen_pedidos, "${d.pedidosHoy} pedido${if (d.pedidosHoy == 1) "" else "s"}")
            rv.setTextViewText(R.id.tv_resumen_pedidos_monto, moneda(d.montoPedidosHoy))
            rv.setTextViewText(R.id.tv_resumen_facturas, "${d.facturasHoy} factura${if (d.facturasHoy == 1) "" else "s"}")
            rv.setTextViewText(R.id.tv_resumen_facturas_monto, moneda(d.montoFacturasHoy))

            manager.updateAppWidget(id, rv)
        }

        /** "HOY · LUN 24 NOV", "AYER · DOM 23 NOV" o "VIE 21 NOV". */
        private fun fechaDatos(millis: Long): String {
            val ref = if (millis > 0) java.util.Date(millis) else java.util.Date()
            val dia = com.unimarksa.gmv.tools.FechasRango.diaDe(com.unimarksa.gmv.tools.FechasRango.ISO.format(ref)) ?: return "HOY"
            val titulo = com.unimarksa.gmv.tools.FechasRango.tituloDia(dia)
            val c = java.util.Calendar.getInstance().apply { time = dia }
            val dias = arrayOf("DOM", "LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB")
            val meses = arrayOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC")
            val completo = "${dias[c.get(java.util.Calendar.DAY_OF_WEEK) - 1]} ${c.get(java.util.Calendar.DAY_OF_MONTH)} ${meses[c.get(java.util.Calendar.MONTH)]}"
            return if (titulo == "HOY" || titulo == "AYER") "$titulo · $completo" else completo
        }

        private fun hora(millis: Long): String =
            java.text.SimpleDateFormat("h:mm a", Locale.US).format(java.util.Date(millis)).lowercase()
    }
}
