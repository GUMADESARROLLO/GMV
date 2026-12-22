package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.ItemReporteFactura
import com.unimarksa.gmv.tools.FechasRango
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Facturación agrupada por día: un encabezado de sección por fecha (Hoy / Ayer / Lun 22 nov) con
 * la cantidad de facturas y el total del día, seguido de sus facturas en una lista agrupada
 * (una sola tarjeta por día, filas separadas por línea). Días más recientes primero.
 */
class ReporteFacturaAdapter(
    items: List<ItemReporteFactura>,
    private val onClick: (ItemReporteFactura) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Fila {
        data class Dia(val titulo: String, val cantidad: Int, val total: Double) : Fila()
        data class Factura(val item: ItemReporteFactura, val primera: Boolean, val ultima: Boolean) : Fila()
    }

    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val filas: List<Fila> = agrupar(items)

    class FacturaVH(view: View) : RecyclerView.ViewHolder(view) {
        val cardFactura: View = view.findViewById(R.id.cardFactura)
        val divFila: View = view.findViewById(R.id.divFila)
        val tvClientName: TextView = view.findViewById(R.id.tvClientName)
        val tvFacturaNumero: TextView = view.findViewById(R.id.tvFacturaNumero)
        val tvFacturaTotal: TextView = view.findViewById(R.id.tvFacturaTotal)
        val tvEstado: TextView = view.findViewById(R.id.tvEstado)
        val tvVencimiento: TextView = view.findViewById(R.id.tvVencimiento)
    }

    class DiaVH(view: View) : RecyclerView.ViewHolder(view) {
        val titulo: TextView = view.findViewById(R.id.tvDiaTitulo)
        val conteo: TextView = view.findViewById(R.id.tvDiaConteo)
        val total: TextView = view.findViewById(R.id.tvDiaTotal)
    }

    override fun getItemViewType(position: Int) = if (filas[position] is Fila.Dia) TIPO_DIA else TIPO_FACTURA

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TIPO_DIA) DiaVH(inflater.inflate(R.layout.item_reporte_factura_dia, parent, false))
        else FacturaVH(inflater.inflate(R.layout.item_reporte_factura, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val fila = filas[position]) {
            is Fila.Dia -> {
                holder as DiaVH
                holder.titulo.text = fila.titulo
                holder.conteo.text = "${fila.cantidad} factura${if (fila.cantidad == 1) "" else "s"}"
                holder.total.text = "C$ ${fmt.format(fila.total)}"
                holder.itemView.contentDescription =
                    "${fila.titulo}, ${holder.conteo.text}, total C$ ${fmt.format(fila.total)}"
            }
            is Fila.Factura -> bindFactura(holder as FacturaVH, fila)
        }
    }

    private fun bindFactura(holder: FacturaVH, fila: Fila.Factura) {
        val ctx = holder.itemView.context
        val item = fila.item
        val total = monto(item.total)

        // Posición dentro del grupo del día: esquinas arriba/abajo y divisor entre filas
        holder.cardFactura.setBackgroundResource(
            when {
                fila.primera && fila.ultima -> R.drawable.bg_tarjeta_perfil
                fila.primera -> R.drawable.bg_grupo_fila_arriba
                fila.ultima -> R.drawable.bg_grupo_fila_abajo
                else -> R.drawable.bg_grupo_fila_medio
            }
        )
        holder.divFila.visibility = if (fila.primera) View.GONE else View.VISIBLE

        holder.tvClientName.text = item.cliente.ifEmpty { "Cliente sin nombre" }
        holder.tvFacturaNumero.text = "Factura ${item.numero.ifEmpty { "—" }}"
        holder.tvFacturaTotal.text = "C$ ${fmt.format(total)}"

        // La fecha de emisión ya está en el encabezado del día: aquí solo el vencimiento (si viene)
        val hayVence = item.vencimiento.isNotBlank()
        var textoVence = ""
        holder.tvVencimiento.visibility = if (hayVence) View.VISIBLE else View.GONE
        if (hayVence) {
            val dia = FechasRango.diaDe(item.vencimiento)
            val fechaVence = dia?.let { FechasRango.FECHA_CORTA.format(it) } ?: item.vencimiento.trim()
            val dias = dia?.let { FechasRango.diasDesdeHoy(it) }
            val colorVence = when {
                dias == null -> R.color.umk_ink_muted
                dias < 0 -> R.color.umk_danger
                dias <= 7 -> R.color.status_pending_text
                else -> R.color.umk_ink_muted
            }
            textoVence = if (dias != null && dias < 0) "Vencida $fechaVence" else "Vence $fechaVence"
            holder.tvVencimiento.text = " · $textoVence"
            holder.tvVencimiento.setTextColor(ContextCompat.getColor(ctx, colorVence))
        }

        // Sin saldo del backend no hay estado que mostrar
        val saldo = item.saldo.replace(",", "").trim().toDoubleOrNull()
        holder.tvEstado.visibility = if (saldo == null) View.GONE else View.VISIBLE
        val (texto, color) = when {
            saldo == null -> "" to R.color.umk_ink_muted
            saldo <= 0.005 -> "Pagada" to R.color.umk_success
            else -> "Saldo C$ ${fmt.format(saldo)}" to R.color.status_pending_text
        }
        holder.tvEstado.text = texto
        holder.tvEstado.setTextColor(ContextCompat.getColor(ctx, color))

        holder.cardFactura.contentDescription = listOf(
            holder.tvClientName.text, holder.tvFacturaNumero.text, "total ${holder.tvFacturaTotal.text}",
            texto, textoVence
        ).filter { it.isNotBlank() }.joinToString(", ")
        holder.cardFactura.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = filas.size

    // ── Agrupación ───────────────────────────────────────────────────────────

    private fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

    /** "LUN 22 NOV" → "Lun 22 nov": títulos en oración, no en mayúsculas. */
    private fun oracion(texto: String): String {
        val es = Locale("es")
        return texto.lowercase(es).replaceFirstChar { it.titlecase(es) }
    }

    private fun agrupar(items: List<ItemReporteFactura>): List<Fila> {
        val salida = mutableListOf<Fila>()
        for ((dia, grupo) in FechasRango.agruparPorDia(items) { it.fecha }) {
            salida += Fila.Dia(oracion(FechasRango.tituloDia(dia)), grupo.size, grupo.sumOf { monto(it.total) })
            grupo.forEachIndexed { i, f -> salida += Fila.Factura(f, i == 0, i == grupo.lastIndex) }
        }
        return salida
    }

    companion object {
        private const val TIPO_DIA = 0
        private const val TIPO_FACTURA = 1
    }
}
