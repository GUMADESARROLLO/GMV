package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import com.unimarksa.gmv.databinding.ActivityComisionBinding
import com.unimarksa.gmv.models.ItemComision
import com.unimarksa.gmv.models.ListaComision
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.tools.IndicadoresUi
import com.unimarksa.gmv.tools.SessionManager
import java.util.Calendar
import java.util.Locale

/**
 * Mis comisiones (portado de GMV3 → ComisionActivity, servidor SAC).
 * Responde primero "¿cuánto voy a recibir?" y luego de dónde sale: salario, comisión 80/20 y bono
 * por cobertura de clientes. El detalle por artículo está en [ArticulosComisionActivity].
 */
class ComisionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityComisionBinding

    private var mes = Calendar.getInstance().get(Calendar.MONTH) + 1
    private var anno = Calendar.getInstance().get(Calendar.YEAR)

    /** Identifica la carga vigente: la respuesta de un período anterior se descarta. */
    private var cargaId = 0
    private var datos: ItemComision? = null
    private var segmento = R.id.seg_lista80

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityComisionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        BarrasSistema.aplicar(this, R.color.umk_mist)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        val ruta = SessionManager.getUsername().uppercase()
        binding.txtRuta.text = "Ruta $ruta · ${SessionManager.getFullName().ifEmpty { ruta }}"

        binding.chipPeriod.setOnClickListener {
            IndicadoresUi.selectorMes(this, mes, anno) { m, a ->
                mes = m; anno = a
                pintarPeriodo()
                cargar()
            }
        }
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.umk_royal))
        binding.swipeRefresh.setOnRefreshListener { cargar() }

        listOf(binding.segLista80, binding.segLista20, binding.segTotal).forEach { seg ->
            seg.setOnClickListener {
                segmento = seg.id
                pintarSegmento()
                datos?.let { pintarLista(it) }
            }
        }
        pintarSegmento()

        binding.rowArticulos.setOnClickListener {
            startActivity(
                Intent(this, ArticulosComisionActivity::class.java)
                    .putExtra(ArticulosComisionActivity.EXTRA_MES, mes)
                    .putExtra(ArticulosComisionActivity.EXTRA_ANNO, anno)
            )
        }

        pintarPeriodo()
        cargar()
    }

    // ── Carga ────────────────────────────────────────────────────────────────

    private fun cargar() {
        val id = ++cargaId
        binding.swipeRefresh.isRefreshing = true
        // Atenuar mientras carga: deja claro que los números aún no son del período elegido
        binding.lytContenido.alpha = 0.5f

        ApiService.fetchComision(
            mes = mes, anno = anno,
            onResult = { c ->
                if (id != cargaId || isFinishing || isDestroyed) return@fetchComision
                binding.swipeRefresh.isRefreshing = false
                binding.lytContenido.alpha = 1f
                datos = c
                pintar(c)
            },
            onError = {
                if (id != cargaId || isFinishing || isDestroyed) return@fetchComision
                binding.swipeRefresh.isRefreshing = false
                binding.lytContenido.alpha = 1f
                Snackbar.make(binding.root, "No se pudo cargar la comisión", Snackbar.LENGTH_LONG)
                    .setAction("Reintentar") { cargar() }
                    .setActionTextColor(ContextCompat.getColor(this, R.color.umk_cyan))
                    .show()
            }
        )
    }

    // ── Pintado ──────────────────────────────────────────────────────────────

    private fun pintar(c: ItemComision) {
        // Total a recibir
        binding.txtTotalCompensacion.text = IndicadoresUi.moneda(c.totalCompensacion)
        val extra = c.totalCompensacion - c.salarioBase
        binding.txtTotalDetalle.text =
            if (extra > 0) "Salario base + ${IndicadoresUi.moneda(extra)} en comisiones y bonos"
            else "Salario garantizado (aún sin comisiones)"
        binding.cardTotal.contentDescription =
            "Total a recibir ${IndicadoresUi.moneda(c.totalCompensacion)}. Cumplimiento 80/20 ${IndicadoresUi.pct(c.cumplimiento)}"
        binding.txtCumplimiento.text = IndicadoresUi.pct(c.cumplimiento)
        binding.barCumplimiento.setProgress(c.cumplimiento.toFloat().coerceIn(0f, 100f))

        // Cómo se compone
        val filas = binding.lytComposicion
        filas.removeAllViews()
        fila(filas, "Salario garantizado", IndicadoresUi.moneda(c.salarioBase), R.color.umk_ink, primera = true)
        fila(filas, "Comisión por ventas", IndicadoresUi.moneda(c.comisionVentas),
            if (c.comisionVentas > 0) R.color.umk_success else R.color.umk_ink_muted)
        fila(filas, "Bono por cobertura", IndicadoresUi.moneda(c.bonoCobertura),
            if (c.bonoCobertura > 0) R.color.umk_success else R.color.umk_ink_muted)
        fila(filas, "Total", IndicadoresUi.moneda(c.totalCompensacion), R.color.umk_success, negrita = true)

        pintarLista(c)

        // Cobertura de clientes
        binding.txtClientesFacturados.text = entero(c.clientesFacturados)
        binding.txtClientesMeta.text = entero(c.clientesMeta)
        binding.txtClientesPromedio.text = entero(c.clientesPromedio)
        val hayMeta = c.clientesMeta > 0
        val avance = if (hayMeta) c.clientesFacturados / c.clientesMeta * 100 else 0.0
        IndicadoresUi.pintarChipAvance(binding.chipCobertura, avance, hayMeta)
        binding.barCobertura.setProgress(avance.toFloat().coerceIn(0f, 100f))
        val faltan = c.clientesMeta - c.clientesFacturados
        binding.txtCoberturaFaltan.apply {
            when {
                !hayMeta -> { text = ""; color(R.color.umk_ink_soft) }
                faltan > 0 -> { text = "Faltan ${entero(faltan)} clientes para la meta"; color(R.color.umk_ink_soft) }
                else -> { text = "Meta de clientes cumplida"; color(R.color.umk_success) }
            }
        }
        binding.txtBonoCobertura.text = IndicadoresUi.moneda(c.bonoCobertura)
        binding.txtBonoCobertura.color(if (c.bonoCobertura > 0) R.color.umk_success else R.color.umk_ink_muted)
    }

    /** Filas de la lista elegida en el control segmentado (80 / 20 / Total). */
    private fun pintarLista(c: ItemComision) {
        val esTotal = segmento == R.id.seg_total
        val l: ListaComision = when (segmento) {
            R.id.seg_lista20 -> c.lista20
            R.id.seg_total -> c.total
            else -> c.lista80
        }
        val filas = binding.lytLista
        filas.removeAllViews()
        fila(filas, if (esTotal) "Ítems facturados" else "SKUs", l.skus, R.color.umk_ink, primera = true)
        fila(filas, "Venta", IndicadoresUi.moneda(l.venta), R.color.umk_ink)
        if (!esTotal) {
            val factor = l.factor.trim()
            fila(filas, "Factor de comisión",
                if (factor.isEmpty() || factor == "-") "No aplica" else "$factor %",
                if (factor.isEmpty() || factor == "-") R.color.umk_ink_muted else R.color.umk_royal)
        }
        fila(filas, "Notas de crédito",
            if (l.notasCredito > 0) "− ${IndicadoresUi.moneda(l.notasCredito)}" else IndicadoresUi.moneda(0.0),
            if (l.notasCredito > 0) R.color.umk_danger else R.color.umk_ink_muted)
        fila(filas, "Comisión", IndicadoresUi.moneda(l.comision),
            if (l.comision > 0) R.color.umk_success else R.color.umk_ink_muted, negrita = true)
    }

    /** Fila etiqueta · valor de 44dp con separador. */
    private fun fila(
        contenedor: LinearLayout, etiqueta: String, valor: String, @ColorRes colorValor: Int,
        primera: Boolean = false, negrita: Boolean = false
    ) {
        val dp = resources.displayMetrics.density
        if (!primera) contenedor.addView(View(this).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.umk_line))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (1 * dp).toInt())
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = (44 * dp).toInt()
            contentDescription = "$etiqueta: $valor"
        }
        row.addView(TextView(this).apply {
            text = etiqueta
            textSize = if (negrita) 15f else 14f
            setTextColor(ContextCompat.getColor(context, if (negrita) R.color.umk_ink else R.color.umk_ink_soft))
            typeface = android.graphics.Typeface.create(typeface, if (negrita) 800 else 400, false)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = valor
            textSize = if (negrita) 16f else 14f
            fontFeatureSettings = "tnum"
            setTextColor(ContextCompat.getColor(context, colorValor))
            typeface = android.graphics.Typeface.create(typeface, if (negrita) 800 else 700, false)
        })
        contenedor.addView(row)
    }

    private fun pintarSegmento() {
        listOf(binding.segLista80, binding.segLista20, binding.segTotal).forEach { tv ->
            val sel = tv.id == segmento
            tv.setBackgroundResource(if (sel) R.drawable.bg_segmentado_indicador else 0)
            tv.setTextColor(ContextCompat.getColor(this, if (sel) R.color.umk_ink else R.color.umk_ink_soft))
            tv.isSelected = sel
        }
    }

    private fun pintarPeriodo() {
        val p = IndicadoresUi.periodo(mes, anno)
        binding.txtPeriod.text = p
        binding.chipPeriod.contentDescription = "Período $p. Cambiar período"
    }

    private fun entero(v: Double) = String.format(Locale.US, "%,d", Math.round(v))

    private fun TextView.color(@ColorRes res: Int) = setTextColor(ContextCompat.getColor(context, res))

    override fun onDestroy() {
        cargaId++ // invalida respuestas pendientes
        super.onDestroy()
    }
}
