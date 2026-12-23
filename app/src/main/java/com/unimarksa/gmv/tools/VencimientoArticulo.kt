package com.unimarksa.gmv.tools

import androidx.annotation.ColorRes
import com.unimarksa.gmv.R

/**
 * Fecha de vencimiento de un artículo de get_recent. El campo "Vencimiento" (true/false) dice si
 * se puede mostrar; la fecha viene dentro del HTML de product_description ("Fecha de Venc.: 31/12/2027").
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

    fun texto(fecha: String): String = when {
        fecha.isEmpty() -> "Sin fecha de vencimiento"
        FechasRango.estaVencida(fecha) -> "Venció $fecha"
        else -> "Vence $fecha"
    }

    /** Días que faltan si está próximo a vencer ("hoy", "en 45 días"); null si no aplica. */
    fun faltan(fecha: String): String? {
        val dias = FechasRango.diaDe(fecha)?.let { FechasRango.diasDesdeHoy(it) } ?: return null
        return when (dias) {
            0 -> "hoy"
            1 -> "mañana"
            in 2..DIAS_PROXIMO -> "en $dias días"
            else -> null
        }
    }

    /** Rojo si ya venció, ámbar si está próximo, gris si no. */
    @ColorRes
    fun color(fecha: String): Int = when {
        FechasRango.estaVencida(fecha) -> R.color.umk_danger
        faltan(fecha) != null -> R.color.status_pending_text
        else -> R.color.umk_ink_muted
    }
}
