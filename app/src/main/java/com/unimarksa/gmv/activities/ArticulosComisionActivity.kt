package com.unimarksa.gmv.activities

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.unimarksa.gmv.R
import com.unimarksa.gmv.adapters.ArticulosComisionAdapter
import com.unimarksa.gmv.databinding.ActivityArticulosComisionBinding
import com.unimarksa.gmv.models.ItemArticuloComision
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.tools.IndicadoresUi
import java.text.Normalizer
import java.util.Calendar

/**
 * Artículos 80/20 del mes (portado de GMV3 → ActivityItems8020): meta vs venta por artículo.
 * Primero los que más avanzan; filtro por lista y búsqueda en memoria (sin volver al servidor).
 */
class ArticulosComisionActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MES = "mes"
        const val EXTRA_ANNO = "anno"
    }

    private lateinit var binding: ActivityArticulosComisionBinding
    private val adapter = ArticulosComisionAdapter()

    private var mes = 0
    private var anno = 0
    private var todos: List<ItemArticuloComision> = emptyList()
    private var lista = "80"
    private var cargaId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityArticulosComisionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        BarrasSistema.aplicar(this, R.color.umk_mist)

        val hoy = Calendar.getInstance()
        mes = intent.getIntExtra(EXTRA_MES, hoy.get(Calendar.MONTH) + 1)
        anno = intent.getIntExtra(EXTRA_ANNO, hoy.get(Calendar.YEAR))
        binding.txtSubtitulo.text = IndicadoresUi.periodo(mes, anno)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.rvArticulos.layoutManager = LinearLayoutManager(this)
        binding.rvArticulos.adapter = adapter

        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.umk_royal))
        binding.swipeRefresh.setOnRefreshListener { cargar() }
        binding.btnReintentar.setOnClickListener { cargar() }

        binding.segLista80.setOnClickListener { elegirLista("80") }
        binding.segLista20.setOnClickListener { elegirLista("20") }
        pintarSegmento()

        binding.etBuscar.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                binding.btnLimpiar.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                filtrar()
            }
        })
        binding.etBuscar.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(v.windowToken, 0)
                true
            } else false
        }
        binding.btnLimpiar.setOnClickListener { binding.etBuscar.setText("") }

        cargar()
    }

    private fun cargar() {
        val id = ++cargaId
        binding.swipeRefresh.isRefreshing = true
        binding.lytVacio.visibility = View.GONE
        ApiService.fetchArticulosComision(
            mes = mes, anno = anno,
            onResult = { items ->
                if (id != cargaId || isFinishing || isDestroyed) return@fetchArticulosComision
                binding.swipeRefresh.isRefreshing = false
                // Los que más avanzan arriba
                todos = items.sortedWith(compareByDescending<ItemArticuloComision> { it.cumple }.thenByDescending { it.ventaValor })
                pintarSegmento()
                filtrar()
            },
            onError = {
                if (id != cargaId || isFinishing || isDestroyed) return@fetchArticulosComision
                binding.swipeRefresh.isRefreshing = false
                todos = emptyList()
                adapter.submitList(emptyList())
                binding.txtResumen.text = ""
                mostrarVacio("No se pudo cargar", "Revisa la conexión e intenta de nuevo", error = true)
            }
        )
    }

    private fun elegirLista(l: String) {
        if (l == lista) return
        lista = l
        pintarSegmento()
        filtrar()
        binding.rvArticulos.scrollToPosition(0)
    }

    /** Filtro en memoria: lista elegida + texto (sin tildes, por nombre o código). */
    private fun filtrar() {
        val q = normalizar(binding.etBuscar.text.toString())
        val deLista = todos.filter { it.lista == lista }
        val visibles = if (q.isEmpty()) deLista
        else deLista.filter { normalizar(it.descripcion).contains(q) || it.codigo.contains(q) }

        adapter.submitList(visibles)

        val cumplen = deLista.count { it.cumplio }
        binding.txtResumen.text = when {
            todos.isEmpty() -> ""
            q.isNotEmpty() -> "${visibles.size} de ${deLista.size} artículos"
            else -> "$cumplen de ${deLista.size} artículos cumplen la meta"
        }

        when {
            todos.isEmpty() && !binding.swipeRefresh.isRefreshing ->
                mostrarVacio("Sin artículos", "No hay artículos 80/20 para este período")
            visibles.isEmpty() && q.isNotEmpty() ->
                mostrarVacio("Sin resultados", "Ningún artículo coincide con “${binding.etBuscar.text}”")
            visibles.isEmpty() ->
                mostrarVacio("Sin artículos", "La lista $lista no tiene artículos este período")
            else -> binding.lytVacio.visibility = View.GONE
        }
    }

    private fun mostrarVacio(titulo: String, detalle: String, error: Boolean = false) {
        binding.lytVacio.visibility = View.VISIBLE
        binding.txtVacioTitulo.text = titulo
        binding.txtVacioDetalle.text = detalle
        binding.btnReintentar.visibility = if (error) View.VISIBLE else View.GONE
        binding.imgVacio.setImageResource(if (error) R.drawable.ic_close else R.drawable.ic_search)
        binding.imgVacio.imageTintList = ContextCompat.getColorStateList(this, if (error) R.color.umk_danger else R.color.umk_silver)
    }

    private fun pintarSegmento() {
        val n80 = todos.count { it.lista == "80" }
        val n20 = todos.count { it.lista == "20" }
        binding.segLista80.text = if (todos.isEmpty()) "Lista 80" else "Lista 80 ($n80)"
        binding.segLista20.text = if (todos.isEmpty()) "Lista 20" else "Lista 20 ($n20)"
        listOf(binding.segLista80 to "80", binding.segLista20 to "20").forEach { (tv, l) ->
            val sel = l == lista
            tv.setBackgroundResource(if (sel) R.drawable.bg_segmentado_indicador else 0)
            tv.setTextColor(ContextCompat.getColor(this, if (sel) R.color.umk_ink else R.color.umk_ink_soft))
            tv.isSelected = sel
        }
    }

    private fun normalizar(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    override fun onDestroy() {
        cargaId++
        super.onDestroy()
    }
}
