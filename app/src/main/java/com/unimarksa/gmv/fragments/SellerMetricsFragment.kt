package com.unimarksa.gmv.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.unimarksa.gmv.R
import com.unimarksa.gmv.databinding.FragmentSellerMetricsBinding
import com.unimarksa.gmv.models.ItemStatArticulo
import com.unimarksa.gmv.models.ItemStatRecup
import com.unimarksa.gmv.models.ItemStatVenta
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.IndicadoresUi
import com.unimarksa.gmv.tools.SessionManager
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * Mis estadísticas: cómo va la ruta en el período.
 * - Ventas: vendido vs meta (barra + cuánto falta / cuánto se superó) y unidades.
 * - Recuperación: recuperado vs meta, desglose crédito / contado.
 * - Saldo vencido: total y distribución por antigüedad (no depende del período: es al día de hoy).
 */
class SellerMetricsFragment : Fragment() {

    private var _binding: FragmentSellerMetricsBinding? = null
    private val binding get() = _binding!!
    private var currentMes = Calendar.getInstance().get(Calendar.MONTH) + 1
    private var currentAnno = Calendar.getInstance().get(Calendar.YEAR)

    /** Identifica la carga vigente: respuestas de un período anterior se descartan. */
    private var cargaId = 0
    private var pendientes = 0
    private val fallos = mutableListOf<String>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSellerMetricsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        val ruta = SessionManager.getUsername().uppercase()
        val nombre = SessionManager.getFullName()
        binding.txtSellerZone.text = if (nombre.isEmpty()) "Ruta $ruta" else "Ruta $ruta · $nombre"
        actualizarLabelPeriodo()

        binding.chipPeriod.setOnClickListener { showMonthPickerDialog() }
        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.umk_royal))
        binding.swipeRefresh.setOnRefreshListener { cargarDatos() }
        binding.btnReintentar.setOnClickListener { cargarDatos() }
        limpiarPeriodo()
        limpiarVencidos()

        cargarDatos()
    }

    // ── Carga ────────────────────────────────────────────────────────────────

    private fun cargarDatos() {
        val id = ++cargaId
        pendientes = 3
        fallos.clear()
        binding.swipeRefresh.isRefreshing = true
        binding.lytAviso.visibility = View.GONE
        // Atenuar mientras carga
        listOf(binding.cardVentas, binding.cardRecup, binding.cardVencidos).forEach { it.alpha = 0.5f }

        /** [fallo]: nombre de lo que no cargó; null si cargó bien. */
        fun terminar(tarjeta: View, fallo: String?) {
            if (id != cargaId || _binding == null) return
            tarjeta.alpha = 1f
            if (fallo != null) fallos += fallo
            if (--pendientes > 0) return
            binding.swipeRefresh.isRefreshing = false
            if (fallos.isNotEmpty()) {
                binding.txtAviso.text = "No se pudo actualizar: ${fallos.joinToString(", ")}."
                binding.lytAviso.visibility = View.VISIBLE
            }
        }

        val b = binding
        ApiService.fetchStatRuta(
            mes = currentMes, anno = currentAnno,
            onResult = { stat ->
                if (id == cargaId && _binding != null) actualizarVentas(stat)
                terminar(b.cardVentas, null)
            },
            onError = { terminar(b.cardVentas, "ventas") }
        )
        ApiService.fetchStatRecup(
            mes = currentMes, anno = currentAnno,
            onResult = { stat ->
                if (id == cargaId && _binding != null) actualizarRecuperacion(stat)
                terminar(b.cardRecup, null)
            },
            onError = { terminar(b.cardRecup, "recuperación") }
        )
        ApiService.fetchStatArticulo(
            onResult = { stat ->
                if (id == cargaId && _binding != null) actualizarVencidos(stat)
                terminar(b.cardVencidos, null)
            },
            onError = { terminar(b.cardVencidos, "saldo vencido") }
        )
    }

    /** Ventas y recuperación son del período: al cambiarlo se borran para no mostrar cifras de otro mes. */
    private fun limpiarPeriodo() {
        IndicadoresUi.limpiarChip(binding.txtVentasPercent)
        IndicadoresUi.limpiarChip(binding.idLblDiferenciaRecup)
        listOf(binding.idMetaVentaReal, binding.idRecupTotal).forEach { it.text = "—" }
        listOf(binding.idMetaVenta, binding.idMetaRecup, binding.idMetaFaltante, binding.txtRecupFaltante)
            .forEach { it.visibility = View.GONE }
        listOf(binding.barVentas, binding.idProgresRecup).forEach { it.setProgress(0f, animate = false) }
        binding.lytUnidades.removeAllViews()
        binding.lytRecup.removeAllViews()
    }

    private fun limpiarVencidos() {
        binding.idSaldoVencido.text = "—"
        binding.idSaldoVencido.color(R.color.umk_ink)
        binding.txtVencidoPct.visibility = View.GONE
        binding.lytBarraAging.visibility = View.GONE
        binding.lytAging.removeAllViews()
    }

    /** "Meta C$ X" y, bajo la barra, cuánto falta o cuánto se superó. */
    private fun pintarMeta(tvMeta: TextView, tvFalta: TextView, meta: Double, real: Double) {
        tvMeta.visibility = View.VISIBLE
        tvMeta.text = if (meta > 0) "Meta ${moneda(meta)}" else "Sin meta para este período"
        tvFalta.visibility = if (meta > 0) View.VISIBLE else View.GONE
        val falta = meta - real
        when {
            falta > 0 -> { tvFalta.text = "Faltan ${moneda(falta)}"; tvFalta.color(R.color.umk_ink_soft) }
            falta < 0 -> { tvFalta.text = "Meta superada por ${moneda(-falta)}"; tvFalta.color(R.color.umk_success) }
            else -> { tvFalta.text = "Meta cumplida"; tvFalta.color(R.color.umk_success) }
        }
    }

    // ── Ventas ───────────────────────────────────────────────────────────────

    private fun actualizarVentas(stat: ItemStatVenta) {
        val meta = stat.metaVenta
        val real = stat.ventaReal

        binding.idMetaVentaReal.text = moneda(real)
        pintarMeta(binding.idMetaVenta, binding.idMetaFaltante, meta, real)

        val pct = if (meta > 0) real / meta * 100 else 0.0
        IndicadoresUi.pintarChipAvance(binding.txtVentasPercent, pct, meta > 0,
            IndicadoresUi.avanceEsperado(currentMes, currentAnno))
        binding.barVentas.setProgress(pct.toFloat())

        val filas = binding.lytUnidades
        filas.removeAllViews()
        IndicadoresUi.fila(filas, "Unidades vendidas", "%,d".format(Locale.US, stat.vntCantiReal))
        IndicadoresUi.fila(filas, "Meta de unidades", "%,d".format(Locale.US, stat.vntCanti))
        val faltanU = stat.vntCanti - stat.vntCantiReal
        if (faltanU > 0) IndicadoresUi.fila(filas, "Unidades que faltan", "%,d".format(Locale.US, faltanU))
        else if (faltanU < 0) IndicadoresUi.fila(filas, "Unidades sobre la meta",
            "+%,d".format(Locale.US, abs(faltanU)), R.color.umk_success)
    }

    // ── Recuperación ─────────────────────────────────────────────────────────

    private fun actualizarRecuperacion(stat: ItemStatRecup) {
        val meta = stat.metaRecuperacion
        val total = stat.recupTotal

        binding.idRecupTotal.text = moneda(total)
        pintarMeta(binding.idMetaRecup, binding.txtRecupFaltante, meta, total)

        // Con meta 0 el backend devuelve Recup_cumple = 100: antes se mostraba "100%" con todo en cero
        val pct = if (meta > 0) total / meta * 100 else 0.0
        IndicadoresUi.pintarChipAvance(binding.idLblDiferenciaRecup, pct, meta > 0,
            IndicadoresUi.avanceEsperado(currentMes, currentAnno))
        binding.idProgresRecup.setProgress(pct.toFloat())

        val filas = binding.lytRecup
        filas.removeAllViews()
        IndicadoresUi.fila(filas, "Crédito", moneda(stat.recupCredito))
        IndicadoresUi.fila(filas, "Contado", moneda(stat.recupContado))
    }

    // ── Saldo vencido ────────────────────────────────────────────────────────

    private fun actualizarVencidos(stat: ItemStatArticulo) {
        fun n(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

        data class Tramo(val etiqueta: String, val monto: Double, @ColorRes val color: Int)
        val tramos = listOf(
            Tramo("No vencido", n(stat.noVencidos), R.color.umk_success),
            Tramo("1 – 30 días", n(stat.dias30), R.color.mora_warn),
            Tramo("31 – 60 días", n(stat.dias60), R.color.mora_60),
            Tramo("61 – 90 días", n(stat.dias90), R.color.mora_90),
            Tramo("91 – 120 días", n(stat.dias120), R.color.mora_danger),
            Tramo("Más de 120 días", n(stat.mas120), R.color.umk_danger)
        )
        val vencido = tramos.drop(1).sumOf { it.monto }
        val cartera = tramos.sumOf { it.monto }

        binding.idSaldoVencido.text = moneda(vencido)
        binding.idSaldoVencido.color(if (vencido > 0) R.color.umk_danger else R.color.umk_ink)
        binding.txtVencidoPct.visibility = View.VISIBLE
        binding.txtVencidoPct.text = when {
            cartera <= 0 -> "Sin saldo pendiente"
            vencido <= 0 -> "Nada vencido de ${moneda(cartera)} en cartera"
            else -> "${IndicadoresUi.pct(vencido / cartera * 100)} de ${moneda(cartera)} en cartera"
        }

        // Barra por antigüedad
        val dp = resources.displayMetrics.density
        val barra = binding.lytBarraAging
        barra.removeAllViews()
        barra.visibility = if (cartera > 0) View.VISIBLE else View.GONE
        tramos.filter { it.monto > 0 }.forEachIndexed { i, t ->
            barra.addView(View(requireContext()).apply {
                setBackgroundResource(R.drawable.bg_segmento)
                backgroundTintList = ContextCompat.getColorStateList(requireContext(), t.color)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, t.monto.toFloat()).apply {
                    if (i > 0) marginStart = (3 * dp).toInt()
                }
            })
        }

        // Filas: punto de color · etiqueta · monto · % de la cartera
        val filas = binding.lytAging
        filas.removeAllViews()
        tramos.forEach { t ->
            IndicadoresUi.fila(
                filas, t.etiqueta, moneda(t.monto),
                if (t.monto > 0) R.color.umk_ink else R.color.umk_ink_muted,
                punto = t.color
            )
        }
    }

    // ── Utilidades ───────────────────────────────────────────────────────────

    private fun TextView.color(@ColorRes res: Int) = setTextColor(ContextCompat.getColor(context, res))

    private fun moneda(v: Double) = IndicadoresUi.moneda(v)

    private fun actualizarLabelPeriodo() {
        binding.txtPeriod.text = IndicadoresUi.periodo(currentMes, currentAnno)
        binding.chipPeriod.contentDescription = "Período ${IndicadoresUi.periodoLargo(currentMes, currentAnno)}. Cambiar período"
    }

    private fun showMonthPickerDialog() {
        IndicadoresUi.selectorMes(requireContext(), currentMes, currentAnno) { mes, anno ->
            if (mes != currentMes || anno != currentAnno) limpiarPeriodo()
            currentMes = mes
            currentAnno = anno
            actualizarLabelPeriodo()
            cargarDatos()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        cargaId++ // invalida respuestas pendientes
        _binding = null
    }
}
