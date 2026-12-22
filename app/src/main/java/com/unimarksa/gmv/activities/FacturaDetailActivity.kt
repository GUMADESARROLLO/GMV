package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.adapters.DetalleFacturaAdapter
import com.unimarksa.gmv.databinding.ActivityFacturaDetailBinding
import com.unimarksa.gmv.models.ItemFacturaPendiente
import com.unimarksa.gmv.models.ItemPagoFactura
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.PagoManager
import com.unimarksa.gmv.tools.PagoFacturaDialog

class FacturaDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_READ_ONLY = "readOnly"
        const val EXTRA_DESC_CONTADO = "descContado"
        const val EXTRA_DESC_CANCELACION = "descCancelacion"
        /** Cliente de la factura: el pago queda en el recibo de ese cliente. */
        const val EXTRA_COD_CLIENTE = "codCliente"
        /** Solo informativos (los manda Facturación): fecha de emisión, total y nombre del cliente. */
        const val EXTRA_FECHA = "fechaFactura"
        const val EXTRA_TOTAL = "totalFactura"
        const val EXTRA_CLIENTE = "nombreCliente"
        /** true si el reporte no trajo saldo (el saldo recibido es en realidad el total): no se muestra. */
        const val EXTRA_SALDO_DESCONOCIDO = "saldoDesconocido"
    }

    private lateinit var binding: ActivityFacturaDetailBinding
    private var factura: ItemFacturaPendiente? = null
    private var isReadOnly = false
    private var observaciones: List<Pair<String?, String>> = emptyList()
    /** DESC_EXCEPCION del detalle: permite el descuento por cancelación aunque esté vencida. */
    private var descExcepcion = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityFacturaDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        BarrasSistema.aplicar(this, R.color.umk_mist)

        binding.btnObservaciones.setOnClickListener { mostrarObservaciones() }

        binding.btnBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.btnReintentarArticulos.setOnClickListener { factura?.let { loadDetalle(it.numero) } }

        factura = intent.getSerializableExtra("factura") as? ItemFacturaPendiente
        factura?.let { bindHeader(it) }

        isReadOnly = intent.getBooleanExtra(EXTRA_READ_ONLY, false)
        if (isReadOnly) {
            // Solo lectura: sin Registrar pago, pero el saldo sigue a la vista (si se conoce)
            binding.btnRegistrarPago.visibility = View.GONE
            val sinSaldo = intent.getBooleanExtra(EXTRA_SALDO_DESCONOCIDO, false)
            binding.lytBottomActions.visibility = if (sinSaldo) View.GONE else View.VISIBLE
        } else {
            binding.btnRegistrarPago.setOnClickListener {
                confirmarYRegistrarPago()
            }
        }
    }

    private fun bindHeader(f: ItemFacturaPendiente) {
        fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0
        fun fmt(v: Double) = "C$ ${"%,.2f".format(v)}"
        fun fecha(raw: String) = FechasRango.diaDe(raw)?.let { FechasRango.FECHA_CORTA.format(it) } ?: raw.trim()
        fun color(res: Int) = ContextCompat.getColor(this, res)

        binding.tvToolbarTitle.text = "Factura ${f.numero}"

        val cliente = intent.getStringExtra(EXTRA_CLIENTE).orEmpty().trim()
        binding.tvDetailCliente.text = cliente
        binding.tvDetailCliente.visibility = if (cliente.isNotEmpty()) View.VISIBLE else View.GONE

        // Saldo: rojo solo si está vencida con saldo; verde si ya está pagada
        val saldo = monto(f.saldo)
        val diasVence = FechasRango.diaDe(f.vencimiento)?.let { FechasRango.diasDesdeHoy(it) }
        val pagada = saldo <= 0.005
        val vencida = !pagada && diasVence != null && diasVence < 0
        binding.tvFacturaSaldoBottom.text = fmt(saldo)
        binding.tvFacturaSaldoBottom.setTextColor(color(when {
            pagada -> R.color.umk_success
            vencida -> R.color.umk_danger
            else -> R.color.umk_ink
        }))
        binding.tvSaldoLabel.text = if (pagada) "Saldo · pagada" else getString(R.string.factura_detail_saldo)
        binding.rowSaldo.contentDescription =
            "Saldo ${fmt(saldo)}${if (pagada) ", pagada" else if (vencida) ", vencida" else ""}"

        // Resumen agrupado: solo filas con dato
        val emitida = intent.getStringExtra(EXTRA_FECHA).orEmpty()
        binding.tvEmitida.text = fecha(emitida)
        binding.rowEmitida.visibility = if (emitida.isNotBlank()) View.VISIBLE else View.GONE

        val hayVence = f.vencimiento.isNotBlank()
        binding.rowVence.visibility = if (hayVence) View.VISIBLE else View.GONE
        if (hayVence) {
            binding.tvDetailVencimiento.text = fecha(f.vencimiento)
            binding.tvDetailVencimientoLabel.text = if (diasVence != null && diasVence < 0) "Venció" else "Vence"
            val (sub, subColor) = when {
                pagada || diasVence == null -> null to R.color.umk_ink_muted
                diasVence < 0 -> "Hace ${-diasVence} día${if (diasVence == -1) "" else "s"}" to R.color.umk_danger
                diasVence == 0 -> "Hoy" to R.color.status_pending_text
                diasVence <= 7 -> "En $diasVence día${if (diasVence == 1) "" else "s"}" to R.color.status_pending_text
                else -> null to R.color.umk_ink_muted
            }
            binding.tvDetailVencimientoSub.text = sub.orEmpty()
            binding.tvDetailVencimientoSub.setTextColor(color(subColor))
            binding.tvDetailVencimientoSub.visibility = if (sub != null) View.VISIBLE else View.GONE
            binding.tvDetailVencimiento.setTextColor(color(if (vencida) R.color.umk_danger else R.color.umk_ink))
        }

        val total = intent.getStringExtra(EXTRA_TOTAL).orEmpty()
        binding.tvTotalFactura.text = fmt(monto(total))
        binding.rowTotal.visibility = if (total.isNotBlank()) View.VISIBLE else View.GONE

        val filas = listOf(binding.rowEmitida, binding.rowVence, binding.rowTotal).map { it.visibility == View.VISIBLE }
        binding.divVence.visibility = if (filas[1] && filas[0]) View.VISIBLE else View.GONE
        binding.divTotal.visibility = if (filas[2] && (filas[0] || filas[1])) View.VISIBLE else View.GONE
        binding.lytResumen.visibility = if (filas.any { it }) View.VISIBLE else View.GONE

        loadDetalle(f.numero)
    }

    private fun loadDetalle(numero: String) {
        binding.lytSinArticulos.visibility = View.GONE
        binding.lytArticulos.visibility = View.GONE
        binding.lytCargandoArticulos.visibility = View.VISIBLE
        ApiService.fetchDetalleFactura(
            numeroFactura = numero,
            onResult = { detalle ->
                if (isFinishing || isDestroyed) return@fetchDetalleFactura
                binding.lytCargandoArticulos.visibility = View.GONE
                descExcepcion = detalle.descExcepcion
                val items = detalle.items
                if (items.isEmpty()) {
                    mostrarSinArticulos(null)
                } else {
                    binding.rvArticulos.layoutManager = LinearLayoutManager(this)
                    binding.rvArticulos.adapter = DetalleFacturaAdapter(items)
                    binding.lytArticulos.visibility = View.VISIBLE
                    prepararObservaciones(items)
                    binding.tvConteoArticulos.text = "${items.size} artículo${if (items.size == 1) "" else "s"}"
                    binding.tvConteoArticulos.visibility = View.VISIBLE
                }
            },
            onError = { error ->
                if (isFinishing || isDestroyed) return@fetchDetalleFactura
                binding.lytCargandoArticulos.visibility = View.GONE
                mostrarSinArticulos(error)
            }
        )
    }

    /** Estado vacío de artículos; con [error] explica qué pasó y ofrece Reintentar. */
    private fun mostrarSinArticulos(error: String?) {
        binding.tvSinArticulos.text =
            if (error != null) "No se pudieron cargar los artículos.\n$error"
            else "Esta factura no tiene artículos"
        binding.btnReintentarArticulos.visibility = if (error != null) View.VISIBLE else View.GONE
        binding.lytSinArticulos.visibility = View.VISIBLE
    }

    /**
     * OBSERVACIONES llega en cada línea del detalle (normalmente el mismo comentario repetido).
     * Si todas coinciden se muestra una sola vez; si alguna línea trae uno distinto, se lista
     * con el artículo al que pertenece.
     */
    private fun prepararObservaciones(items: List<com.unimarksa.gmv.models.ItemDetalleFactura>) {
        val conTexto = items.filter { it.observaciones.isNotBlank() }
        val distintas = conTexto.map { it.observaciones.trim() }.distinct()
        observaciones = when {
            distintas.isEmpty() -> emptyList()
            distintas.size == 1 -> listOf(null to distintas.first())
            else -> conTexto.distinctBy { it.observaciones.trim() }
                .map { it.descripcion.ifBlank { it.articulo } to it.observaciones.trim() }
        }
        val hay = observaciones.isNotEmpty()
        binding.btnObservaciones.isEnabled = true
        binding.btnObservaciones.alpha = 1f
        binding.dotObservaciones.visibility = if (hay) View.VISIBLE else View.GONE
        binding.btnObservaciones.contentDescription =
            if (hay) "Ver observaciones de la factura" else "La factura no tiene observaciones"
    }

    private fun mostrarObservaciones() {
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_observaciones, null)
        view.findViewById<android.widget.TextView>(R.id.tvObsFactura).text = "Factura ${factura?.numero.orEmpty()}"
        val contenedor = view.findViewById<android.widget.LinearLayout>(R.id.lytObservaciones)
        val dp = resources.displayMetrics.density

        fun bloque(titulo: String?, texto: String, italica: Boolean = false) {
            val card = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_tarjeta_perfil)
                val p = (14 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (contenedor.childCount > 0) topMargin = (8 * dp).toInt() }
            }
            if (titulo != null) {
                card.addView(android.widget.TextView(this).apply {
                    text = titulo
                    setTextColor(ContextCompat.getColor(context, R.color.umk_ink_muted))
                    textSize = 12f
                    maxLines = 2
                    setPadding(0, 0, 0, (4 * dp).toInt())
                })
            }
            card.addView(android.widget.TextView(this).apply {
                text = texto
                setTextColor(ContextCompat.getColor(context, if (italica) R.color.umk_ink_muted else R.color.umk_ink))
                textSize = 15f
                setLineSpacing(0f, 1.2f)
                setTextIsSelectable(!italica)
            })
            contenedor.addView(card)
        }

        if (observaciones.isEmpty()) bloque(null, "Esta factura no tiene observaciones.", italica = true)
        else observaciones.forEach { (titulo, texto) -> bloque(titulo, texto) }

        view.findViewById<View>(R.id.btnCerrarObs).setOnClickListener { sheet.dismiss() }
        sheet.setContentView(view)
        sheet.show()
    }

    /** Si la factura ya está en el recibo, avisa y deja reemplazar ese pago en vez de duplicarlo. */
    private fun confirmarYRegistrarPago() {
        val numero = factura?.numero.orEmpty()
        val previo = PagoManager.pagos.getOrNull(PagoManager.indiceDe(numero))
        if (previo == null) { showPagoDialog(); return }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Ya está en el recibo")
            .setMessage("La factura $numero ya se agregó con C$ ${"%,.2f".format(previo.valorRecibido)} recibido. ¿Quieres reemplazar ese pago?")
            .setPositiveButton("Reemplazar") { _, _ -> showPagoDialog() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showPagoDialog() {
        val dialog = PagoFacturaDialog()
        val saldoStr = factura?.saldo ?: "0.00"
        dialog.setSaldo(saldoStr.replace(",", "").trim().toDoubleOrNull() ?: 0.0)
        dialog.setFactura(factura?.numero.orEmpty(), factura?.vencimiento.orEmpty())
        dialog.setDescuentos(
            contado = intent.getDoubleExtra(EXTRA_DESC_CONTADO, 0.0),
            cancelacion = intent.getDoubleExtra(EXTRA_DESC_CANCELACION, 0.0)
        )
        dialog.setVencida(com.unimarksa.gmv.tools.FechasRango.estaVencida(factura?.vencimiento.orEmpty()))
        dialog.setExcepcionCancelacion(descExcepcion)
        val actionListener: (String, Map<String, String>) -> Unit = { action, values ->
            val nc = values[PagoFacturaDialog.FIELD_NC] ?: "0.00"
            val ret = values[PagoFacturaDialog.FIELD_RETENCION] ?: "0.00"
            val desc = values[PagoFacturaDialog.FIELD_DESCUENTO] ?: "0.00"
            val rec = values[PagoFacturaDialog.FIELD_RECIBIDO] ?: "0.00"

            val saldoVal = saldoStr.replace(",", "").toDoubleOrNull() ?: 0.0
            val recVal = rec.replace(",", "").toDoubleOrNull() ?: 0.0
            val estado = when {
                action == "cancelacion" || action == "contado" -> "pagado"
                recVal < saldoVal -> "parcial"
                else -> "pendiente"
            }
            val pago = ItemPagoFactura(
                numero = factura?.numero ?: "",
                nc = nc.replace(",", "").toDoubleOrNull() ?: 0.0,
                retencion = ret.replace(",", "").toDoubleOrNull() ?: 0.0,
                descuento = desc.replace(",", "").toDoubleOrNull() ?: 0.0,
                valorRecibido = recVal,
                saldo = saldoVal,
                action = action,
                estado = estado,
                codCliente = intent.getStringExtra(EXTRA_COD_CLIENTE).orEmpty()
            )
            // Reemplaza el pago anterior de esta factura (misma posición) en vez de duplicarlo
            val previo = PagoManager.indiceDe(pago.numero)
            if (previo >= 0) PagoManager.reemplazar(previo, pago) else PagoManager.add(pago)

            Snackbar.make(binding.root, "Pago agregado a la lista", Snackbar.LENGTH_LONG).show()
        }
        dialog.setOnActionListener(actionListener)
        dialog.show(supportFragmentManager, "PagoFacturaDialog")
    }
}
