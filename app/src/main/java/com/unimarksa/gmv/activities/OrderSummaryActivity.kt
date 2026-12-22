package com.unimarksa.gmv.activities

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.squareup.picasso.Picasso
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.databinding.ActivityOrderSummaryBinding
import com.unimarksa.gmv.models.ResultadoEdicion
import com.unimarksa.gmv.tools.CartManager
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OrderSummaryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOrderSummaryBinding
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private var progressDialog: Dialog? = null
    /** Notas del pedido (se editan en una hoja aparte) */
    private var notas: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityOrderSummaryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BarrasSistema.aplicar(this, R.color.umk_mist)

        setupToolbar()
        setupClientInfo()
        setupOrderInfo()
        populateItems()
        setupListeners()
        updateTotals()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
    }

    private fun setupClientInfo() {
        val cliente = CartManager.currentCliente
        if (cliente != null) {
            binding.cardClient.visibility = View.VISIBLE
            binding.tvClientName.text = cliente.nombre
            binding.tvClientCode.text = "Código ${cliente.codCliente}"
            binding.tvClientDireccion.text = cliente.direccion.ifBlank { "Sin dirección" }
            binding.tvClientAvatar.text = cliente.nombre.split(" ")
                .filter { it.isNotBlank() && it.first().isLetter() }
                .take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "CL" }
        } else {
            binding.cardClient.visibility = View.GONE
        }
    }

    private fun setupOrderInfo() {
        // En edición se conserva el código del pedido y su nota original
        val edicion = CartManager.edicion
        binding.tvOrderCode.text = edicion?.codigo ?: CartManager.generarCodigoPedido()
        if (edicion != null) notas = edicion.observaciones

        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "NI"))
        binding.tvOrderDate.text = dateFmt.format(Date())
    }

    private fun populateItems() {
        val items = CartManager.currentItems
        binding.tvArticulosTitle.text = "Artículos (${items.size})"
        binding.lytItems.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (item in items) {
            val row = inflater.inflate(R.layout.item_summary_product, binding.lytItems, false) as android.view.View
            row.findViewById<TextView>(R.id.tv_item_name).text = item.producto.nombre
            row.findViewById<TextView>(R.id.tv_item_sku).text = item.producto.codArticulo
            val qtyTxt = if (item.cantidad == item.cantidad.toLong().toDouble()) item.cantidad.toLong().toString() else item.cantidad.toString()
            row.findViewById<TextView>(R.id.tv_item_qty).text = "x$qtyTxt"
            row.findViewById<TextView>(R.id.tv_item_price).text = "C$ ${fmt.format(item.producto.precio.replace(",", "").toDoubleOrNull() ?: 0.0)}"
            row.findViewById<TextView>(R.id.tv_item_subtotal).text = "C$ ${fmt.format(item.subtotal)}"
            val tvBonif = row.findViewById<TextView>(R.id.tv_item_bonificado)
            if (item.selectedBonificado != null) {
                tvBonif.text = "${item.selectedBonificado}"
                tvBonif.visibility = android.view.View.VISIBLE
            } else {
                tvBonif.visibility = android.view.View.GONE
            }
            val imgUrl = item.producto.imagenUrl
            val ivImage = row.findViewById<android.widget.ImageView>(R.id.tv_item_image)
            if (!imgUrl.isNullOrBlank()) {
                Picasso.get().load(imgUrl).placeholder(R.drawable.ic_placeholder_product).resize(150, 150).centerCrop().into(ivImage)
            }
            binding.lytItems.addView(row)
        }
    }

    private fun setupListeners() {
        binding.btnEdit.setOnClickListener { finish() }
        binding.rowNotas.setOnClickListener { abrirNotas() }
        pintarNotas()

        // Enviar deslizando (igual que recibos y solicitudes): el gesto ya es la confirmación
        val deslizar = binding.btnConfirm
        deslizar.texto = if (CartManager.edicion != null) "Guardar cambios" else "Enviar"
        deslizar.onConfirmado = {
            if (CartManager.currentItems.isEmpty() || CartManager.currentCliente == null) {
                // submitOrder no haría nada y el control quedaría girando
                deslizar.reiniciar()
                MaterialAlertDialogBuilder(this)
                    .setTitle("No se puede enviar")
                    .setMessage("El carrito está vacío o no hay un cliente seleccionado.")
                    .setPositiveButton("OK", null)
                    .show()
            } else if (CartManager.edicion != null) {
                guardarCambios()
            } else {
                enviarPedido()
            }
        }
    }

    /** Hoja para escribir la nota: el campo queda siempre visible sobre el teclado. */
    private fun abrirNotas() {
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_notas, null)
        val et = view.findViewById<android.widget.EditText>(R.id.et_notas)
        et.setText(notas)
        et.setSelection(et.text.length)

        fun guardar() {
            notas = et.text.toString().trim()
            pintarNotas()
        }
        view.findViewById<View>(R.id.btn_notas_listo).setOnClickListener { guardar(); sheet.dismiss() }
        // Cerrar deslizando o tocando fuera también guarda (no se pierde lo escrito)
        sheet.setOnDismissListener { guardar() }

        sheet.setContentView(view)
        sheet.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true
        sheet.setOnShowListener {
            et.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                ?.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        sheet.show()
    }

    /** Muestra la nota en la fila del resumen (o el texto de ayuda si está vacía). */
    private fun pintarNotas() {
        val hay = notas.isNotBlank()
        binding.tvNotas.text = if (hay) notas else "Instrucciones de entrega (opcional)"
        binding.tvNotas.setTextColor(ContextCompat.getColor(this, if (hay) R.color.umk_ink else R.color.umk_ink_muted))
        binding.tvNotasAccion.text = if (hay) "Editar" else "Agregar"
        binding.rowNotas.contentDescription = if (hay) "Notas del pedido: $notas. Editar" else "Agregar notas del pedido"
    }

    private fun enviarPedido() {
        val deslizar = binding.btnConfirm
        deslizar.cargando = true
        deslizar.texto = "Enviando…"
        binding.btnEdit.isEnabled = false
        binding.btnBack.isEnabled = false

        // Se toman antes de enviar: al confirmar, el carrito se vacía
        val codigo = binding.tvOrderCode.text.toString()
        val cliente = CartManager.currentCliente?.nombre.orEmpty()
        val articulos = CartManager.itemCount
        val total = CartManager.total

        CartManager.submitOrder(
            codigo = codigo,
            observaciones = notas,
            onServerSuccess = {
                runOnUiThread {
                    deslizar.cargando = false
                    mostrarPedidoEnviado(codigo, cliente, articulos, total)
                }
            },
            onServerError = { error ->
                // El pedido ya quedó guardado en el teléfono (pendiente); antes se mostraba "éxito" igual
                runOnUiThread {
                    deslizar.cargando = false
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Pedido guardado sin enviar")
                        .setMessage("No se pudo enviar al servidor ($error).\n\nEl pedido quedó guardado en el teléfono como pendiente; puedes verlo en Órdenes.")
                        .setCancelable(false)
                        .setPositiveButton("Ir al inicio") { _, _ -> irAlInicio() }
                        .show()
                }
            }
        )
    }

    /** Reemplaza el pedido en el servidor; solo se aplica si SAC aún no lo toma. */
    private fun guardarCambios() {
        val deslizar = binding.btnConfirm
        val codigo = CartManager.edicion?.codigo.orEmpty()
        deslizar.cargando = true
        deslizar.texto = "Guardando…"
        binding.btnEdit.isEnabled = false
        binding.btnBack.isEnabled = false

        CartManager.guardarEdicion(notas) { resultado ->
            if (isFinishing || isDestroyed) return@guardarEdicion
            deslizar.cargando = false
            when (resultado) {
                ResultadoEdicion.Actualizado -> MaterialAlertDialogBuilder(this)
                    .setTitle("Pedido actualizado")
                    .setMessage("El pedido $codigo se actualizó. Atención al Cliente verá los cambios.")
                    .setCancelable(false)
                    .setPositiveButton("Ver órdenes") { _, _ -> irAOrdenes() }
                    .show()
                is ResultadoEdicion.Rechazado -> MaterialAlertDialogBuilder(this)
                    .setTitle("No se aplicaron los cambios")
                    .setMessage(resultado.mensaje)
                    .setCancelable(false)
                    .setPositiveButton("Entendido") { _, _ ->
                        CartManager.terminarEdicion()
                        irAOrdenes()
                    }
                    .show()
                is ResultadoEdicion.SinConexion -> {
                    // Los cambios siguen en el carrito: se puede reintentar cuando haya señal
                    deslizar.reiniciar()
                    deslizar.texto = "Guardar cambios"
                    binding.btnEdit.isEnabled = true
                    binding.btnBack.isEnabled = true
                    MaterialAlertDialogBuilder(this)
                        .setTitle("No se pudo guardar")
                        .setMessage("${resultado.mensaje}\n\nTus cambios siguen aquí; vuelve a intentarlo cuando tengas señal.")
                        .setPositiveButton("Reintentar") { _, _ -> guardarCambios() }
                        .setNegativeButton("Más tarde", null)
                        .show()
                }
            }
        }
    }

    private fun irAOrdenes() {
        // CLEAR_TOP recrea Órdenes (vuelve a consultar el servidor) y cierra carrito/resumen
        startActivity(Intent(this, OrdenesClienteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        finish()
    }

    private fun irAlInicio() {
        val intent = Intent(this, DashboardActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        startActivity(intent)
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        finish()
    }

    private fun showProgressDialog() {
        progressDialog = Dialog(this)
        progressDialog?.requestWindowFeature(Window.FEATURE_NO_TITLE)
        progressDialog?.setContentView(R.layout.dialog_progress)
        progressDialog?.setCancelable(false)
        progressDialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val lp = WindowManager.LayoutParams()
        lp.copyFrom(progressDialog?.window?.attributes)
        lp.width = WindowManager.LayoutParams.WRAP_CONTENT
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT
        progressDialog?.show()
        progressDialog?.window?.attributes = lp
    }

    private fun dismissProgressDialog() {
        progressDialog?.dismiss()
        progressDialog = null
    }

    /**
     * Confirmación de envío: ícono de éxito, a quién se envió y un resumen (pedido, cliente,
     * artículos, total). Una sola acción, "Listo", que vuelve al inicio. Vibra y TalkBack lo anuncia.
     */
    private fun mostrarPedidoEnviado(codigo: String, cliente: String, articulos: Int, total: Double) {
        if (isFinishing || isDestroyed) return
        val vista = layoutInflater.inflate(R.layout.dialog_pedido_enviado, null)
        val fmt = java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols(java.util.Locale.US))
        vista.findViewById<android.widget.TextView>(R.id.tvMensajeEnviado).text =
            "Atención al Cliente ya lo recibió. Puedes darle seguimiento en Órdenes."
        vista.findViewById<android.widget.TextView>(R.id.tvCodigoEnviado).text = codigo
        vista.findViewById<android.widget.TextView>(R.id.tvClienteEnviado).text = cliente.ifBlank { "—" }
        vista.findViewById<android.widget.TextView>(R.id.tvArticulosEnviado).text = articulos.toString()
        vista.findViewById<android.widget.TextView>(R.id.tvTotalEnviado).text = "C$ ${fmt.format(total)}"

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(vista)
        dialog.setCancelable(false)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        vista.findViewById<View>(R.id.btnListoEnviado).setOnClickListener {
            dialog.dismiss()
            irAlInicio()
        }
        dialog.show()

        // El check entra con un pequeño rebote; sin animaciones aparece directo
        val icono = vista.findViewById<View>(R.id.ivExito)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            icono.scaleX = 0.6f; icono.scaleY = 0.6f; icono.alpha = 0f
            icono.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(320)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).start()
        }
        vista.performHapticFeedback(
            if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM
            else android.view.HapticFeedbackConstants.LONG_PRESS
        )
        vista.announceForAccessibility("Pedido $codigo enviado")
    }

    private fun updateTotals() {
        val pct = (CartManager.ivaPorcentaje * 100).toInt()
        binding.tvIvaLabel.text = "IVA (${pct}%)"
        binding.tvSubtotal.text = "C$ ${fmt.format(CartManager.subtotal)}"
        binding.tvIva.text = "C$ ${fmt.format(CartManager.iva)}"
        binding.tvDiscount.text = "C$ 0.00"
        binding.tvTotal.text = "C$ ${fmt.format(CartManager.total)}"
    }
}
