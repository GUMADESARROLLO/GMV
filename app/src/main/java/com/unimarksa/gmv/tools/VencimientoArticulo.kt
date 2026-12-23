package com.unimarksa.gmv.tools

import androidx.annotation.ColorRes
import com.unimarksa.gmv.R

/**
 * Fecha de vencimiento de un artículo de get_recent. El campo "Vencimiento" (true/false) dice si
 * se puede mostrar; la fecha viene dentro del HTML de product_description ("Fecha de Venc.: 31/12/2027").
 * Los días (Dias_vencimiento) y el texto (Texto_vencimiento) los arma la API; el teléfono solo los muestra.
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

    /** El texto que arma la API; si aún no lo envía, solo la fecha. */
    fun texto(fecha: String, deApi: String): String = when {
        fecha.isEmpty() -> "Sin fecha de vencimiento"
        deApi.isNotEmpty() -> deApi
        else -> "Vence $fecha"
    }

    /** Rojo si ya venció, ámbar si está próximo, gris si no. */
    @ColorRes
    fun color(dias: Int?): Int = when {
        dias == null -> R.color.umk_ink_muted
        dias < 0 -> R.color.umk_danger
        dias <= DIAS_PROXIMO -> R.color.status_pending_text
        else -> R.color.umk_ink_muted
    }
}
