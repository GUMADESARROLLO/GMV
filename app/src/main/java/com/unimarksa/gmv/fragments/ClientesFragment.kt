package com.unimarksa.gmv.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import com.unimarksa.gmv.adapters.ClientesAdapter
import com.unimarksa.gmv.adapters.SeccionAdapter
import com.unimarksa.gmv.data.local.AppDatabase
import com.unimarksa.gmv.data.local.ResumenCarrito
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.unimarksa.gmv.models.ItemCliente
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.Buscador
import com.unimarksa.gmv.tools.EstadoLista
import com.unimarksa.gmv.tools.Searchable

class ClientesFragment : Fragment(), Searchable {

    companion object {
        private var cachedClientes: List<ItemCliente>? = null
    }

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var estado: EstadoLista
    private var fullList: List<ItemCliente> = emptyList()
    private var buscador = Buscador<ItemCliente>(emptyList()) { "" }

    /** Carritos pendientes por código de cliente: se leen de Room en una consulta, fuera del hilo principal. */
    private var carritos: Map<String, ResumenCarrito> = emptyMap()
    private var consultaActual: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_clientes, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        swipeRefresh = view.findViewById(R.id.swipe_refresh)
        recyclerView = view.findViewById(R.id.recycler_view)
        estado = EstadoLista(view.findViewById(R.id.lyt_empty), swipeRefresh) { cargarClientes() }
        consultaActual = ""

        recyclerView.layoutManager = LinearLayoutManager(context)
        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.umk_royal))
        swipeRefresh.setOnRefreshListener { cargarClientes() }

        val guardados = cachedClientes
        if (guardados.isNullOrEmpty()) cargarClientes() else usar(guardados)
    }

    override fun onResume() {
        super.onResume()
        // Al volver de un cliente/carrito los carritos pudieron cambiar: una consulta agregada (milisegundos)
        cargarCarritos()
    }

    private fun cargarCarritos() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val nuevos = withContext(Dispatchers.IO) {
                runCatching { AppDatabase.getInstance(ctx).cartDao().resumenCarritos() }.getOrDefault(emptyList())
            }.associateBy { it.clienteCodigo }
            if (nuevos == carritos) return@launch // nada cambió: no se redibuja la lista
            carritos = nuevos
            if (fullList.isNotEmpty() && swipeRefresh.visibility == View.VISIBLE) {
                // Se conserva la posición: el vendedor vuelve a donde estaba
                val posicion = recyclerView.layoutManager?.onSaveInstanceState()
                mostrarClientes()
                recyclerView.layoutManager?.onRestoreInstanceState(posicion)
            }
        }
    }

    override fun onSearchQuery(query: String) {
        if (query == consultaActual) return // sin cambios: no se pierde la posición
        consultaActual = query
        if (view == null || fullList.isEmpty()) return // aún cargando: se aplica al terminar
        mostrarClientes()
    }

    /** Al actualizar, la lista anterior sigue visible; solo se reemplaza si la carga funciona. */
    private fun cargarClientes() {
        if (fullList.isEmpty()) estado.cargando("Cargando clientes…")
        ApiService.fetchClientes(
            onResult = { clientes ->
                cachedClientes = clientes
                if (view != null) {
                    swipeRefresh.isRefreshing = false
                    usar(clientes)
                }
            },
            onError = {
                if (view != null) {
                    swipeRefresh.isRefreshing = false
                    if (fullList.isEmpty()) estado.sinConexion("No se pudieron cargar los clientes")
                    else Snackbar.make(requireView(), "No se pudo actualizar. Ves la última lista cargada.", Snackbar.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun usar(clientes: List<ItemCliente>) {
        fullList = clientes
        buscador = Buscador(clientes) { "${it.nombre} ${it.codCliente}" }
        mostrarClientes()
    }

    /**
     * Clientes con carrito pendiente primero (sección propia, más reciente arriba) y luego el resto.
     * Partición O(n) en memoria con búsqueda O(1) en el mapa: no agrega costo perceptible al filtrar.
     */
    private fun mostrarClientes() {
        if (fullList.isEmpty()) {
            estado.vacia("Sin clientes", "Tu ruta no tiene clientes asignados.")
            return
        }
        val clientes = if (consultaActual.isBlank()) fullList else buscador.buscar(consultaActual)
        if (clientes.isEmpty()) {
            estado.sinResultados(consultaActual)
            return
        }
        estado.mostrarLista()
        val ctx = requireContext()
        val (conCarrito, resto) = clientes.partition { carritos.containsKey(it.codCliente) }
        val adapter = ConcatAdapter()
        if (conCarrito.isNotEmpty()) {
            val ordenados = conCarrito.sortedByDescending { carritos[it.codCliente]?.fechaCreacion ?: 0L }
            adapter.addAdapter(SeccionAdapter("Con carrito pendiente"))
            adapter.addAdapter(ClientesAdapter(ordenados, ctx, carritos))
        }
        if (resto.isNotEmpty()) {
            if (conCarrito.isNotEmpty()) adapter.addAdapter(SeccionAdapter("Los demás clientes"))
            adapter.addAdapter(ClientesAdapter(resto, ctx))
        }
        recyclerView.adapter = adapter
    }
}
