package com.unimarksa.gmv.tools

import android.graphics.Paint
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R

/**
 * ViewHolder de `item_tarjeta_estado` (Solicitudes, Órdenes, Recibos).
 * Cada adapter traduce su modelo a estos campos; las vistas opcionales se ocultan solas.
 */
class TarjetaEstado(view: View) : RecyclerView.ViewHolder(view) {

    val card: View = view.findViewById(R.id.cardTarjeta)
    private val icono: ImageView = view.findViewById(R.id.ivTarjetaIcono)
    private val titulo: TextView = view.findViewById(R.id.tvTarjetaTitulo)
    private val subtitulo: TextView = view.findViewById(R.id.tvTarjetaSubtitulo)
    private val estado: TextView = view.findViewById(R.id.tvTarjetaEstado)
    private val flujo: View = view.findViewById(R.id.lytTarjetaFlujo)
    private val origenEtiqueta: TextView = view.findViewById(R.id.tvTarjetaOrigenEtiqueta)
    private val origen: TextView = view.findViewById(R.id.tvTarjetaOrigen)
    private val destinoEtiqueta: TextView = view.findViewById(R.id.tvTarjetaDestinoEtiqueta)
    private val destino: TextView = view.findViewById(R.id.tvTarjetaDestino)
    private val pie: TextView = view.findViewById(R.id.tvTarjetaPie)
    private val monto: TextView = view.findViewById(R.id.tvTarjetaMonto)
    val btnAdjuntar: ImageButton = view.findViewById(R.id.btnTarjetaAdjuntar)
    val btnEliminar: ImageButton = view.findViewById(R.id.btnTarjetaEliminar)

    /** Chip de estado: texto + par de colores status_*_bg / status_*_text. */
    data class Chip(val texto: String, @ColorRes val fondo: Int, @ColorRes val color: Int)

    fun llenar(
        @DrawableRes iconoRes: Int,
        titulo: String,
        subtitulo: String,
        chip: Chip?,
        pie: String,
        monto: String,
        @ColorRes colorMonto: Int = R.color.umk_ink,
        montoTachado: Boolean = false,
        conReloj: Boolean = false,
        flujo: Flujo? = null,
        lineasTitulo: Int = 1
    ) {
        val ctx = itemView.context
        icono.setImageResource(iconoRes)
        this.titulo.text = titulo
        this.titulo.maxLines = lineasTitulo
        this.subtitulo.text = subtitulo
        this.subtitulo.visibility = if (subtitulo.isBlank()) View.GONE else View.VISIBLE

        estado.visibility = if (chip == null) View.GONE else View.VISIBLE
        if (chip != null) {
            estado.text = chip.texto
            estado.backgroundTintList = ContextCompat.getColorStateList(ctx, chip.fondo)
            estado.setTextColor(ContextCompat.getColor(ctx, chip.color))
        }

        this.flujo.visibility = if (flujo == null) View.GONE else View.VISIBLE
        if (flujo != null) {
            origenEtiqueta.text = flujo.origenEtiqueta
            origen.text = flujo.origen
            destinoEtiqueta.text = flujo.destinoEtiqueta
            destino.text = flujo.destino
        }

        this.pie.text = pie
        this.pie.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (conReloj) R.drawable.ic_schedule_14 else 0, 0, 0, 0
        )

        this.monto.text = monto
        this.monto.setTextColor(ContextCompat.getColor(ctx, colorMonto))
        this.monto.paintFlags = if (montoTachado) this.monto.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        else this.monto.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()

        card.contentDescription = listOf(titulo, subtitulo, chip?.texto.orEmpty(), monto, pie)
            .filter { it.isNotBlank() }.joinToString(", ")
    }

    /** Fila del medio "origen → destino" (p. ej. límite actual → límite solicitado). */
    data class Flujo(
        val origenEtiqueta: String,
        val origen: String,
        val destinoEtiqueta: String,
        val destino: String
    )

    companion object {
        val PENDIENTE get() = R.color.status_pending_bg to R.color.status_pending_text
        val ACTIVO get() = R.color.status_active_bg to R.color.status_active_text
        val CANCELADO get() = R.color.status_cancel_bg to R.color.status_cancel_text

        fun chip(texto: String, colores: Pair<Int, Int>) = Chip(texto, colores.first, colores.second)
    }
}
