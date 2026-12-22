package com.unimarksa.gmv.tools

import com.unimarksa.gmv.data.local.AppDatabase
import com.unimarksa.gmv.data.local.ReciboCartEntity
import com.unimarksa.gmv.models.ItemPagoFactura
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Pagos registrados que todavía no se envían. Se guardan juntos en el teléfono, pero cada
 * pago lleva su cliente y las pantallas del recibo solo trabajan con los del cliente abierto
 * (pagosDe / totalRecibidoDe / vaciarCliente).
 */
object PagoManager {
    private val _pagos = mutableListOf<ItemPagoFactura>()
    private var db: AppDatabase? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    /** Todos los pagos, de todos los clientes. */
    val pagos: List<ItemPagoFactura> get() = _pagos.toList()

    fun init(database: AppDatabase) {
        db = database
    }

    fun loadFromDb(onLoaded: () -> Unit = {}) {
        scope.launch {
            val items = db?.reciboCartDao()?.getAll() ?: emptyList()
            _pagos.clear()
            _pagos.addAll(items.map { it.toItemPagoFactura() })
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onLoaded()
            }
        }
    }

    /** Pagos de un cliente. Sin código (pantalla abierta sin cliente) devuelve todos. */
    fun pagosDe(codCliente: String): List<ItemPagoFactura> =
        if (codCliente.isBlank()) pagos else _pagos.filter { it.codCliente == codCliente }

    fun totalRecibidoDe(codCliente: String): Double = pagosDe(codCliente).sumOf { it.valorRecibido }

    fun add(pago: ItemPagoFactura) {
        _pagos.add(pago)
        scope.launch {
            db?.reciboCartDao()?.insert(pago.toReciboCartEntity())
        }
    }

    /** Reinserta un pago en su posición original (para "Deshacer"). */
    fun insertAt(index: Int, pago: ItemPagoFactura) {
        _pagos.add(index.coerceIn(0, _pagos.size), pago)
        scope.launch {
            db?.reciboCartDao()?.insert(pago.toReciboCartEntity())
        }
    }

    fun removeAt(index: Int) {
        if (index in _pagos.indices) {
            val removed = _pagos.removeAt(index)
            scope.launch {
                db?.reciboCartDao()?.deleteByFactura(removed.numero)
            }
        }
    }

    /** Cambia el pago de una factura ya cargada, en la misma posición. Borra e inserta en orden. */
    fun reemplazar(index: Int, pago: ItemPagoFactura) {
        if (index !in _pagos.indices) { add(pago); return }
        val anterior = _pagos[index]
        _pagos[index] = pago
        scope.launch {
            db?.reciboCartDao()?.deleteByFactura(anterior.numero)
            db?.reciboCartDao()?.insert(pago.toReciboCartEntity())
        }
    }

    /** Vacía solo los pagos de un cliente (sin código, vacía todo). */
    fun vaciarCliente(codCliente: String) {
        if (codCliente.isBlank()) { clear(); return }
        _pagos.removeAll { it.codCliente == codCliente }
        scope.launch {
            db?.reciboCartDao()?.deleteByCliente(codCliente)
        }
    }

    /**
     * Pagos guardados antes de que cada pago llevara su cliente (codCliente vacío):
     * se asignan al cliente cuando sus facturas aparecen en la ficha de ese cliente.
     */
    fun asignarHuerfanos(numerosFactura: Set<String>, codCliente: String) {
        if (codCliente.isBlank()) return
        var hubo = false
        _pagos.replaceAll { p ->
            if (p.codCliente.isBlank() && p.numero in numerosFactura) {
                hubo = true
                p.copy(codCliente = codCliente)
            } else p
        }
        if (hubo) scope.launch {
            db?.reciboCartDao()?.asignarCliente(numerosFactura.toList(), codCliente)
        }
    }

    fun clear() {
        _pagos.clear()
        scope.launch {
            db?.reciboCartDao()?.deleteAll()
        }
    }

    val count: Int get() = _pagos.size

    /** Números de factura que ya están en el recibo (de cualquier cliente). */
    val facturasEnRecibo: Set<String> get() = _pagos.map { it.numero }.toSet()

    fun indiceDe(numeroFactura: String): Int = _pagos.indexOfFirst { it.numero == numeroFactura }

    private fun ItemPagoFactura.toReciboCartEntity() = ReciboCartEntity(
        numeroFactura = numero,
        nc = nc,
        retencion = retencion,
        descuento = descuento,
        valorRecibido = valorRecibido,
        saldo = saldo,
        action = action,
        estado = estado,
        codCliente = codCliente
    )

    private fun ReciboCartEntity.toItemPagoFactura() = ItemPagoFactura(
        numero = numeroFactura,
        nc = nc,
        retencion = retencion,
        descuento = descuento,
        valorRecibido = valorRecibido,
        saldo = saldo,
        action = action,
        estado = estado,
        codCliente = codCliente
    )
}
