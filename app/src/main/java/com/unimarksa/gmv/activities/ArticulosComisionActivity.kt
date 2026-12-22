package com.unimarksa.gmv.activities

import android.os.Bundle
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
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
 * Orden a elección (por defecto, los que más avanzan); filtro por lista y búsqueda en memoria (sin volver al servidor).
 */
class ArticulosComisionActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MES = "mes"
        const val EXTRA_ANNO = "anno"
    }

    private enum class Orden(val etiqueta: String, val comparador: Comparator<ItemArticuloComision>) {
        AVANCE("Más avance",
            compareByDescending<ItemArticuloComision> { it.cumple }.thenByDescending { it.ventaValor }),
        POR_VENDER("Más unidades por vender",
            compareByDescending<ItemArticuloComision> { it.faltanUnd }.thenBy { it.cumple }),
        MENOS_CLIENTES("Menos clientes",
            compareBy<ItemArticuloComision> { it.clientes }.thenByDescending { it.faltanUnd })
    }

    private lateinit var binding: ActivityArticulosComisionBinding
    private val adapter = ArticulosComisionAdapter()

    private var mes = 0
    private var anno = 0
    private var todos: List<ItemArticuloComision> = emptyList()
    private var lista = "80"
    private var orden = Orden.AVANCE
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
        adapter.esperado = IndicadoresUi.avanceEsperado(mes, anno)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.rvArticulos.layoutManager = LinearLayoutManager(this)
        binding.rvArticulos.adapter = adapter

        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.umk_royal))
        binding.swipeRefresh.setOnRefreshListener { cargar() }
        binding.btnReintentar.setOnClickListener { cargar() }

        binding.segLista80.setOnClickListener { elegirLista("80") }
        binding.segLista20.setOnClickListener { elegirLista("20") }
        binding.btnOrden.setOnClickListener { elegirOrden() }
        pintarOrden()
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
                todos = items
                pintarSegmento()
                filtrar()
            },
            onError = {
                if (id != cargaId || isFinishing || isDestroyed) return@fetchArticulosComision
                binding.swipeRefresh.isRefreshing = false
                todos = emptyList()
                adapter.mostrar(emptyList())
                binding.txtResumen.text = ""
                mostrarVacio("No se pudieron cargar los artículos", "Revisa la conexión e intenta de nuevo", error = true)
            }
        )
    }

    private fun elegirLista(l: String) {
        if (l == lista) return
        lista = l
        pintarSegmento()
        filtrar(irArriba = true)
    }

    private fun elegirOrden() {
        PopupMenu(this, binding.btnOrden, Gravity.END).apply {
            Orden.entries.forEach { o ->
                menu.add(0, o.ordinal, o.ordinal, o.etiqueta).isChecked = o == orden
            }
            menu.setGroupCheckable(0, true, true)
            setOnMenuItemClickListener { item ->
                orden = Orden.entries[item.itemId]
                pintarOrden()
                filtrar(irArriba = true)
                true
            }
            show()
        }
    }

    private fun pintarOrden() {
        binding.btnOrden.text = if (orden == Orden.POR_VENDER) "Por vender" else orden.etiqueta
        binding.btnOrden.contentDescription = "Ordenado por ${orden.etiqueta.lowercase()}. Cambiar orden"
    }

    /** Filtro en memoria: lista elegida + texto (sin tildes, por nombre o código). */
    private fun filtrar(irArriba: Boolean = false) {
        val q = normalizar(binding.etBuscar.text.toString())
        val deLista = todos.filter { it.lista == lista }
        val visibles = if (q.isEmpty()) deLista
        else deLista.filter { normalizar(it.descripcion).contains(q) || normalizar(it.codigo).contains(q) }

        adapter.mostrar(visibles.sortedWith(orden.comparador)) {
            // Al reordenar, la lista empieza por el primero (no se queda siguiendo la fila que se veía)
            if (irArriba) binding.rvArticulos.scrollToPosition(0)
        }

        val cumplen = deLista.count { it.cumplio }
        binding.txtResumen.text = when {
            todos.isEmpty() -> ""
            q.isNotEmpty() -> "${visibles.size} de ${deLista.size} artículos"
            deLista.none { it.metaUnd > 0 } -> "Sin metas este período"
            else -> "$cumplen de ${deLista.size} cumplen la meta"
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
        binding.imgVacio.setImageResource(if (error) R.drawable.ic_cloud else R.drawable.ic_search)
        binding.imgVacio.imageTintList = ContextCompat.getColorStateList(this, if (error) R.color.umk_danger else R.color.umk_silver)
    }

    private fun pintarSegmento() {
        binding.segLista80.text = textoSegmento("80")
        binding.segLista20.text = textoSegmento("20")
        listOf(binding.segLista80 to "80", binding.segLista20 to "20").forEach { (tv, l) ->
            val sel = l == lista
            tv.setBackgroundResource(if (sel) R.drawable.bg_segmentado_indicador else 0)
            tv.setTextColor(ContextCompat.getColor(this, if (sel) R.color.umk_ink else R.color.umk_ink_soft))
            tv.isSelected = sel
        }
    }

    /** "Lista 80 · 73%" y debajo "27 de 37 con venta". */
    private fun textoSegmento(l: String): CharSequence {
        val deLista = todos.filter { it.lista == l }
        if (deLista.isEmpty()) return "Lista $l"
        val conVenta = deLista.count { it.ventaUnd > 0 }
        val titulo = "Lista $l · ${Math.round(conVenta * 100.0 / deLista.size)}%"
        return SpannableStringBuilder(titulo).apply {
            append("\n$conVenta de ${deLista.size} con venta")
            setSpan(RelativeSizeSpan(0.93f), titulo.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun normalizar(s: String): String =
        Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    override fun onDestroy() {
        cargaId++
        super.onDestroy()
    }
}
