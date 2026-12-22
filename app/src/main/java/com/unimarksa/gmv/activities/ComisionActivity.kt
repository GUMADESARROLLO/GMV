package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
                if (m != mes || a != anno) datos = null
                mes = m; anno = a
                pintarPeriodo()
                cargar()
            }
        }
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.umk_royal))
        binding.swipeRefresh.setOnRefreshListener { cargar() }
        binding.btnReintentar.setOnClickListener { cargar() }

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
        binding.lytAviso.visibility = View.GONE
        mostrarContenido(cargando = true)

        ApiService.fetchComision(
            mes = mes, anno = anno,
            onResult = { c ->
                if (id != cargaId || isFinishing || isDestroyed) return@fetchComision
                binding.swipeRefresh.isRefreshing = false
                datos = c
                pintar(c)
                mostrarContenido(cargando = false)
            },
            onError = {
                if (id != cargaId || isFinishing || isDestroyed) return@fetchComision
                binding.swipeRefresh.isRefreshing = false
                binding.txtAviso.text =
                    if (datos == null) "No se pudieron cargar las comisiones de ${IndicadoresUi.periodoLargo(mes, anno)}."
                    else "No se pudo actualizar. Estos son los últimos datos cargados."
                binding.lytAviso.visibility = View.VISIBLE
                mostrarContenido(cargando = false)
            }
        )
    }

    /** Las cifras solo se muestran si son del período elegido (datos se borra al cambiar de mes). */
    private fun mostrarContenido(cargando: Boolean) {
        binding.lytContenido.visibility = if (datos != null) View.VISIBLE else View.GONE
        binding.lytContenido.alpha = if (cargando) 0.5f else 1f
        binding.txtCargando.visibility = if (cargando && datos == null) View.VISIBLE else View.GONE
    }

    // ── Pintado ──────────────────────────────────────────────────────────────

    private fun pintar(c: ItemComision) {
        // Total a recibir
        binding.txtTotalCompensacion.text = IndicadoresUi.moneda(c.totalCompensacion)
        val extra = c.totalCompensacion - c.salarioBase
        binding.txtTotalDetalle.text =
            if (extra > 0) "Incluye ${IndicadoresUi.moneda(extra)} en comisiones y bonos"
            else "Salario garantizado, aún sin comisiones"
        binding.txtCumplimiento.text = IndicadoresUi.pct(c.cumplimiento)
        binding.barCumplimiento.setProgress(c.cumplimiento.toFloat().coerceIn(0f, 100f))

        // Cómo se compone
        val filas = binding.lytComposicion
        filas.removeAllViews()
        // Sin fila "Total": es la cifra grande de la tarjeta de arriba
        IndicadoresUi.fila(filas, "Salario garantizado", IndicadoresUi.moneda(c.salarioBase))
        IndicadoresUi.fila(filas, "Comisión por ventas", IndicadoresUi.moneda(c.comisionVentas), colorGanancia(c.comisionVentas))
        IndicadoresUi.fila(filas, "Bono por cobertura", IndicadoresUi.moneda(c.bonoCobertura), colorGanancia(c.bonoCobertura))

        pintarLista(c)

        // Cobertura de clientes
        binding.txtClientesFacturados.text = entero(c.clientesFacturados)
        val hayMeta = c.clientesMeta > 0
        val avance = if (hayMeta) c.clientesFacturados / c.clientesMeta * 100 else 0.0
        IndicadoresUi.pintarChipAvance(binding.chipCobertura, avance, hayMeta, IndicadoresUi.avanceEsperado(mes, anno))
        binding.barCobertura.setProgress(avance.toFloat().coerceIn(0f, 100f))
        val faltan = c.clientesMeta - c.clientesFacturados
        binding.txtCoberturaFaltan.apply {
            when {
                !hayMeta -> { text = "Sin meta de clientes este período"; color(R.color.umk_ink_soft) }
                faltan > 0 -> { text = "Faltan ${entero(faltan)} clientes para la meta"; color(R.color.umk_ink_soft) }
                else -> { text = "Meta de clientes cumplida"; color(R.color.umk_success) }
            }
        }
        val cobertura = binding.lytCobertura
        cobertura.removeAllViews()
        if (hayMeta) IndicadoresUi.fila(cobertura, "Meta de clientes", entero(c.clientesMeta))
        IndicadoresUi.fila(cobertura, "Promedio de clientes", entero(c.clientesPromedio))
    }

    /** Verde solo cuando hay dinero ganado; en cero, gris. */
    @ColorRes
    private fun colorGanancia(v: Double) = if (v > 0) R.color.umk_success else R.color.umk_ink_muted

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
        IndicadoresUi.fila(filas, if (esTotal) "Ítems facturados" else "Artículos (SKU)", l.skus)
        IndicadoresUi.fila(filas, "Venta", IndicadoresUi.moneda(l.venta))
        if (!esTotal) {
            val factor = l.factor.trim()
            val sinFactor = factor.isEmpty() || factor == "-"
            IndicadoresUi.fila(filas, "Factor de comisión", if (sinFactor) "No aplica" else "$factor %",
                if (sinFactor) R.color.umk_ink_muted else R.color.umk_ink)
        }
        IndicadoresUi.fila(filas, "Notas de crédito",
            if (l.notasCredito > 0) "− ${IndicadoresUi.moneda(l.notasCredito)}" else IndicadoresUi.moneda(0.0),
            if (l.notasCredito > 0) R.color.umk_danger else R.color.umk_ink_muted)
        IndicadoresUi.fila(filas, "Comisión", IndicadoresUi.moneda(l.comision), colorGanancia(l.comision), negrita = true)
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
        binding.txtPeriod.text = IndicadoresUi.periodo(mes, anno)
        binding.chipPeriod.contentDescription = "Período ${IndicadoresUi.periodoLargo(mes, anno)}. Cambiar período"
    }

    private fun entero(v: Double) = String.format(Locale.US, "%,d", Math.round(v))

    private fun TextView.color(@ColorRes res: Int) = setTextColor(ContextCompat.getColor(context, res))

    override fun onDestroy() {
        cargaId++ // invalida respuestas pendientes
        super.onDestroy()
    }
}
