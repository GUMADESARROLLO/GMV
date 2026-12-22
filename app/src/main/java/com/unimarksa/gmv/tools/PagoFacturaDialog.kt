package com.unimarksa.gmv.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.radiobutton.MaterialRadioButton
import com.unimarksa.gmv.R
import java.util.Locale

/**
 * Registrar el pago de una factura. El vendedor elige una opción:
 *  - Cancelación: saldo − N/C − retención − % de cancelación del cliente.
 *  - Contado: saldo − N/C − retención − % de contado del cliente.
 *  - Otro monto (abono): lo escribe el vendedor, sin descuento.
 * Todo en córdobas. Devuelve la acción ("cancelacion" | "contado" | "abono") y los valores
 * FIELD_* con dos decimales, igual que antes.
 */
class PagoFacturaDialog : BottomSheetDialogFragment() {

    private var saldo: Double = 0.0
    private var numeroFactura = ""
    private var vencimiento = ""
    private var listener: ((action: String, values: Map<String, String>) -> Unit)? = null

    private var pctContado: Double = 0.0
    private var pctCancelacion: Double = 0.0

    fun setSaldo(s: Double) { saldo = s }

    fun setFactura(numero: String, vence: String) {
        numeroFactura = numero
        vencimiento = vence
    }

    /** % que el cliente tiene de descuento (desc_contado / desc_cancelacion del listado de clientes). */
    fun setDescuentos(contado: Double, cancelacion: Double) {
        pctContado = contado
        pctCancelacion = cancelacion
    }

    /**
     * Regla de negocio: una factura vencida no aplica a ningún descuento, salvo que la factura
     * traiga DESC_EXCEPCION = true: entonces sí aplica el descuento por cancelación.
     */
    private var vencida = false
    private var excepcionCancelacion = false

    fun setVencida(v: Boolean) { vencida = v }
    fun setExcepcionCancelacion(e: Boolean) { excepcionCancelacion = e }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.dialog_pago_factura, container, false)
    }

    override fun onStart() {
        super.onStart()
        // El teclado del sistema no debe tapar el monto ni el botón.
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            (dialog as? BottomSheetDialog)?.behavior?.apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }

        val ctx = requireContext()
        val colorPeligro = ContextCompat.getColor(ctx, R.color.umk_danger)

        fun moneda(v: Double) = String.format(Locale.US, "C$ %,.2f", v)
        fun dos(v: Double) = String.format(Locale.US, "%.2f", v)
        fun numero(et: EditText) = MontoInput.valor(et)
        fun pctTexto(p: Double) =
            "${String.format(Locale.US, "%.2f", p).trimEnd('0').trimEnd('.').ifEmpty { "0" }}%"

        // Encabezado
        val venceTxt = vencimiento.replace("-", "/")
        view.findViewById<TextView>(R.id.tv_info_factura).apply {
            text = buildString {
                append("Factura ").append(numeroFactura)
                if (venceTxt.isNotBlank()) append(if (vencida) " · Vencida el " else " · Vence el ").append(venceTxt)
            }
            if (vencida) setTextColor(colorPeligro)
        }
        view.findViewById<TextView>(R.id.tv_saldo_dialog).text = moneda(saldo)
        val tvNeto = view.findViewById<TextView>(R.id.tv_neto_recibido)

        val optCancelacion = view.findViewById<View>(R.id.opt_cancelacion)
        val optContado = view.findViewById<View>(R.id.opt_contado)
        val optAbono = view.findViewById<View>(R.id.opt_abono)
        val rbCancelacion = view.findViewById<MaterialRadioButton>(R.id.rb_cancelacion)
        val rbContado = view.findViewById<MaterialRadioButton>(R.id.rb_contado)
        val rbAbono = view.findViewById<MaterialRadioButton>(R.id.rb_abono)
        val tvMontoCancelacion = view.findViewById<TextView>(R.id.tv_monto_cancelacion)
        val tvMontoContado = view.findViewById<TextView>(R.id.tv_monto_contado)
        val lytMontoAbono = view.findViewById<View>(R.id.lyt_monto_abono)
        val etAbono = view.findViewById<EditText>(R.id.et_monto_abono)
        val etNc = view.findViewById<EditText>(R.id.et_nc)
        val etRetencion = view.findViewById<EditText>(R.id.et_retencion)
        val etDescuento = view.findViewById<EditText>(R.id.et_descuento)
        val tvPctDescuento = view.findViewById<TextView>(R.id.tv_pct_descuento)
        val lytDescuento = view.findViewById<View>(R.id.lyt_descuento)
        val tvError = view.findViewById<TextView>(R.id.tv_error_pago)
        val btnConfirmar = view.findViewById<MaterialButton>(R.id.btn_confirmar_accion)

        var accion: String? = null

        /** % que realmente aplica: una vencida no lleva descuento, salvo cancelación con excepción. */
        fun pctAplicado(action: String): Double {
            val pctCliente = when (action) {
                "contado" -> pctContado
                "cancelacion" -> pctCancelacion
                else -> 0.0
            }
            val permitido = !vencida || (action == "cancelacion" && excepcionCancelacion)
            return if (permitido) pctCliente else 0.0
        }

        // Descuento calculado: el % del cliente sobre el saldo. Es el tope de lo que se puede poner.
        fun descuentoCalculado(action: String) = Math.round(saldo * pctAplicado(action)) / 100.0

        // La opción elegida usa lo que diga el campo Descuento (el vendedor puede bajarlo, p. ej. a 0);
        // la otra tarjeta muestra el monto con el descuento calculado.
        fun descuento(action: String) =
            if (action == accion) numero(etDescuento) else descuentoCalculado(action)

        fun ajustes() = numero(etNc) + numero(etRetencion)
        fun recibidoCon(action: String) = maxOf(0.0, saldo - ajustes() - descuento(action))

        /** Carga el descuento calculado de la opción; solo se edita si hay descuento que aplicar. */
        fun prepararDescuento(action: String) {
            val calculado = descuentoCalculado(action)
            etDescuento.setText(if (calculado > 0) dos(calculado) else "")
            val editable = calculado > 0
            etDescuento.isEnabled = editable
            lytDescuento.alpha = if (editable) 1f else 0.5f
        }

        /** Mensaje de error de la opción elegida, o null si se puede agregar. */
        fun validar(): String? = when (accion) {
            null -> null
            "abono" -> {
                val abono = numero(etAbono)
                val maximo = maxOf(0.0, saldo - ajustes())
                when {
                    etAbono.text.isNullOrBlank() -> null
                    abono <= 0.0 -> "El abono debe ser mayor que cero."
                    abono > maximo + 0.005 -> "El abono no puede ser mayor que ${moneda(maximo)}."
                    else -> null
                }
            }
            else -> {
                val tope = descuentoCalculado(accion!!)
                when {
                    numero(etDescuento) > tope + 0.005 ->
                        "El descuento no puede pasar de ${moneda(tope)}."
                    ajustes() + descuento(accion!!) > saldo + 0.005 ->
                        "La N/C, la retención y el descuento exceden el saldo de la factura."
                    else -> null
                }
            }
        }

        /** "Desc. 2%" con el % en negrita: el que realmente se aplica según el monto del campo. */
        fun pintarPctDescuento() {
            val aplicado = if (accion == "cancelacion" || accion == "contado") numero(etDescuento) else 0.0
            val pct = if (saldo > 0) aplicado / saldo * 100 else 0.0
            val pctStr = pctTexto(pct)
            tvPctDescuento.text = android.text.SpannableString("Desc. $pctStr").apply {
                setSpan(
                    android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    length - pctStr.length, length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        /** Neto recibido: lo que entra en efectivo/cheque con la opción elegida. */
        fun pintarNeto() {
            tvNeto.text = moneda(
                when (val action = accion) {
                    null -> 0.0
                    "abono" -> numero(etAbono)
                    else -> recibidoCon(action)
                }
            )
        }

        fun refrescar() {
            pintarPctDescuento()
            pintarNeto()
            tvMontoCancelacion.text = moneda(recibidoCon("cancelacion"))
            tvMontoContado.text = moneda(recibidoCon("contado"))

            val error = validar()
            tvError.text = error
            tvError.visibility = if (error != null) View.VISIBLE else View.GONE
        }

        fun seleccionar(action: String) {
            accion = action
            prepararDescuento(action)
            optCancelacion.isSelected = action == "cancelacion"
            optContado.isSelected = action == "contado"
            optAbono.isSelected = action == "abono"
            rbCancelacion.isChecked = action == "cancelacion"
            rbContado.isChecked = action == "contado"
            rbAbono.isChecked = action == "abono"
            lytMontoAbono.setBackgroundResource(
                if (action == "abono") R.drawable.bg_campo_monto_activo else R.drawable.bg_campo_monto
            )
            refrescar()
        }

        optCancelacion.setOnClickListener { etAbono.clearFocus(); seleccionar("cancelacion") }
        optContado.setOnClickListener { etAbono.clearFocus(); seleccionar("contado") }
        optAbono.setOnClickListener {
            seleccionar("abono")
            etAbono.requestFocus()
            mostrarTeclado(etAbono)
        }
        etAbono.setOnFocusChangeListener { _, conFoco -> if (conFoco && accion != "abono") seleccionar("abono") }

        // Formato 1,000.00 mientras se escribe; cada cambio recalcula las tarjetas.
        MontoInput.aplicar(etAbono) { refrescar() }
        MontoInput.aplicar(etNc) { refrescar() }
        MontoInput.aplicar(etRetencion) { refrescar() }
        MontoInput.aplicar(etDescuento) { refrescar() }

        btnConfirmar.setOnClickListener {
            // El botón siempre está azul y activo; si falta algo, se dice qué.
            val falta = when {
                accion == null -> "Elige Cancelación, Contado u Otro monto."
                accion == "abono" && numero(etAbono) <= 0.0 -> "Escribe el monto del abono."
                else -> validar()
            }
            if (falta != null) {
                tvError.text = falta
                tvError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            val action = accion ?: return@setOnClickListener
            val recibido = if (action == "abono") numero(etAbono) else recibidoCon(action)
            val valores = mapOf(
                FIELD_NC to dos(numero(etNc)),
                FIELD_RETENCION to dos(numero(etRetencion)),
                FIELD_DESCUENTO to dos(if (action == "abono") 0.0 else descuento(action)),
                FIELD_RECIBIDO to dos(recibido)
            )
            listener?.invoke(action, valores)
            dismiss()
        }

        refrescar()
    }

    private fun mostrarTeclado(campo: EditText) {
        campo.post {
            val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(campo, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun setOnActionListener(l: (action: String, values: Map<String, String>) -> Unit) {
        listener = l
    }

    companion object {
        const val FIELD_NC = "nc"
        const val FIELD_RETENCION = "retencion"
        const val FIELD_DESCUENTO = "descuento"
        const val FIELD_RECIBIDO = "recibido"
    }
}
