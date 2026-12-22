package com.unimarksa.gmv.models

data class ItemPedidoCliente(
    val id: Long = -1,
    val numero: String = "",
    val fecha: String = "",
    val monto: String = "0.00",
    val estado: String = "",
    val articulos: String = "0",
    val cliente: String = "",
    val codCliente: String = "",
    /** Estado de tbl_order según el servidor ("0" pendiente, "1" procesado, "2" cancelado); null = no está en el servidor. */
    val statusServidor: String? = null,
    /** Fecha en que se modificó desde la app ("" = nunca). */
    val editado: String = ""
) {
    /** Solo se edita lo que el servidor confirma que SAC aún no tomó. */
    val editable: Boolean get() = statusServidor == "0" && numero.isNotBlank()
}

/** Pedido tal como está en el servidor, para cargarlo al carrito y editarlo. */
data class PedidoServidor(
    val codigo: String,
    val ruta: String,
    val status: String,
    val estado: String,
    val codCliente: String,
    val cliente: String,
    val comentario: String,
    val lineas: List<LineaPedido>,
    /** "dd/MM/yyyy HH:mm" tal como lo da get_detalle_pedido. */
    val fecha: String = "",
    val total: Double = 0.0,
    val direccion: String = ""
)

data class LineaPedido(
    val cantidad: Int,
    val articulo: String,
    val descripcion: String,
    val bonificado: String?,
    val subtotal: Double
)

/** Resultado de update_order. */
sealed class ResultadoEdicion {
    object Actualizado : ResultadoEdicion()
    /** SAC ya lo procesó/canceló o ya no existe: no se aplicó nada. */
    data class Rechazado(val mensaje: String) : ResultadoEdicion()
    /** Sin señal o error del servidor: se puede reintentar. */
    data class SinConexion(val mensaje: String) : ResultadoEdicion()
}
