package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.SolicitudItem
import com.unimarksa.gmv.tools.FechasRango
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.Locale

/**
 * Solicitudes agrupadas por día: cada día es un encabezado en oración ("Hoy", "Lun 22 nov")
 * con la cantidad de solicitudes, seguido de UNA tarjeta con sus solicitudes separadas por
 * línea 1dp (lista agrupada, no una tarjeta por solicitud). Días más recientes primero.
 */
class SolicitudesAdapter(
    items: List<SolicitudItem>,
    private val onClick: (SolicitudItem) -> Unit = {}
) : RecyclerView.Adapter<SolicitudesAdapter.DiaVH>() {

    private data class Dia(val fecha: Date?, val solicitudes: List<SolicitudItem>)

    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val dias: List<Dia> = FechasRango.agruparPorDia(items) { it.fecha }.map { Dia(it.first, it.second) }

    class DiaVH(view: View) : RecyclerView.ViewHolder(view) {
        val titulo: TextView = view.findViewById(R.id.tvDiaTitulo)
        val conteo: TextView = view.findViewById(R.id.tvDiaConteo)
        val filas: LinearLayout = view.findViewById(R.id.lytDiaFilas)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DiaVH =
        DiaVH(LayoutInflater.from(parent.context).inflate(R.layout.item_solicitud_dia, parent, false))

    override fun onBindViewHolder(holder: DiaVH, position: Int) {
        val dia = dias[position]
        val titulo = enOracion(FechasRango.tituloDia(dia.fecha))
        holder.titulo.text = titulo
        holder.conteo.text = conteoSolicitudes(dia.solicitudes.size)
        holder.titulo.contentDescription = "$titulo, ${holder.conteo.text}"

        val inflater = LayoutInflater.from(holder.itemView.context)
        holder.filas.removeAllViews()
        dia.solicitudes.forEachIndexed { i, item ->
            if (i > 0) holder.filas.addView(separador(holder.filas))
            val fila = inflater.inflate(R.layout.item_solicitud, holder.filas, false)
            bindSolicitud(fila, item)
            holder.filas.addView(fila)
        }
    }

    /** Línea 1dp umk_line con sangría a la izquierda, como en las listas agrupadas de iOS. */
    private fun separador(padre: ViewGroup): View = View(padre.context).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
            marginStart = (16 * resources.displayMetrics.density).toInt()
        }
        setBackgroundColor(ContextCompat.getColor(context, R.color.umk_line))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /**
     * Lo importante primero: cliente y estado arriba; luego el límite pedido (monto) a la derecha
     * con código · n.º · hora a la izquierda; abajo el límite actual y cuánto sube.
     * La justificación (motivo) se ve al abrir la solicitud, no en la lista.
     */
    private fun bindSolicitud(fila: View, item: SolicitudItem) {
        val ctx = fila.context
        val nuevo = monto(item.monto)
        val actual = monto(item.limiteActual)
        val cliente = item.cliente.ifEmpty { "Cliente sin nombre" }
        val hora = horaDe(item.fecha)

        fila.findViewById<TextView>(R.id.tvSolicitudCliente).text = cliente

        val (estadoTexto, fondo, color) = when (estadoDe(item.estado)) {
            Estado.APROBADA -> Triple("Aprobada", R.color.status_active_bg, R.color.status_active_text)
            Estado.RECHAZADA -> Triple("Rechazada", R.color.status_cancel_bg, R.color.status_cancel_text)
            Estado.PENDIENTE -> Triple("Pendiente", R.color.status_pending_bg, R.color.status_pending_text)
        }
        fila.findViewById<TextView>(R.id.tvSolicitudEstado).apply {
            text = estadoTexto
            backgroundTintList = ContextCompat.getColorStateList(ctx, fondo)
            setTextColor(ContextCompat.getColor(ctx, color))
        }

        fila.findViewById<TextView>(R.id.tvSolicitudDetalle).text = listOfNotNull(
            item.codCliente.takeIf { it.isNotBlank() }?.let { "Cód. $it" },
            item.id.takeIf { it.isNotBlank() }?.let { "#$it" },
            hora
        ).joinToString(" · ")

        val montoTexto = "C$ ${fmt.format(nuevo)}"
        fila.findViewById<TextView>(R.id.tvSolicitudMonto).text = montoTexto

        // Fila del límite actual → cuánto sube (solo si hay límite actual que comparar)
        val exceso = nuevo - actual
        val conLimite = actual > 0
        fila.findViewById<View>(R.id.lytSolicitudLimite).visibility = if (conLimite) View.VISIBLE else View.GONE
        fila.findViewById<TextView>(R.id.tvSolicitudLimiteActual).text = "Límite actual C$ ${fmt.format(actual)}"
        fila.findViewById<TextView>(R.id.tvSolicitudAumento).apply {
            visibility = if (exceso > 0) View.VISIBLE else View.GONE
            text = "+C$ ${fmt.format(exceso)}"
        }

        val fecha = FechasRango.diaDe(item.fecha)?.let { FechasRango.FECHA_CORTA.format(it) } ?: item.fecha.trim()
        fila.contentDescription = buildList {
            add(cliente)
            add(estadoTexto)
            add("pide límite de $montoTexto")
            if (conLimite) add("límite actual C$ ${fmt.format(actual)}")
            if (conLimite && exceso > 0) add("aumento de C$ ${fmt.format(exceso)}")
            listOfNotNull(fecha.takeIf { it.isNotBlank() }, hora).joinToString(" ")
                .takeIf { it.isNotBlank() }?.let { add("fecha $it") }
            item.id.takeIf { it.isNotBlank() }?.let { add("solicitud número $it") }
        }.joinToString(", ")
        fila.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = dias.size

    enum class Estado { APROBADA, PENDIENTE, RECHAZADA }

    companion object {
        private val HORA = Regex("""\s(\d{1,2}):(\d{2})""")
        private val ES = Locale("es")

        /** Misma clasificación en la lista y en la línea de resumen de la Activity. */
        fun estadoDe(raw: String): Estado = when {
            raw.contains("Aprob", ignoreCase = true) -> Estado.APROBADA
            raw.contains("Rechaz", ignoreCase = true) -> Estado.RECHAZADA
            else -> Estado.PENDIENTE
        }

        fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

        fun conteoSolicitudes(n: Int) = "$n solicitud${if (n == 1) "" else "es"}"

        /** "HH:mm" de un texto "yyyy-MM-dd HH:mm:ss"; null si no trae hora. */
        fun horaDe(raw: String): String? =
            HORA.find(raw.trim())?.let { "${it.groupValues[1].padStart(2, '0')}:${it.groupValues[2]}" }

        /** "LUN 22 NOV" → "Lun 22 nov", "ÚLTIMOS 7 DÍAS" → "Últimos 7 días" (sin mayúsculas sostenidas). */
        fun enOracion(texto: String): String =
            texto.lowercase(ES).replaceFirstChar { it.titlecase(ES) }
    }
}
