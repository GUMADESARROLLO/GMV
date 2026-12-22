package com.unimarksa.gmv.activities

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.adapters.OrdenesAdapter
import com.unimarksa.gmv.data.local.AppDatabase
import com.unimarksa.gmv.data.local.OrderEntity
import com.unimarksa.gmv.models.ItemPedidoCliente
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.CartManager
import com.unimarksa.gmv.tools.FechasRango
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class OrdenesClienteActivity : AppCompatActivity() {

    companion object {
        /** Copia del teléfono que nunca llegó al servidor. */
        private const val ESTADO_SIN_ENVIAR = "Sin enviar"
    }

    private var todasLasOrdenes = mutableListOf<ItemPedidoCliente>()
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    // Locale.US: dígitos ASCII para que FechasRango.diaDe pueda leer la fecha al filtrar/agrupar
    private val displayFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
    // Se cancela en onDestroy (antes el scope nunca se cancelaba)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: AppDatabase
    private var codCliente: String? = null

    /** Id de la última carga: descarta respuestas viejas (p. ej. swipe mientras carga). */
    private var cargaActual = 0

    /** Rango rápido activo (null = fechas elegidas a mano). */
    private var rangoActivo: Int? = null

    /** true tras la primera carga; antes no se filtra (la lista aún está vacía). */
    private var cargado = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ordenes_cliente)

        db = AppDatabase.getInstance(this)
        codCliente = intent.getStringExtra("codCliente")

        BarrasSistema.aplicar(this, R.color.umk_mist)

        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }

        setupDatePickers()
        setupDeleteAll()

        FechasRango.RANGOS.forEach { (id, _) -> findViewById<View>(id).setOnClickListener { aplicarRango(id) } }
        aplicarRango(R.id.rango7)

        findViewById<SwipeRefreshLayout>(R.id.swipeRefresh).apply {
            setColorSchemeResources(R.color.umk_royal)
            setOnRefreshListener { cargar(true) }
        }

        cargar()
    }

    override fun onResume() {
        super.onResume()
        avisarEdicionPendiente()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** Muestra el velo de carga con un mensaje específico de lo que se está haciendo. */
    private fun mostrarCargando(mensaje: String) {
        findViewById<TextView>(R.id.tvCargando).text = mensaje
        findViewById<View>(R.id.lyt_loading).visibility = View.VISIBLE
    }

    private fun cargar(isRefresh: Boolean = false) {
        val cod = codCliente
        if (cod != null) cargarOrdenesCliente(cod, isRefresh) else cargarTodas(isRefresh)
    }

    private fun setupDatePickers() {
        val tvDesde = findViewById<TextView>(R.id.id_desde)
        val tvHasta = findViewById<TextView>(R.id.id_hasta)

        // Elegir una fecha a mano deselecciona el rango rápido
        findViewById<View>(R.id.cardDateFrom).setOnClickListener {
            showDatePicker(tvDesde.text.toString()) { fecha ->
                tvDesde.text = fecha
                marcarRango(null)
                filtrar()
            }
        }

        findViewById<View>(R.id.cardDateTo).setOnClickListener {
            showDatePicker(tvHasta.text.toString()) { fecha ->
                tvHasta.text = fecha
                marcarRango(null)
                filtrar()
            }
        }
    }

    /** Fija Desde/Hasta según el rango rápido y filtra (el filtro es local). */
    private fun aplicarRango(id: Int) {
        val (desde, hasta) = FechasRango.fechasDe(id)
        findViewById<TextView>(R.id.id_desde).text = desde
        findViewById<TextView>(R.id.id_hasta).text = hasta
        marcarRango(id)
        filtrar()
    }

    private fun marcarRango(id: Int?) {
        rangoActivo = id
        FechasRango.marcarRango(this, id)
        // FechasRango da el título en mayúsculas; aquí se muestra en oración
        findViewById<TextView>(R.id.tvResumenTitulo).text = OrdenesAdapter.enOracion(FechasRango.tituloResumen(
            id,
            findViewById<TextView>(R.id.id_desde).text.toString(),
            findViewById<TextView>(R.id.id_hasta).text.toString()
        ))
    }

    /** Abre el calendario en la fecha ya seleccionada (antes siempre abría en hoy). */
    private fun showDatePicker(actual: String, onDateSelected: (String) -> Unit) {
        val c = Calendar.getInstance()
        runCatching { dateFmt.parse(actual) }.getOrNull()?.let { c.time = it }
        DatePickerDialog(this, { _, y, m, d ->
            onDateSelected("$y-${(m + 1).toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}")
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    /**
     * Filtra por rango comparando "yyyy-MM-dd". Las órdenes del API llegan como
     * "yyyy-MM-dd[ HH:mm:ss]" y las locales como "dd/MM/yyyy HH:mm"; FechasRango.isoDe
     * normaliza ambas.
     */
    private fun filtrar() {
        var desde = findViewById<TextView>(R.id.id_desde).text.toString()
        var hasta = findViewById<TextView>(R.id.id_hasta).text.toString()
        if (desde.isBlank() || hasta.isBlank()) return
        if (desde > hasta) { val t = desde; desde = hasta; hasta = t }

        if (rangoActivo == null) {
            findViewById<TextView>(R.id.tvResumenTitulo).text =
                OrdenesAdapter.enOracion(FechasRango.rangoLegible(desde, hasta))
        }
        if (!cargado) return

        val filtradas = todasLasOrdenes.filter { orden ->
            // Fecha desconocida: se muestra (mismo criterio que antes)
            val dia = FechasRango.isoDe(orden.fecha) ?: return@filter true
            dia >= desde && dia <= hasta
        }
        mostrarResultados(filtradas)
    }

    private fun cargarTodas(isRefresh: Boolean) {
        val id = ++cargaActual
        if (!isRefresh) mostrarCargando("Cargando órdenes…")
        // Órdenes locales (Room) + órdenes del API
        scope.launch {
            val localOrdenes = db.orderDao().getAllOrders().map { orderEntityToItem(it) }
            ApiService.fetchOrdenes(
                onResult = { items -> aplicarCarga(id, localOrdenes, items) },
                onError = { aplicarCarga(id, localOrdenes, null) }
            )
        }
    }

    private fun cargarOrdenesCliente(codCliente: String, isRefresh: Boolean) {
        val id = ++cargaActual
        if (!isRefresh) mostrarCargando("Cargando órdenes…")
        // Órdenes locales (Room) filtradas por cliente + órdenes del API
        scope.launch {
            val localOrdenes = db.orderDao().getAllOrders()
                .filter { it.clienteCodigo == codCliente }
                .map { orderEntityToItem(it) }

            ApiService.fetchOrdenesCliente(
                codCliente = codCliente,
                onResult = { items -> aplicarCarga(id, localOrdenes, items) },
                onError = { aplicarCarga(id, localOrdenes, null) }
            )
        }
    }

    /**
     * Sin mezclar fuentes:
     * - Con señal ([remotas] != null): los pedidos del servidor tal cual, más las copias del
     *   teléfono que nunca llegaron ("Sin enviar") para que no se pierdan de vista.
     * - Sin señal: las copias del teléfono, con aviso.
     * Callbacks de Retrofit llegan en el hilo principal.
     */
    private fun aplicarCarga(id: Int, locales: List<ItemPedidoCliente>, remotas: List<ItemPedidoCliente>?) {
        if (id != cargaActual || isFinishing || isDestroyed) return
        cargado = true
        todasLasOrdenes.clear()
        // Sin señal: aviso fijo en pantalla (antes un Snackbar que desaparecía)
        findViewById<View>(R.id.tvAvisoSinConexion).visibility = if (remotas == null) View.VISIBLE else View.GONE
        if (remotas != null) {
            val codigosServidor = remotas.map { it.numero }.toSet()
            todasLasOrdenes.addAll(remotas)
            todasLasOrdenes.addAll(locales.filter { it.estado == ESTADO_SIN_ENVIAR && it.numero !in codigosServidor })
        } else {
            todasLasOrdenes.addAll(locales)
        }
        findViewById<View>(R.id.lyt_loading).visibility = View.GONE
        actualizarBotonEliminarTodo()
        filtrar()
    }

    private fun mostrarResultados(items: List<ItemPedidoCliente>) {
        findViewById<SwipeRefreshLayout>(R.id.swipeRefresh).isRefreshing = false
        val total = items.size
        val monto = items.sumOf { it.monto.replace(",", "").trim().toDoubleOrNull() ?: 0.0 }

        // Línea fija de total: conteo bajo el título del rango y el monto a la derecha
        findViewById<TextView>(R.id.tv_total_ordenes).text =
            "$total orden${if (total == 1) "" else "es"}"
        findViewById<TextView>(R.id.tv_monto_total).apply {
            text = "C$ ${fmt.format(monto)}"
            contentDescription = "Total C$ ${fmt.format(monto)}"
        }

        val rv = findViewById<RecyclerView>(R.id.rv_ordenes)
        if (items.isEmpty()) {
            findViewById<View>(R.id.lyt_empty).visibility = View.VISIBLE
            rv.visibility = View.GONE
            rv.adapter = null
            return
        }

        findViewById<View>(R.id.lyt_empty).visibility = View.GONE
        rv.visibility = View.VISIBLE

        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = OrdenesAdapter(
            items = items,
            onItemClick = { orden ->
                // Pedido del servidor: se consulta por código. Copia del teléfono: por su id
                // (si ya se envió, también por código, para ver lo que tiene SAC).
                val codigo = orden.numero.takeIf { orden.estado != ESTADO_SIN_ENVIAR && it.isNotBlank() }
                startActivity(Intent(this, OrderDetailActivity::class.java)
                    .putExtra(OrderDetailActivity.EXTRA_CODIGO, codigo)
                    .putExtra(OrderDetailActivity.EXTRA_ORDER_ID, orden.id))
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
            },
            onDeleteClick = { orden -> eliminarOrden(orden) },
            onEditClick = { orden -> editarPedido(orden) }
        )
    }

    /** El botón de eliminar todo solo aparece si hay órdenes locales. */
    private fun actualizarBotonEliminarTodo() {
        val hayLocales = todasLasOrdenes.any { it.id != -1L }
        findViewById<View>(R.id.ivDeleteAll).visibility = if (hayLocales) View.VISIBLE else View.GONE
    }

    private fun setupDeleteAll() {
        findViewById<View>(R.id.ivDeleteAll).setOnClickListener {
            val idsLocales = todasLasOrdenes.filter { it.id != -1L }.map { it.id }
            val locales = idsLocales.size
            if (locales == 0) return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle(if (locales == 1) "¿Eliminar 1 orden del teléfono?" else "¿Eliminar $locales órdenes del teléfono?")
                .setMessage("Se borran las copias guardadas en este teléfono. Esta acción no se puede deshacer.")
                .setPositiveButton("Eliminar") { _, _ ->
                    scope.launch {
                        // Con codCliente solo se borran las órdenes de ese cliente;
                        // antes deleteAllOrders() borraba las de todos los clientes.
                        if (codCliente == null) db.orderDao().deleteAllOrders()
                        else idsLocales.forEach { db.orderDao().deleteOrderById(it) }
                        withContext(Dispatchers.Main) {
                            todasLasOrdenes.removeAll { it.id != -1L }
                            actualizarBotonEliminarTodo()
                            filtrar()
                            avisar(if (locales == 1) "Orden eliminada" else "$locales órdenes eliminadas")
                        }
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun eliminarOrden(orden: ItemPedidoCliente) {
        MaterialAlertDialogBuilder(this)
            .setTitle("¿Eliminar la orden ${orden.numero}?")
            .setMessage("Se borra la copia guardada en este teléfono. Esta acción no se puede deshacer.")
            .setPositiveButton("Eliminar") { _, _ ->
                scope.launch {
                    db.orderDao().deleteOrderById(orden.id)
                    withContext(Dispatchers.Main) {
                        todasLasOrdenes.removeAll { it.numero == orden.numero && it.id == orden.id }
                        actualizarBotonEliminarTodo()
                        filtrar()
                        avisar("Orden ${orden.numero} eliminada")
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun avisar(mensaje: String) {
        if (isFinishing || isDestroyed) return
        Snackbar.make(findViewById(R.id.swipeRefresh), mensaje, Snackbar.LENGTH_SHORT).show()
    }

    private suspend fun orderEntityToItem(order: OrderEntity): ItemPedidoCliente {
        val fechaStr = try {
            displayFmt.format(Date(order.fechaCreacion))
        } catch (_: Exception) { "" }
        val displayNumero = order.codigo.ifEmpty { "LOC-${order.id}" }
        // Sin dato del servidor solo se sabe si llegó o no ("Pendiente" queda para lo que SAC no ha tomado)
        val estadoDisplay = when {
            order.estado == "enviado" -> "Enviado"
            order.estado == "pendiente" -> ESTADO_SIN_ENVIAR
            else -> order.estado
        }
        return ItemPedidoCliente(
            id = order.id,
            numero = displayNumero,
            estado = estadoDisplay,
            fecha = fechaStr,
            // Locale.US: con un locale de coma decimal "%.2f" daba "1234,50" y el
            // replace(",", "") posterior lo convertía en 123450
            monto = String.format(Locale.US, "%.2f", order.total),
            articulos = db.orderDao().getItemsByOrderId(order.id).size.toString(),
            cliente = order.clienteNombre,
            codCliente = order.clienteCodigo
        )
    }

    // ── Editar un pedido que SAC aún no procesa ──────────────────────────────

    /**
     * Pide al servidor el pedido (confirma que sigue pendiente y trae sus líneas) y el cliente
     * (límite/saldo/moroso para validar), lo carga al carrito y abre el carrito en modo edición.
     * Sin señal no se puede editar: el estado tiene que confirmarlo el servidor.
     */
    private fun editarPedido(orden: ItemPedidoCliente) {
        val actual = CartManager.edicion
        if (actual != null && actual.codigo == orden.numero) { abrirCarritoEdicion(); return }
        if (actual != null) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Edición sin guardar")
                .setMessage("Tienes cambios sin guardar en el pedido ${actual.codigo}. ¿Descartarlos y editar ${orden.numero}?")
                .setPositiveButton("Descartar") { _, _ -> CartManager.terminarEdicion(); cargarParaEditar(orden) }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        cargarParaEditar(orden)
    }

    private fun cargarParaEditar(orden: ItemPedidoCliente) {
        val loading = findViewById<View>(R.id.lyt_loading)
        mostrarCargando("Abriendo pedido ${orden.numero}…")
        fun falla(mensaje: String) {
            if (isFinishing || isDestroyed) return
            loading.visibility = View.GONE
            MaterialAlertDialogBuilder(this)
                .setTitle("No se pudo abrir el pedido")
                .setMessage(mensaje)
                .setPositiveButton("OK", null)
                .show()
        }

        ApiService.fetchDetallePedido(
            codigo = orden.numero,
            onError = { falla("Necesitas conexión para editar un pedido.\n\n$it") },
            onResult = { pedido ->
                when {
                    pedido == null -> falla("El pedido ${orden.numero} no existe en el servidor.")
                    pedido.status != "0" -> {
                        falla("Atención al Cliente ya ${if (pedido.status == "2") "canceló" else "procesó"} este pedido; ya no se puede modificar.")
                        cargar(true)
                    }
                    pedido.lineas.isEmpty() -> falla("No se pudieron leer los artículos del pedido.")
                    else -> buscarClienteYEditar(orden, pedido, ::falla)
                }
            }
        )
    }

    private fun buscarClienteYEditar(
        orden: ItemPedidoCliente,
        pedido: com.unimarksa.gmv.models.PedidoServidor,
        falla: (String) -> Unit
    ) {
        val cod = orden.codCliente.ifBlank { pedido.codCliente }
        ApiService.fetchClientes(
            onError = { falla("Necesitas conexión para editar un pedido.\n\n$it") },
            onResult = { clientes ->
                if (isFinishing || isDestroyed) return@fetchClientes
                val cliente = clientes.firstOrNull { it.codCliente.trim() == cod.trim() }
                val esMoroso = cliente != null && (cliente.moroso.equals("S", true) ||
                    cliente.moroso == "1" || cliente.moroso.equals("SI", true))
                when {
                    cliente == null -> falla("El cliente $cod no está en tu ruta.")
                    esMoroso -> falla("El cliente está en estado de morosidad; no se puede modificar el pedido.")
                    else -> {
                        findViewById<View>(R.id.lyt_loading).visibility = View.GONE
                        CartManager.iniciarEdicion(cliente, pedido)
                        abrirCarritoEdicion()
                    }
                }
            }
        )
    }

    private fun abrirCarritoEdicion() {
        startActivity(Intent(this, CartActivity::class.java).putExtra(CartActivity.EXTRA_DESDE_ORDENES, true))
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    /** Si se salió del carrito sin guardar ni descartar, recuerda que hay una edición abierta. */
    private fun avisarEdicionPendiente() {
        val ed = CartManager.edicion ?: return
        Snackbar.make(findViewById(R.id.swipeRefresh), "Cambios sin guardar en ${ed.codigo}", Snackbar.LENGTH_LONG)
            .setAction("Continuar") { abrirCarritoEdicion() }
            .show()
    }
}
