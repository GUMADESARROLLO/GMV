package com.unimarksa.gmv.tools

import androidx.annotation.ColorRes
import com.unimarksa.gmv.R
import java.util.Locale

/**
 * Fecha de vencimiento de un artículo de get_recent. El campo "Vencimiento" (true/false) dice si
 * se puede mostrar; la fecha viene dentro del HTML de product_description ("Fecha de Venc.: 31/12/2027").
 * Los días que faltan los calcula la API (Dias_vencimiento); el teléfono solo los muestra.
 */
object VencimientoArticulo {

    /** Desde cuántos días antes se marca como próximo a vencer. */
    private const val DIAS_PROXIMO = 90
    private val FECHA = Regex("""\b\d{2}/\d{2}/\d{4}\b""")

    /** null = no se muestra; "" = se muestra pero el artículo no tiene fecha; si no, dd/MM/yyyy. */
    fun leer(mostrar: String?, descripcion: String?): String? {
        val activo = mostrar?.trim()?.lowercase() in setOf("true", "1", "s", "si")
        if (!activo) return null
        return FECHA.find(descripcion.orEmpty())?.value.orEmpty()
    }

    /** Para la lista: "Vence en 45 días". Si la API no envía los días, la fecha. */
    fun corto(fecha: String, dias: Int?): String = when {
        dias == null -> "Vence $fecha"
        dias == 0 -> "Vence hoy"
        dias > 0 -> "Vence en ${plural(dias)}"
        else -> "Venció hace ${plural(-dias)}"
    }

    /** Para el detalle: "Vence 05/02/2027 · faltan 44 días". */
    fun completo(fecha: String, dias: Int?): String = when {
        fecha.isEmpty() -> "Sin fecha de vencimiento"
        dias == null -> "Vence $fecha"
        dias == 0 -> "Vence hoy, $fecha"
        dias == 1 -> "Vence $fecha · falta 1 día"
        dias > 1 -> "Vence $fecha · faltan ${plural(dias)}"
        else -> "Venció $fecha · hace ${plural(-dias)}"
    }

    private fun plural(n: Int) = if (n == 1) "1 día" else String.format(Locale.US, "%,d días", n)

    /** Rojo si ya venció, ámbar si está próximo, gris si no. */
    @ColorRes
    fun color(dias: Int?): Int = when {
        dias == null -> R.color.umk_ink_muted
        dias < 0 -> R.color.umk_danger
        dias <= DIAS_PROXIMO -> R.color.status_pending_text
        else -> R.color.umk_ink_muted
    }
}
