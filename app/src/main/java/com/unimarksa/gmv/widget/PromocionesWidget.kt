package com.unimarksa.gmv.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.unimarksa.gmv.R
import com.unimarksa.gmv.activities.SplashActivity

/**
 * Widget de pantalla de inicio con las promociones del día, que rotan solas (AdapterViewFlipper).
 * Estados: cargando · promociones · sin promociones hoy · sin conexión (toca para reintentar).
 */
class PromocionesWidget : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        PromocionesWorker.programar(context)
        PromocionesWorker.ejecutarAhora(context)
    }

    override fun onDisabled(context: Context) {
        PromocionesWorker.cancelar(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        PromocionesWorker.programar(context) // por si el sistema canceló el trabajo
        ids.forEach { actualizar(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACCION_REFRESCAR) {
            // Con promociones en pantalla: se siguen mostrando mientras descarga; solo gira el botón
            if (PromocionesRepositorio.refrescando(context)) return
            PromocionesRepositorio.marcarRefrescando(context, true)
            actualizarTodos(context)
            PromocionesWorker.ejecutarAhora(context)
            return
        }
        if (intent.action == ACCION_REINTENTAR) {
            val datos = PromocionesRepositorio.leer(context)
            PromocionesRepositorio.guardar(context, datos.copy(estado = PromocionesRepositorio.Estado.CARGANDO))
            actualizarTodos(context)
            PromocionesWorker.ejecutarAhora(context)
        }
    }

    companion object {
        const val ACCION_REINTENTAR = "com.unimarksa.gmv.widget.REINTENTAR"
        const val ACCION_REFRESCAR = "com.unimarksa.gmv.widget.REFRESCAR"
        const val EXTRA_ARTICULO = "promo_articulo"

        fun actualizarTodos(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PromocionesWidget::class.java))
            ids.forEach { actualizar(context, manager, it) }
            // Recarga la lista del flipper con lo recién guardado
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(ids, R.id.flipper_promos)
        }

        private fun actualizar(context: Context, manager: AppWidgetManager, id: Int) {
            val datos = PromocionesRepositorio.leer(context)
            val rv = RemoteViews(context.packageName, R.layout.widget_promociones)

            val hayPromos = datos.estado == PromocionesRepositorio.Estado.OK && datos.promos.isNotEmpty()
            rv.setViewVisibility(R.id.flipper_promos, if (hayPromos) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.lyt_estado, if (hayPromos) View.GONE else View.VISIBLE)

            // Botón de refrescar: solo si hay promociones; gira (indicador) mientras descarga
            val refrescando = PromocionesRepositorio.refrescando(context)
            rv.setViewVisibility(R.id.btn_refrescar, if (hayPromos) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.iv_refrescar, if (refrescando) View.GONE else View.VISIBLE)
            rv.setViewVisibility(R.id.pb_refrescar, if (refrescando) View.VISIBLE else View.GONE)
            rv.setContentDescription(R.id.btn_refrescar,
                if (refrescando) "Actualizando promociones" else "Actualizar promociones")
            rv.setOnClickPendingIntent(
                R.id.btn_refrescar,
                PendingIntent.getBroadcast(
                    context, 3,
                    Intent(context, PromocionesWidget::class.java).setAction(ACCION_REFRESCAR),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )

            if (hayPromos) {
                val servicio = Intent(context, PromocionesWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
                }
                @Suppress("DEPRECATION")
                rv.setRemoteAdapter(R.id.flipper_promos, servicio)
                // Tocar una promo abre la app (la promo va en el extra por si luego se quiere navegar a ella)
                val plantilla = PendingIntent.getActivity(
                    context, 1,
                    Intent(context, SplashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                rv.setPendingIntentTemplate(R.id.flipper_promos, plantilla)
            } else {
                val (icono, titulo, detalle, reintentar) = when (datos.estado) {
                    PromocionesRepositorio.Estado.CARGANDO ->
                        Cuarteto(R.drawable.ic_schedule, "Cargando promociones…", "", false)
                    PromocionesRepositorio.Estado.VACIO, PromocionesRepositorio.Estado.OK ->
                        Cuarteto(R.drawable.ic_info, "Sin promociones hoy", "Toca para revisar", true)
                    PromocionesRepositorio.Estado.SIN_CONEXION ->
                        Cuarteto(R.drawable.ic_sin_senal, "Sin conexión", "Toca para reintentar", true)
                }
                rv.setImageViewResource(R.id.iv_estado, icono)
                rv.setTextViewText(R.id.tv_estado_titulo, titulo)
                rv.setTextViewText(R.id.tv_estado_detalle, detalle)
                rv.setViewVisibility(R.id.tv_estado_detalle, if (detalle.isEmpty()) View.GONE else View.VISIBLE)
                if (reintentar) {
                    val pi = PendingIntent.getBroadcast(
                        context, 2,
                        Intent(context, PromocionesWidget::class.java).setAction(ACCION_REINTENTAR),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    rv.setOnClickPendingIntent(R.id.lyt_estado, pi)
                }
            }
            manager.updateAppWidget(id, rv)
        }

        private data class Cuarteto(val icono: Int, val titulo: String, val detalle: String, val reintentar: Boolean)
    }
}
