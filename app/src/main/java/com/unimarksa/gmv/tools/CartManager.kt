package com.unimarksa.gmv.tools

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.unimarksa.gmv.data.local.AppDatabase
import com.unimarksa.gmv.data.local.CartEntity
import com.unimarksa.gmv.data.local.CartItemEntity
import com.unimarksa.gmv.data.local.OrderEntity
import com.unimarksa.gmv.data.local.OrderItemEntity
import com.unimarksa.gmv.models.ItemCarrito
import com.unimarksa.gmv.models.ItemCliente
import com.unimarksa.gmv.models.ItemProducto
import com.unimarksa.gmv.models.PedidoServidor
import com.unimarksa.gmv.models.ResultadoEdicion
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

object CartManager {
    private val _items = MutableLiveData<MutableList<ItemCarrito>>(mutableListOf())
    val items: LiveData<MutableList<ItemCarrito>> = _items

    private val _cartCount = MutableLiveData(0)
    val cartCount: LiveData<Int> = _cartCount

    var ivaPorcentaje: Double = 0.0
        private set

    var currentCliente: ItemCliente? = null
        private set

    private var currentCartId: Long? = null

    /** Pedido ya enviado que se está modificando (null = carrito normal). */
    data class Edicion(val codigo: String, val observaciones: String)

    /**
     * En edición las líneas viven solo en memoria (currentCartId = null): no se mezclan con el
     * borrador del cliente en Room, y si la app se cierra el pedido del servidor queda intacto.
     */
    var edicion: Edicion? = null
        private set
    private val scope = CoroutineScope(Dispatchers.IO)
    private var db: AppDatabase? = null
    private var deviceHash: Int = 0

    val currentItems: List<ItemCarrito>
        get() = _items.value ?: emptyList()

    fun init(database: AppDatabase, androidId: String? = null) {
        db = database
        deviceHash = androidId?.hashCode() ?: 0
    }

    fun setIva(porcentaje: Double) {
        ivaPorcentaje = porcentaje
    }

    fun setCliente(cliente: ItemCliente?) {
        currentCliente = cliente
    }

    /**
     * Subtotal del pedido en curso de ESTE cliente. El carrito en memoria puede ser de otro
     * cliente (el último que se abrió), así que solo se usa si es del mismo y no es una edición;
     * si no, se lee su carrito guardado en Room.
     */
    fun subtotalDe(codCliente: String, onResult: (Double) -> Unit) {
        if (edicion == null && currentCliente?.codCliente == codCliente) {
            onResult(subtotal)
            return
        }
        val database = db ?: return onResult(0.0)
        scope.launch {
            val valor = runCatching { database.cartDao().subtotalCliente(codCliente) }.getOrDefault(0.0)
            kotlinx.coroutines.withContext(Dispatchers.Main) { onResult(valor) }
        }
    }

    fun switchToClient(cliente: ItemCliente) {
        val database = db ?: return
        // Empezar un pedido nuevo descarta una edición a medias
        if (edicion != null) terminarEdicion()
        // Save current cart items to Room
        saveCurrentCart()
        // Set current cliente with real data
        currentCliente = cliente
        // Clear in-memory
        _items.value = mutableListOf()
        _cartCount.value = 0
        currentCartId = null
        // Load existing cart for new client
        scope.launch {
            val cart = database.cartDao().getActiveCart(cliente.codCliente)
            if (cart != null) {
                currentCartId = cart.id
                val items = database.cartDao().getItems(cart.id)
                val carritoItems = items.map { it.toItemCarrito() }
                _items.postValue(carritoItems.toMutableList())
                _cartCount.postValue(carritoItems.size)
            } else {
                val newId = database.cartDao().createCart(
                    CartEntity(clienteCodigo = cliente.codCliente, clienteNombre = cliente.nombre)
                )
                currentCartId = newId
            }
        }
    }

    fun add(producto: ItemProducto, cantidad: Double = 1.0, bonificado: String? = null) {
        val list = _items.value ?: mutableListOf()
        val item = ItemCarrito(producto = producto, cantidad = cantidad, selectedBonificado = bonificado)
        list.add(item)
        _items.value = list
        _cartCount.value = list.size
        persistItem(item)
    }

    /** Línea del pedido en curso para este artículo (null si todavía no está). */
    fun lineaDe(codArticulo: String): ItemCarrito? =
        currentItems.firstOrNull { it.producto.codArticulo == codArticulo }

    /**
     * Agrega el artículo o, si ya estaba, reemplaza su línea (cantidad y bonificado) en vez de
     * duplicarla. El borrado y la inserción en Room van en la misma corrutina para que no se crucen.
     */
    fun agregarOReemplazar(producto: ItemProducto, cantidad: Double, bonificado: String?) {
        val list = _items.value ?: mutableListOf()
        val indice = list.indexOfFirst { it.producto.codArticulo == producto.codArticulo }
        list.removeAll { it.producto.codArticulo == producto.codArticulo }
        val item = ItemCarrito(producto = producto, cantidad = cantidad, selectedBonificado = bonificado)
        if (indice >= 0) list.add(indice.coerceAtMost(list.size), item) else list.add(item)
        _items.value = list
        _cartCount.value = list.size

        val database = db ?: return
        if (edicion != null) return
        scope.launch {
            var cartId = currentCartId
            if (cartId == null) {
                val cliente = currentCliente ?: return@launch
                cartId = database.cartDao().createCart(
                    CartEntity(clienteCodigo = cliente.codCliente, clienteNombre = cliente.nombre)
                )
                currentCartId = cartId
            }
            database.cartDao().getItems(cartId).filter { it.codArticulo == producto.codArticulo }
                .forEach { database.cartDao().removeItem(it.id) }
            database.cartDao().addItem(item.toCartItemEntity(cartId))
        }
    }

    fun updateQuantity(codArticulo: String, cantidad: Double, bonificado: String? = null) {
        val list = _items.value ?: return
        val item = list.find { it.producto.codArticulo == codArticulo && it.selectedBonificado == bonificado }
        if (item != null) {
            if (cantidad <= 0) {
                list.remove(item)
                removePersistedItem(codArticulo, bonificado)
            } else {
                item.cantidad = cantidad
            }
        }
        _items.value = list
        _cartCount.value = list.size
    }

    fun remove(codArticulo: String, bonificado: String? = null) {
        val list = _items.value ?: return
        list.removeAll { it.producto.codArticulo == codArticulo && it.selectedBonificado == bonificado }
        _items.value = list
        _cartCount.value = list.size
        removePersistedItem(codArticulo, bonificado)
    }

    fun clear() {
        _items.value = mutableListOf()
        _cartCount.value = 0
        currentCliente = null
        currentCartId?.let { id ->
            scope.launch { db?.cartDao()?.clearItems(id) }
        }
    }

    fun generarCodigoPedido(): String {
        val prefix = SessionManager.getUsername().uppercase().ifEmpty { "F00" }
        val ts = java.lang.Long.toString(System.currentTimeMillis(), 36)
            .take(7).padStart(7, '0').uppercase()
        val h = deviceHash.let {
            val abs = if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it)
            "${"0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"[abs % 36]}" +
            "${"0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"[(abs / 36) % 36]}"
        }
        val rnd = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".random()
        return "$prefix-$ts$h$rnd"
    }

    fun submitOrder(
        codigo: String? = null,
        observaciones: String = "",
        onServerSuccess: () -> Unit = {},
        onServerError: (String) -> Unit = {}
    ) {
        val database = db ?: return
        val cliente = currentCliente ?: return
        val cartItems = currentItems
        if (cartItems.isEmpty()) return
        val cartIdToDelete = currentCartId
        val orderCodigo = codigo ?: generarCodigoPedido()
        val orderTotal = total
        val orderSubtotal = subtotal
        val orderIva = iva

        scope.launch {
            val order = OrderEntity(
                codigo = orderCodigo,
                clienteCodigo = cliente.codCliente,
                clienteNombre = cliente.nombre,
                clienteDireccion = cliente.direccion,
                total = orderTotal,
                observaciones = observaciones
            )
            val orderId = database.orderDao().insertOrder(order)
            val orderItems = cartItems.map { it.toOrderItemEntity(orderId) }
            database.orderDao().insertItems(orderItems)
            // Clear cart
            cartIdToDelete?.let { id ->
                database.cartDao().deleteCartById(id)
            }

            // Send to server
            ApiService.enviarOrden(
                codigo = orderCodigo,
                clienteNombre = cliente.nombre,
                clienteCodigo = cliente.codCliente,
                clienteTelefono = cliente.telefono,
                clienteDireccion = cliente.direccion,
                items = orderItems,
                total = orderTotal,
                subtotal = orderSubtotal,
                iva = orderIva,
                observaciones = observaciones,
                onSuccess = {
                    scope.launch {
                        database.orderDao().updateEstado(orderId, "enviado")
                    }
                    onServerSuccess()
                },
                onError = { error ->
                    android.util.Log.e("CartManager", "Error al enviar orden al servidor: $error")
                    onServerError(error)
                }
            )
        }

        // Clear UI immediately
        _items.postValue(mutableListOf())
        _cartCount.postValue(0)
        currentCartId = null
    }

    // ── Edición de un pedido que SAC aún no procesa ──────────────────────────

    /**
     * Carga las líneas del pedido del servidor al carrito (precio = el del pedido original).
     * El borrador del cliente que hubiera en pantalla se guarda antes en Room. Hilo principal.
     */
    fun iniciarEdicion(cliente: ItemCliente, pedido: PedidoServidor) {
        saveCurrentCart()
        currentCartId = null
        currentCliente = cliente
        edicion = Edicion(pedido.codigo, pedido.comentario)
        val lineas = pedido.lineas.map { l ->
            val producto = ItemProducto(
                nombre = l.descripcion,
                sku = l.articulo,
                codArticulo = l.articulo,
                cantidad = "",          // existencia desconocida: no limita la cantidad
                precio = String.format(Locale.US, "%.4f", l.subtotal / l.cantidad)
            )
            ItemCarrito(producto = producto, cantidad = l.cantidad.toDouble(), selectedBonificado = l.bonificado)
        }
        _items.value = lineas.toMutableList()
        _cartCount.value = lineas.size
    }

    /** Sale de la edición sin guardar (o después de guardar). */
    fun terminarEdicion() {
        edicion = null
        currentCliente = null
        currentCartId = null
        _items.postValue(mutableListOf())
        _cartCount.postValue(0)
    }

    /**
     * Envía las líneas actuales como reemplazo del pedido en edición. Si el servidor lo acepta se
     * actualiza la copia local (si existe) y se sale de la edición; si no, el carrito queda igual
     * para reintentar o descartar. [onResult] llega en el hilo principal.
     */
    fun guardarEdicion(observaciones: String, onResult: (ResultadoEdicion) -> Unit) {
        val ed = edicion ?: return
        val cartItems = currentItems
        if (cartItems.isEmpty()) {
            onResult(ResultadoEdicion.Rechazado("El pedido debe tener al menos un artículo."))
            return
        }
        val orderItems = cartItems.map { it.toOrderItemEntity(0) }
        val orderTotal = total
        ApiService.actualizarOrden(
            codigo = ed.codigo,
            items = orderItems,
            total = orderTotal,
            subtotal = subtotal,
            iva = iva,
            observaciones = observaciones
        ) { resultado ->
            if (resultado is ResultadoEdicion.Actualizado) {
                val database = db
                if (database != null) scope.launch {
                    val local = database.orderDao().getOrderByCodigo(ed.codigo) ?: return@launch
                    database.orderDao().deleteItemsByOrderId(local.id)
                    database.orderDao().insertItems(orderItems.map { it.copy(orderId = local.id) })
                    database.orderDao().updateResumen(local.id, orderTotal, observaciones)
                }
                terminarEdicion()
            }
            onResult(resultado)
        }
    }

    private fun ItemCarrito.toOrderItemEntity(orderId: Long) = OrderItemEntity(
        orderId = orderId,
        codArticulo = producto.codArticulo,
        nombre = producto.nombre,
        cantidad = cantidad.toInt(),
        precio = producto.precio.replace(",", "").toDoubleOrNull() ?: 0.0,
        lineaSubtotal = subtotal,
        bonificado = selectedBonificado
    )

    val subtotal: Double
        get() = currentItems.sumOf { it.subtotal }

    val iva: Double
        get() = subtotal * ivaPorcentaje

    val total: Double
        get() = subtotal + iva

    val itemCount: Int
        get() = _cartCount.value ?: 0

    private fun saveCurrentCart() {
        val database = db ?: return
        val cartItems = currentItems
        val cartId = currentCartId ?: return
        scope.launch {
            database.cartDao().clearItems(cartId)
            for (item in cartItems) {
                database.cartDao().addItem(item.toCartItemEntity(cartId))
            }
        }
    }

    private fun persistItem(item: ItemCarrito) {
        val database = db ?: return
        if (edicion != null) return
        var cartId = currentCartId
        scope.launch {
            if (cartId == null) {
                val cliente = currentCliente ?: return@launch
                cartId = database.cartDao().createCart(
                    CartEntity(clienteCodigo = cliente.codCliente, clienteNombre = cliente.nombre)
                )
                currentCartId = cartId
            }
            database.cartDao().addItem(item.toCartItemEntity(cartId!!))
        }
    }

    private fun removePersistedItem(codArticulo: String, bonificado: String?) {
        val database = db ?: return
        val cartId = currentCartId ?: return
        scope.launch {
            database.cartDao().getItems(cartId).forEach { item ->
                if (item.codArticulo == codArticulo) {
                    database.cartDao().removeItem(item.id)
                }
            }
        }
    }

    private fun ItemCarrito.toCartItemEntity(cartId: Long) = CartItemEntity(
        cartId = cartId,
        codArticulo = producto.codArticulo,
        nombre = producto.nombre,
        cantidad = cantidad.toInt(),
        precio = producto.precio.replace(",", "").toDoubleOrNull() ?: 0.0,
        lineaSubtotal = subtotal ?: 0.0,
        bonificado = selectedBonificado
    )

    private fun CartItemEntity.toItemCarrito(): ItemCarrito {
        val producto = ItemProducto(
            nombre = nombre,
            sku = codArticulo,
            codArticulo = codArticulo,
            cantidad = cantidad.toString(),
            precio = String.format("%.2f", precio),
            und = null,
            oferta = null,
            bonificado = null,
            imagenUrl = null
        )
        return ItemCarrito(producto = producto, cantidad = cantidad.toDouble(), selectedBonificado = bonificado)
    }
}
