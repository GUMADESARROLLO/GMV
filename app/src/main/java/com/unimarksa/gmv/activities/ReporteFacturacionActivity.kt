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
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.adapters.ReporteFacturaAdapter
import com.unimarksa.gmv.models.ItemFacturaPendiente
import com.unimarksa.gmv.models.ItemReporteFactura
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.FechasRango
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ReporteFacturacionActivity : AppCompatActivity() {

    private var facturas = mutableListOf<ItemReporteFactura>()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    /** Id de la última búsqueda: descarta respuestas viejas si se cambian las fechas rápido. */
    private var busquedaActual = 0

    /** Rango rápido activo (null = fechas elegidas a mano). */
    private var rangoActivo: Int? = null

    /** Fechas del filtro en yyyy-MM-dd (lo que se envía al backend); en pantalla se muestran dd/MM/yyyy. */
    private var desde = ""
    private var hasta = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reporte_facturacion)

        BarrasSistema.aplicar(this, R.color.umk_mist)

        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }

        findViewById<View>(R.id.cardDateFrom).setOnClickListener {
            showDatePicker(desde) { selectDesde(it) }
        }
        findViewById<View>(R.id.cardDateTo).setOnClickListener {
            showDatePicker(hasta) { selectHasta(it) }
        }

        FechasRango.RANGOS.forEach { (id, _) -> findViewById<View>(id).setOnClickListener { aplicarRango(id) } }
        aplicarRango(R.id.rango7)

        findViewById<SwipeRefreshLayout>(R.id.swipeRefresh).apply {
            setColorSchemeResources(R.color.umk_royal)
            setOnRefreshListener { buscar(desde, hasta, true) }
        }
        findViewById<View>(R.id.btnReintentar).setOnClickListener { buscar(desde, hasta) }
    }

    /** Fija Desde/Hasta según el rango rápido y busca. */
    private fun aplicarRango(id: Int) {
        val (d, h) = FechasRango.fechasDe(id)
        desde = d
        hasta = h
        mostrarFechas()
        marcarRango(id)
        buscar(desde, hasta)
    }

    /** Muestra las fechas legibles en las tarjetas Desde/Hasta y describe su acción para TalkBack. */
    private fun mostrarFechas() {
        fun legible(iso: String) = FechasRango.diaDe(iso)?.let { FechasRango.FECHA_CORTA.format(it) } ?: iso
        findViewById<TextView>(R.id.id_desde).text = legible(desde)
        findViewById<TextView>(R.id.id_hasta).text = legible(hasta)
        findViewById<View>(R.id.cardDateFrom).contentDescription = "Desde ${legible(desde)}. Cambiar fecha"
        findViewById<View>(R.id.cardDateTo).contentDescription = "Hasta ${legible(hasta)}. Cambiar fecha"
    }

    private fun marcarRango(id: Int?) {
        rangoActivo = id
        FechasRango.marcarRango(this, id)
        findViewById<TextView>(R.id.tvResumenTitulo).text =
            oracion(FechasRango.tituloResumen(id, desde, hasta))
    }

    private fun selectDesde(date: String) {
        desde = date
        mostrarFechas()
        marcarRango(null)
        if (hasta.isNotEmpty()) buscar(desde, hasta)
    }

    private fun selectHasta(date: String) {
        hasta = date
        mostrarFechas()
        marcarRango(null)
        if (desde.isNotEmpty()) buscar(desde, hasta)
    }

    private fun buscar(desdeSel: String, hastaSel: String, isRefresh: Boolean = false) {
        // Rango invertido (Desde > Hasta): antes se enviaba tal cual y el backend devolvía vacío.
        val (desde, hasta) = if (desdeSel > hastaSel) hastaSel to desdeSel else desdeSel to hastaSel

        if (rangoActivo == null) {
            findViewById<TextView>(R.id.tvResumenTitulo).text = oracion(FechasRango.rangoLegible(desde, hasta))
        }

        val id = ++busquedaActual
        if (!isRefresh) {
            // Cargando en el lugar de la lista (no tapa filtros ni rangos)
            findViewById<View>(R.id.lyt_empty_result).visibility = View.GONE
            findViewById<View>(R.id.recycler_view).visibility = View.GONE
            findViewById<View>(R.id.lyt_loading).visibility = View.VISIBLE
        }

        ApiService.fetchReporteFacturacion(
            desde = desde,
            hasta = hasta,
            onResult = { items ->
                if (id != busquedaActual || isFinishing || isDestroyed) return@fetchReporteFacturacion
                facturas.clear()
                facturas.addAll(items)
                mostrarResultados(null)
            },
            onError = { error ->
                if (id != busquedaActual || isFinishing || isDestroyed) return@fetchReporteFacturacion
                facturas.clear()
                mostrarResultados(error)
            }
        )
    }

    /** [error] no nulo = la búsqueda falló; se muestra en el estado vacío con "Reintentar". */
    private fun mostrarResultados(error: String?) {
        findViewById<SwipeRefreshLayout>(R.id.swipeRefresh).isRefreshing = false
        findViewById<View>(R.id.lyt_loading).visibility = View.GONE

        val rv = findViewById<RecyclerView>(R.id.recycler_view)
        val total = facturas.sumOf { it.total.replace(",", "").trim().toDoubleOrNull() ?: 0.0 }
        findViewById<TextView>(R.id.id_factura_total).text = "C$ ${fmt.format(total)}"
        findViewById<TextView>(R.id.id_factura_count).text =
            "${facturas.size} factura${if (facturas.size == 1) "" else "s"}"
        findViewById<View>(R.id.summaryBanner).contentDescription =
            "${findViewById<TextView>(R.id.tvResumenTitulo).text}: ${facturas.size} " +
                "factura${if (facturas.size == 1) "" else "s"}, total C$ ${fmt.format(total)}"

        if (facturas.isEmpty()) {
            findViewById<TextView>(R.id.tvEmptyTitulo).text =
                if (error != null) "No se pudo cargar" else "Sin facturas"
            findViewById<TextView>(R.id.tvEmptySubtitulo).text =
                if (error != null) error
                else "No hay facturas en este rango. Prueba con otras fechas."
            findViewById<View>(R.id.btnReintentar).visibility = if (error != null) View.VISIBLE else View.GONE
            findViewById<View>(R.id.lyt_empty_result).visibility = View.VISIBLE
            rv.visibility = View.GONE
            rv.adapter = null
            return
        }

        findViewById<View>(R.id.lyt_empty_result).visibility = View.GONE
        rv.visibility = View.VISIBLE
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = ReporteFacturaAdapter(facturas.toList()) { factura ->
            val intent = Intent(this, FacturaDetailActivity::class.java)
            intent.putExtra("factura", ItemFacturaPendiente(
                numero = factura.numero,
                saldo = factura.saldo.ifEmpty { factura.total },
                vencimiento = factura.vencimiento,
                saldoActual = factura.saldo.ifEmpty { factura.total }
            ))
            intent.putExtra(FacturaDetailActivity.EXTRA_READ_ONLY, true)
            intent.putExtra(FacturaDetailActivity.EXTRA_FECHA, factura.fecha)
            intent.putExtra(FacturaDetailActivity.EXTRA_TOTAL, factura.total)
            intent.putExtra(FacturaDetailActivity.EXTRA_CLIENTE, factura.cliente)
            intent.putExtra(FacturaDetailActivity.EXTRA_SALDO_DESCONOCIDO, factura.saldo.isBlank())
            startActivity(intent)
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }

    /** "ÚLTIMOS 7 DÍAS" → "Últimos 7 días": títulos en oración, no en mayúsculas. */
    private fun oracion(texto: String): String {
        val es = Locale("es")
        return texto.lowercase(es).replaceFirstChar { it.titlecase(es) }
    }

    /** Abre el calendario en la fecha ya seleccionada (antes siempre abría en hoy). */
    private fun showDatePicker(actual: String, onDateSelected: (String) -> Unit) {
        val cal = Calendar.getInstance()
        runCatching { dateFormat.parse(actual) }.getOrNull()?.let { cal.time = it }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                val m = (month + 1).toString().padStart(2, '0')
                val d = day.toString().padStart(2, '0')
                onDateSelected("$year-$m-$d")
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }
}
