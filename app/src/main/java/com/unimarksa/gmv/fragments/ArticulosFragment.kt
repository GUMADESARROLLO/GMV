package com.unimarksa.gmv.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import com.unimarksa.gmv.adapters.ProductosAdapter
import com.unimarksa.gmv.models.ItemProducto
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.Buscador
import com.unimarksa.gmv.tools.EstadoLista
import com.unimarksa.gmv.tools.Searchable

class ArticulosFragment : Fragment(), Searchable {

    companion object {
        private var cachedProductos: List<ItemProducto>? = null
    }

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var estado: EstadoLista
    private var fullList: List<ItemProducto> = emptyList()
    private var buscador = Buscador<ItemProducto>(emptyList()) { "" }
    private var consultaActual = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_articulos, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        swipeRefresh = view.findViewById(R.id.swipe_refresh)
        recyclerView = view.findViewById(R.id.recycler_view)
        estado = EstadoLista(view.findViewById(R.id.lyt_empty), swipeRefresh) { cargarProductos() }
        consultaActual = ""

        recyclerView.layoutManager = LinearLayoutManager(context)
        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.umk_royal))
        swipeRefresh.setOnRefreshListener { cargarProductos() }

        val guardados = cachedProductos
        if (guardados.isNullOrEmpty()) cargarProductos() else usar(guardados)
    }

    override fun onSearchQuery(query: String) {
        if (query == consultaActual) return // sin cambios: no se pierde la posición
        consultaActual = query
        if (view == null || fullList.isEmpty()) return // aún cargando: se aplica al terminar
        mostrarProductos()
    }

    /** Al actualizar, la lista anterior sigue visible; solo se reemplaza si la carga funciona. */
    private fun cargarProductos() {
        if (fullList.isEmpty()) estado.cargando("Cargando artículos…")
        ApiService.fetchProductos(
            onResult = { productos ->
                cachedProductos = productos
                if (view != null) {
                    swipeRefresh.isRefreshing = false
                    usar(productos)
                }
            },
            onError = {
                if (view != null) {
                    swipeRefresh.isRefreshing = false
                    if (fullList.isEmpty()) estado.sinConexion("No se pudieron cargar los artículos")
                    else Snackbar.make(requireView(), "No se pudo actualizar. Ves la última lista cargada.", Snackbar.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun usar(productos: List<ItemProducto>) {
        fullList = productos
        buscador = Buscador(productos) { "${it.nombre} ${it.codArticulo}" }
        mostrarProductos()
    }

    private fun mostrarProductos() {
        if (fullList.isEmpty()) {
            estado.vacia("Sin artículos", "No hay artículos disponibles para tu ruta.")
            return
        }
        val visibles = if (consultaActual.isBlank()) fullList else buscador.buscar(consultaActual)
        if (visibles.isEmpty()) {
            estado.sinResultados(consultaActual)
            return
        }
        estado.mostrarLista()
        recyclerView.adapter = ProductosAdapter(visibles.toMutableList())
    }
}
