package com.unimarksa.gmv.models

import java.io.Serializable

/**
 * Respuesta de get_detalle_factura: líneas de la factura y DESC_EXCEPCION, que autoriza el
 * descuento por cancelación aunque la factura esté vencida.
 */
data class DetalleFactura(
    val items: List<ItemDetalleFactura>,
    val descExcepcion: Boolean = false
)

data class ItemDetalleFactura(
    val articulo: String,
    val descripcion: String,
    val cantidad: String,
    val venta: String,
    val imagen: String = "",
    val observaciones: String = ""
) : Serializable {
    val esBonificado: Boolean get() = venta.replace(",", "").trim().toDoubleOrNull() == 0.0
    val ventaNumerica: Double get() = venta.replace(",", "").trim().toDoubleOrNull() ?: 0.0
}
