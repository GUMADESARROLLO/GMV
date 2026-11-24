package com.unimarksa.gmv.widget

import android.content.Context
import org.json.JSONObject

/**
 * Datos del widget "Mi día" guardados en el teléfono (el widget solo lee esto; el worker lo llena).
 */
object ResumenDiaRepositorio {

    enum class Estado { CARGANDO, OK, SIN_CONEXION, SIN_SESION }

    data class Datos(
        val estado: Estado = Estado.CARGANDO,
        val actualizado: Long = 0L,
        val pedidosHoy: Int = 0,
        val montoPedidosHoy: Double = 0.0,
        val facturasHoy: Int = 0,
        val montoFacturasHoy: Double = 0.0,
        /** % de la meta de ventas del mes (0..100+) */
        val pctVentasMes: Double = 0.0,
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget_resumen_dia", Context.MODE_PRIVATE)

    fun leer(ctx: Context): Datos {
        val raw = prefs(ctx).getString("datos", null) ?: return Datos()
        return runCatching {
            val o = JSONObject(raw)
            Datos(
                estado = runCatching { Estado.valueOf(o.optString("estado")) }.getOrDefault(Estado.SIN_CONEXION),
                actualizado = o.optLong("actualizado"),
                pedidosHoy = o.optInt("pedidosHoy"),
                montoPedidosHoy = o.optDouble("montoPedidosHoy", 0.0),
                facturasHoy = o.optInt("facturasHoy"),
                montoFacturasHoy = o.optDouble("montoFacturasHoy", 0.0),
                pctVentasMes = o.optDouble("pctVentasMes", 0.0)
            )
        }.getOrDefault(Datos(estado = Estado.SIN_CONEXION))
    }

    fun guardar(ctx: Context, d: Datos) {
        val o = JSONObject().apply {
            put("estado", d.estado.name)
            put("actualizado", d.actualizado)
            put("pedidosHoy", d.pedidosHoy)
            put("montoPedidosHoy", d.montoPedidosHoy)
            put("facturasHoy", d.facturasHoy)
            put("montoFacturasHoy", d.montoFacturasHoy)
            put("pctVentasMes", d.pctVentasMes)
        }
        prefs(ctx).edit().putString("datos", o.toString()).apply()
    }

    /** Igual que en promociones: hora de inicio de la descarga, caduca a los 60 s. */
    fun refrescando(ctx: Context): Boolean {
        val desde = prefs(ctx).getLong("refrescando_desde", 0L)
        return desde > 0 && System.currentTimeMillis() - desde < 60_000
    }

    fun marcarRefrescando(ctx: Context, valor: Boolean) =
        prefs(ctx).edit().putLong("refrescando_desde", if (valor) System.currentTimeMillis() else 0L).apply()
}
