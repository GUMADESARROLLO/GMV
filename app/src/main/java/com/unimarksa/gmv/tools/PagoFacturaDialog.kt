package com.unimarksa.gmv.tools

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.unimarksa.gmv.R

class PagoFacturaDialog : BottomSheetDialogFragment() {

    private var values = mutableMapOf(
        FIELD_NC to "0.00",
        FIELD_RETENCION to "0.00",
        FIELD_DESCUENTO to "0.00",
        FIELD_RECIBIDO to "0.00"
    )
    private var selectedField = FIELD_NC
    private var selectedAction = "abono"
    private var saldo: Double = 0.0
    private var listener: ((action: String, values: Map<String, String>) -> Unit)? = null

    private var pctContado: Double = 0.0
    private var pctCancelacion: Double = 0.0

    fun setSaldo(s: Double) { saldo = s }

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

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            (dialog as? BottomSheetDialog)?.behavior?.state = BottomSheetBehavior.STATE_EXPANDED
        }

        val tvSaldo = view.findViewById<TextView>(R.id.tv_saldo_dialog)
        tvSaldo.text = "C$ ${"%,.2f".format(saldo)}"

        val fieldViews = mapOf(
            FIELD_NC to FieldViews(
                view.findViewById(R.id.lyt_field_nc),
                view.findViewById(R.id.tv_field_nc)
            ),
            FIELD_RETENCION to FieldViews(
                view.findViewById(R.id.lyt_field_retencion),
                view.findViewById(R.id.tv_field_retencion)
            ),
            FIELD_DESCUENTO to FieldViews(
                view.findViewById(R.id.lyt_field_descuento),
                view.findViewById(R.id.tv_field_descuento)
            ),
            FIELD_RECIBIDO to FieldViews(
                view.findViewById(R.id.lyt_field_recibido),
                view.findViewById(R.id.tv_field_recibido)
            )
        )

        fun highlightField(field: String) {
            selectedField = field
            fieldViews.forEach { (key, fv) ->
                fv.container.setBackgroundResource(
                    if (key == field) R.drawable.bg_campo_monto_activo else R.drawable.bg_campo_monto
                )
            }
        }

        highlightField(FIELD_NC)

        // El descuento lo fija el % del cliente según el tipo de pago: no se edita a mano.
        fieldViews.forEach { (key, fv) ->
            if (key == FIELD_DESCUENTO) {
                fv.container.isClickable = false
                fv.container.isFocusable = false
                fv.container.setBackgroundResource(R.drawable.bg_campo_monto)
                fv.container.contentDescription = "Descuento calculado automáticamente"
            } else {
                fv.container.setOnClickListener { highlightField(key) }
            }
        }

        fun updateDisplay() {
            fieldViews.forEach { (key, fv) ->
                fv.tvValue.text = values[key] ?: "0.00"
            }
        }

        fun dos(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun valor(key: String) = (values[key] ?: "0.00").replace(",", "").toDoubleOrNull() ?: 0.0

        // En Contado/Cancelación el recibido es lo que falta del saldo: total − NC − retención − descuento.
        fun recalcularRecibido() {
            if (selectedAction == "abono") return
            val resto = saldo - valor(FIELD_NC) - valor(FIELD_RETENCION) - valor(FIELD_DESCUENTO)
            values[FIELD_RECIBIDO] = dos(maxOf(0.0, resto))
        }

        val tvEtiquetaDescuento = view.findViewById<TextView>(R.id.tv_etiqueta_descuento)
        fun pintarEtiquetaDescuento(pct: Double, bloqueadoPorVencida: Boolean) {
            // Vencida sin excepción: se muestra "Descuento 0%" (el 0% en negrita, igual que un % normal)
            if (pct <= 0 && !bloqueadoPorVencida) { tvEtiquetaDescuento.text = "Descuento"; return }
            val pctTexto = "${"%.2f".format(java.util.Locale.US, pct).trimEnd('0').trimEnd('.').ifEmpty { "0" }}%"
            tvEtiquetaDescuento.text = android.text.SpannableString("Descuento $pctTexto").apply {
                setSpan(
                    android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    length - pctTexto.length, length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        val digits = mapOf(
            R.id.btn_0 to "0", R.id.btn_1 to "1", R.id.btn_2 to "2", R.id.btn_3 to "3",
            R.id.btn_4 to "4", R.id.btn_5 to "5", R.id.btn_6 to "6", R.id.btn_7 to "7",
            R.id.btn_8 to "8", R.id.btn_9 to "9", R.id.btn_dot to "."
        )

        for ((id, digit) in digits) {
            view.findViewById<Button>(id).setOnClickListener {
                val current = values[selectedField] ?: "0.00"
                val candidate = if (current == "0.00") digit else current + digit
                if (candidate.length <= 14 && candidate.toDoubleOrNull() != null) {
                    values[selectedField] = candidate
                    if (selectedField != FIELD_RECIBIDO) recalcularRecibido()
                    updateDisplay()
                }
            }
        }

        view.findViewById<Button>(R.id.btn_delete).setOnClickListener {
            val current = values[selectedField] ?: "0.00"
            values[selectedField] = if (current.length <= 1) "0.00"
            else current.dropLast(1).ifEmpty { "0" }
            if (selectedField != FIELD_RECIBIDO) recalcularRecibido()
            updateDisplay()
        }

        val btnAbono = view.findViewById<MaterialButton>(R.id.btn_abono)
        val btnCancelacion = view.findViewById<MaterialButton>(R.id.btn_cancelacion)
        val btnContado = view.findViewById<MaterialButton>(R.id.btn_contado)

        val primaryColor = ContextCompat.getColor(requireContext(), R.color.umk_royal)
        val onPrimaryColor = ContextCompat.getColor(requireContext(), R.color.umk_paper)
        val strokeColor = ContextCompat.getColor(requireContext(), R.color.umk_line)
        val inkColor = ContextCompat.getColor(requireContext(), R.color.umk_ink)
        val transparent = ContextCompat.getColor(requireContext(), R.color.umk_paper)

        fun styleAsSelected(btn: MaterialButton) {
            btn.backgroundTintList = ColorStateList.valueOf(primaryColor)
            btn.setTextColor(onPrimaryColor)
            btn.strokeColor = ColorStateList.valueOf(primaryColor)
            btn.strokeWidth = 0
        }

        fun styleAsUnselected(btn: MaterialButton) {
            btn.backgroundTintList = ColorStateList.valueOf(transparent)
            btn.setTextColor(inkColor)
            btn.strokeColor = ColorStateList.valueOf(strokeColor)
            btn.strokeWidth = (1 * resources.displayMetrics.density).toInt()
        }

        fun selectAction(action: String) {
            selectedAction = action
            styleAsUnselected(btnAbono)
            styleAsUnselected(btnCancelacion)
            styleAsUnselected(btnContado)
            // El descuento es el % del cliente sobre el total de la factura; Abono no lleva descuento.
            val pctCliente = when (action) {
                "contado" -> pctContado
                "cancelacion" -> pctCancelacion
                else -> 0.0
            }
            val permitido = !vencida || (action == "cancelacion" && excepcionCancelacion)
            val pct = if (permitido) pctCliente else 0.0
            when (action) {
                "abono" -> styleAsSelected(btnAbono)
                "cancelacion" -> styleAsSelected(btnCancelacion)
                "contado" -> styleAsSelected(btnContado)
            }
            values[FIELD_DESCUENTO] = dos(Math.round(saldo * pct) / 100.0)
            if (action == "abono") values[FIELD_RECIBIDO] = "0.00" else recalcularRecibido()
            pintarEtiquetaDescuento(pct, bloqueadoPorVencida = pctCliente > 0 && !permitido)
            updateDisplay()
        }

        selectAction("abono")

        btnAbono.setOnClickListener { selectAction("abono") }
        btnCancelacion.setOnClickListener { selectAction("cancelacion") }
        btnContado.setOnClickListener { selectAction("contado") }

        fun parseValue(key: String): Double {
            return (values[key] ?: "0.00").replace(",", "").toDoubleOrNull() ?: 0.0
        }

        view.findViewById<MaterialButton>(R.id.btn_confirmar_accion).setOnClickListener {
            val nc = parseValue(FIELD_NC)
            val ret = parseValue(FIELD_RETENCION)
            val desc = parseValue(FIELD_DESCUENTO)
            val rec = parseValue(FIELD_RECIBIDO)
            val total = nc + ret + desc + rec
            if (total > saldo + 0.005) { // tolerancia de redondeo de centavos
                val errorMsg = "La suma de valores (C$ ${"%,.2f".format(total)}) excede el saldo de la factura (C$ ${"%,.2f".format(saldo)})"
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Error")
                    .setMessage(errorMsg)
                    .setPositiveButton("OK", null)
                    .show()
                return@setOnClickListener
            }
            listener?.invoke(selectedAction, values.toMap())
            dismiss()
        }
    }

    private fun resetValues() {
        values[FIELD_NC] = "0.00"
        values[FIELD_RETENCION] = "0.00"
        values[FIELD_DESCUENTO] = "0.00"
        values[FIELD_RECIBIDO] = "0.00"
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        resetValues()
        super.onDismiss(dialog)
    }

    fun setOnActionListener(l: (action: String, values: Map<String, String>) -> Unit) {
        listener = l
    }

    private data class FieldViews(val container: View, val tvValue: TextView)

    companion object {
        const val FIELD_NC = "nc"
        const val FIELD_RETENCION = "retencion"
        const val FIELD_DESCUENTO = "descuento"
        const val FIELD_RECIBIDO = "recibido"
    }
}
