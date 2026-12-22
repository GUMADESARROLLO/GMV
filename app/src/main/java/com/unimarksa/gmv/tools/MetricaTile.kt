package com.unimarksa.gmv.tools

import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.unimarksa.gmv.R

/**
 * Llena el resumen de crédito en lista agrupada (`include_resumen_credito`) que comparten
 * la solicitud de aumento y su confirmación.
 * Color con significado: solo el aumento válido va en verde; el resto en tinta.
 */
object MetricaTile {

    private fun fila(fila: View, titulo: String, valor: String, sub: String? = null) {
        fila.contentDescription = listOfNotNull("$titulo: $valor", sub).joinToString(". ")
    }

    /** Filas Límite actual / Saldo / Disponible. */
    fun llenarCredito(raiz: View, limite: Double, saldo: Double, disponible: Double, fmt: (Double) -> String) {
        val base = if (limite > 0) limite else 1.0
        val pctSaldo = ((saldo / base) * 100).toInt().coerceIn(0, 999)
        raiz.findViewById<TextView>(R.id.tvResLimite).text = fmt(limite)
        raiz.findViewById<TextView>(R.id.tvResSaldo).text = fmt(saldo)
        raiz.findViewById<TextView>(R.id.tvResSaldoSub).text = "$pctSaldo% del límite"
        raiz.findViewById<TextView>(R.id.tvResDisponible).text = fmt(disponible)
        fila(raiz.findViewById(R.id.rowResLimite), "Límite actual", fmt(limite))
        fila(raiz.findViewById(R.id.rowResSaldo), "Saldo", fmt(saldo), "$pctSaldo% del límite")
        fila(raiz.findViewById(R.id.rowResDisponible), "Disponible", fmt(disponible))
    }

    /** Fila Aumento: diferencia entre el nuevo límite y el actual. */
    fun llenarIncremento(raiz: View, nuevo: Double, limite: Double, fmt: (Double) -> String) {
        val ctx = raiz.context
        val exceso = nuevo - limite
        val valido = nuevo > 0.0 && exceso > 0.0
        val valor = if (valido) "+${fmt(exceso)}" else fmt(0.0)
        val sub = when {
            nuevo <= 0.0 -> "Sin monto"
            !valido -> "Menor o igual al actual"
            limite > 0 -> "+${((exceso / limite) * 100).toInt()}% sobre el actual"
            else -> "Nuevo crédito"
        }
        raiz.findViewById<TextView>(R.id.tvResAumento).apply {
            text = valor
            setTextColor(ContextCompat.getColor(ctx, if (valido) R.color.umk_success else R.color.umk_ink))
        }
        raiz.findViewById<TextView>(R.id.tvResAumentoSub).text = sub
        fila(raiz.findViewById(R.id.rowResAumento), "Aumento", valor, sub)
    }
}
