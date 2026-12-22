package com.unimarksa.gmv.tools

import android.content.Context
import com.unimarksa.gmv.data.local.AppDatabase
import com.unimarksa.gmv.data.local.OrderEntity
import com.unimarksa.gmv.data.local.OrderItemEntity
import com.unimarksa.gmv.models.PedidoServidor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Pedido + líneas para el detalle y la impresión (las dos pantallas muestran lo mismo):
 * - con [codigo] (pedido del servidor): get_detalle_pedido; sin señal, la copia del teléfono con ese código.
 * - sin código (pedido que nunca llegó al servidor): la copia del teléfono por [orderId].
 * [onResult] llega en el hilo principal; pedido null = no se encontró.
 */
object PedidoCargador {

    private val scope = CoroutineScope(Dispatchers.IO)

    fun cargar(
        context: Context,
        codigo: String?,
        orderId: Long,
        onResult: (OrderEntity?, List<OrderItemEntity>) -> Unit
    ) {
        val db = AppDatabase.getInstance(context.applicationContext)
        if (codigo.isNullOrBlank()) { local(db, null, orderId, onResult); return }
        ApiService.fetchDetallePedido(
            codigo = codigo,
            onResult = { pedido ->
                if (pedido != null && pedido.lineas.isNotEmpty()) {
                    val (order, items) = aEntidades(pedido)
                    onResult(order, items)
                } else {
                    local(db, codigo, orderId, onResult)
                }
            },
            onError = { local(db, codigo, orderId, onResult) }
        )
    }

    private fun local(
        db: AppDatabase,
        codigo: String?,
        orderId: Long,
        onResult: (OrderEntity?, List<OrderItemEntity>) -> Unit
    ) {
        scope.launch {
            val order = codigo?.let { db.orderDao().getOrderByCodigo(it) }
                ?: orderId.takeIf { it != -1L }?.let { db.orderDao().getOrderById(it) }
            val items = order?.let { db.orderDao().getItemsByOrderId(it.id) }.orEmpty()
            withContext(Dispatchers.Main) { onResult(order, items) }
        }
    }

    private fun aEntidades(p: PedidoServidor): Pair<OrderEntity, List<OrderItemEntity>> {
        val items = p.lineas.map { l ->
            OrderItemEntity(
                orderId = 0,
                codArticulo = l.articulo,
                nombre = l.descripcion,
                cantidad = l.cantidad,
                precio = if (l.cantidad > 0) l.subtotal / l.cantidad else 0.0,
                lineaSubtotal = l.subtotal,
                bonificado = l.bonificado
            )
        }
        // get_detalle_pedido da la fecha como "dd/MM/yyyy HH:mm"
        val fecha = runCatching { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).parse(p.fecha)?.time }
            .getOrNull() ?: System.currentTimeMillis()
        val order = OrderEntity(
            codigo = p.codigo,
            clienteCodigo = p.codCliente,
            clienteNombre = p.cliente,
            clienteDireccion = p.direccion,
            fechaCreacion = fecha,
            total = if (p.total > 0) p.total else items.sumOf { it.lineaSubtotal },
            estado = "enviado",
            observaciones = p.comentario
        )
        return order to items
    }
}
