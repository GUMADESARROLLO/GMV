package com.unimarksa.gmv.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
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
import com.unimarksa.gmv.tools.Searchable

class ClientesFragment : Fragment(), Searchable {

    companion object {
        private var cachedClientes: List<ItemCliente>? = null
    }

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var lytEmpty: View
    private lateinit var progressBar: View
    private lateinit var lytNoConnection: View
    private lateinit var btRetry: View
    private var fullList: List<ItemCliente> = emptyList()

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
        lytEmpty = view.findViewById(R.id.lyt_empty)
        progressBar = lytEmpty.findViewById(R.id.progress_bar)
        lytNoConnection = lytEmpty.findViewById(R.id.lyt_no_connection)
        btRetry = lytEmpty.findViewById(R.id.bt_retry)

        recyclerView.layoutManager = LinearLayoutManager(context)

        swipeRefresh.setOnRefreshListener {
            cachedClientes = null
            cargarClientes()
        }

        btRetry.setOnClickListener {
            cargarClientes()
        }

        if (cachedClientes == null) {
            mostrarCargando()
            cargarClientes()
        } else {
            fullList = cachedClientes!!
            mostrarClientes(fullList)
        }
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
            if (fullList.isNotEmpty() && swipeRefresh.visibility == View.VISIBLE) onSearchQuery(consultaActual)
        }
    }

    override fun onSearchQuery(query: String) {
        consultaActual = query
        if (!::recyclerView.isInitialized) return
        if (query.isEmpty()) {
            mostrarClientes(fullList)
            return
        }
        val filtrados = fullList.filter {
            it.nombre.lowercase().contains(query) ||
            it.codCliente.lowercase().contains(query)
        }
        if (filtrados.isEmpty()) {
            mostrarVacioConTexto()
        } else {
            mostrarClientes(filtrados)
        }
    }

    private fun mostrarCargando() {
        swipeRefresh.visibility = View.GONE
        lytEmpty.visibility = View.VISIBLE
        progressBar.visibility = View.VISIBLE
        lytNoConnection.visibility = View.GONE
    }

    private fun mostrarVacioConTexto() {
        swipeRefresh.visibility = View.GONE
        lytEmpty.visibility = View.VISIBLE
        progressBar.visibility = View.GONE
        lytNoConnection.visibility = View.VISIBLE
    }

    private fun cargarClientes() {
        mostrarCargando()
        ApiService.fetchClientes(
            onResult = { clientes ->
                cachedClientes = clientes
                fullList = clientes
                if (clientes.isEmpty()) {
                    mostrarVacioConTexto()
                } else {
                    mostrarClientes(clientes)
                }
            },
            onError = { _ ->
                mostrarVacioConTexto()
            }
        )
    }

    /**
     * Clientes con carrito pendiente primero (sección propia, más reciente arriba) y luego el resto.
     * Partición O(n) en memoria con búsqueda O(1) en el mapa: no agrega costo perceptible al filtrar.
     */
    private fun mostrarClientes(clientes: List<ItemCliente>) {
        swipeRefresh.visibility = View.VISIBLE
        lytEmpty.visibility = View.GONE
        swipeRefresh.isRefreshing = false
        val ctx = requireContext()
        if (carritos.isEmpty()) {
            recyclerView.adapter = ClientesAdapter(clientes, ctx)
            return
        }
        val (conCarrito, resto) = clientes.partition { carritos.containsKey(it.codCliente) }
        if (conCarrito.isEmpty()) {
            recyclerView.adapter = ClientesAdapter(clientes, ctx, carritos)
            return
        }
        val ordenados = conCarrito.sortedByDescending { carritos[it.codCliente]?.fechaCreacion ?: 0L }
        val n = ordenados.size
        recyclerView.adapter = ConcatAdapter(
            SeccionAdapter("CON CARRITO PENDIENTE ($n)"),
            ClientesAdapter(ordenados, ctx, carritos),
            SeccionAdapter("TODOS LOS CLIENTES"),
            ClientesAdapter(resto, ctx, carritos)
        )
    }
}
