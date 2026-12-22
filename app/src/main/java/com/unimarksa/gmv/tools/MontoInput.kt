package com.unimarksa.gmv.tools

import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Campo de monto que se formatea mientras se escribe: 1234567.5 → 1,234,567.5
 * (coma de miles, punto decimal, máximo 2 decimales). La coma se toma siempre como separador
 * de miles: el decimal es el punto.
 */
object MontoInput {

    private const val MAX_ENTEROS = 9
    private val miles = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))

    /** Activa el formato en [campo]; [alCambiar] se llama después de cada cambio ya formateado. */
    fun aplicar(campo: EditText, alCambiar: () -> Unit = {}) {
        campo.addTextChangedListener(object : TextWatcher {
            private var editando = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable?) {
                if (editando || s == null) return
                val original = s.toString()
                val formateado = formatear(original)
                if (formateado != original) {
                    // Conserva el cursor contando los caracteres útiles (dígitos y punto) a su izquierda.
                    val cursor = campo.selectionEnd.coerceIn(0, original.length)
                    val utilesAntes = original.take(cursor).count { it.isDigit() || it == '.' }
                    editando = true
                    s.replace(0, s.length, formateado)
                    editando = false
                    campo.setSelection(posicionTras(formateado, utilesAntes))
                }
                alCambiar()
            }
        })
    }

    /** Valor numérico del campo (0.0 si está vacío). */
    fun valor(campo: EditText): Double =
        campo.text.toString().replace(",", "").trim().toDoubleOrNull() ?: 0.0

    internal fun formatear(texto: String): String {
        val limpio = texto.filter { it.isDigit() || it == '.' }
        if (limpio.isEmpty()) return ""
        val punto = limpio.indexOf('.')
        var enteros = if (punto >= 0) limpio.substring(0, punto) else limpio
        val decimales = if (punto >= 0) limpio.substring(punto + 1).replace(".", "").take(2) else null

        enteros = enteros.trimStart('0').take(MAX_ENTEROS)
        val parteEntera = if (enteros.isEmpty()) "0" else miles.format(enteros.toLong())
        return if (decimales != null) "$parteEntera.$decimales" else parteEntera
    }

    private fun posicionTras(texto: String, utiles: Int): Int {
        if (utiles <= 0) return 0
        var vistos = 0
        texto.forEachIndexed { i, c ->
            if (c.isDigit() || c == '.') vistos++
            if (vistos == utiles) return i + 1
        }
        return texto.length
    }
}
