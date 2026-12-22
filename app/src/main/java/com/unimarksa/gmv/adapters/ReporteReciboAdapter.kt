package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.ItemReporteRecibo
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.TarjetaEstado
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Recibos agrupados por día (mismo patrón que [ReporteFacturaAdapter]): un encabezado por fecha
 * (Hoy / Ayer / Lun 22 nov, en oración) con la cantidad de recibos y el total del día sin anulados,
 * seguido de sus recibos. Días más recientes primero.
 *
 * [items] es la lista de la Activity; tras modificarla se llama [actualizar] para reagrupar
 * (eliminar un recibo puede dejar un día vacío y su encabezado debe desaparecer).
 */
class ReporteReciboAdapter(
    private val items: List<ItemReporteRecibo>,
    private val onClick: (ItemReporteRecibo) -> Unit = {},
    private val onDelete: ((ItemReporteRecibo) -> Unit)? = null,
    private val onAttach: ((ItemReporteRecibo) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Fila {
        data class Dia(val titulo: String, val cantidad: Int, val total: Double) : Fila()
        data class Recibo(val item: ItemReporteRecibo) : Fila()
    }

    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private var filas: List<Fila> = agrupar(items)

    class DiaVH(view: View) : RecyclerView.ViewHolder(view) {
        val titulo: TextView = view.findViewById(R.id.tvDiaTitulo)
        val conteo: TextView = view.findViewById(R.id.tvDiaConteo)
        val total: TextView = view.findViewById(R.id.tvDiaTotal)
    }

    /** Reagrupa desde [items] (la lista de la Activity) y redibuja. */
    fun actualizar() {
        filas = agrupar(items)
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int) = if (filas[position] is Fila.Dia) TIPO_DIA else TIPO_RECIBO

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TIPO_DIA) DiaVH(inflater.inflate(R.layout.item_recibo_dia, parent, false))
        else TarjetaEstado(inflater.inflate(R.layout.item_tarjeta_estado, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val fila = filas[position]) {
            is Fila.Dia -> {
                holder as DiaVH
                holder.titulo.text = fila.titulo
                holder.conteo.text = "${fila.cantidad} recibo${if (fila.cantidad == 1) "" else "s"}"
                holder.total.text = "C$ ${fmt.format(fila.total)}"
                holder.itemView.contentDescription =
                    "${fila.titulo}, ${holder.conteo.text}, total C$ ${fmt.format(fila.total)}"
            }
            is Fila.Recibo -> try {
                bindRecibo(holder as TarjetaEstado, fila.item)
            } catch (_: Exception) { }
        }
    }

    /** Recibo de la fila actual del holder (las posiciones incluyen encabezados de día). */
    private fun reciboEn(holder: RecyclerView.ViewHolder): ItemReporteRecibo? {
        val pos = holder.bindingAdapterPosition
        if (pos == RecyclerView.NO_POSITION) return null
        return (filas.getOrNull(pos) as? Fila.Recibo)?.item
    }

    /**
     * N.º de recibo y cliente arriba; chip solo si está anulado. Abajo fecha y código del
     * cliente; el monto en verde (dinero recibido), o gris tachado si está anulado.
     */
    private fun bindRecibo(holder: TarjetaEstado, item: ItemReporteRecibo) {
        val anulado = esAnulado(item)

        val nombre = nombreLimpio(item.nombreCliente)
        val codigo = item.codCliente.replace(Regex("[^\\d]"), "").ifEmpty { item.codCliente }
        val numero = item.recibo.replace("#", "").trim()
        val fecha = FechasRango.diaDe(item.fecha)?.let { FechasRango.FECHA_CORTA.format(it) } ?: item.fecha.trim()

        holder.llenar(
            iconoRes = R.drawable.ic_receipt_long,
            titulo = if (numero.isNotBlank()) "Recibo #$numero" else "Recibo",
            subtitulo = nombre.ifEmpty { "Cliente" },
            chip = if (anulado) TarjetaEstado.chip("Anulado", TarjetaEstado.CANCELADO) else null,
            pie = listOfNotNull(
                fecha.takeIf { it.isNotBlank() },
                codigo.takeIf { it.isNotBlank() }?.let { "Cód. $it" }
            ).joinToString(" · "),
            monto = "C$ ${fmt.format(monto(item.orderTotal))}",
            colorMonto = if (anulado) R.color.umk_ink_muted else R.color.umk_success,
            montoTachado = anulado
        )

        // Un recibo ya anulado no se puede volver a eliminar
        holder.btnEliminar.visibility = if (anulado || onDelete == null) View.GONE else View.VISIBLE
        holder.btnEliminar.contentDescription = "Eliminar recibo"
        holder.btnAdjuntar.visibility = if (onAttach == null) View.GONE else View.VISIBLE

        // Se resuelve el recibo al momento del click (la posición capturada en bind queda desfasada)
        holder.btnEliminar.setOnClickListener { reciboEn(holder)?.let { onDelete?.invoke(it) } }
        holder.btnAdjuntar.setOnClickListener { reciboEn(holder)?.let { onAttach?.invoke(it) } }
        holder.card.setOnClickListener { reciboEn(holder)?.let(onClick) }
    }

    override fun getItemCount() = filas.size

    // ── Agrupación ───────────────────────────────────────────────────────────

    private fun agrupar(items: List<ItemReporteRecibo>): List<Fila> {
        val salida = mutableListOf<Fila>()
        for ((dia, grupo) in FechasRango.agruparPorDia(items) { it.fecha }) {
            val totalDia = grupo.filterNot { esAnulado(it) }.sumOf { monto(it.orderTotal) }
            salida += Fila.Dia(oracion(FechasRango.tituloDia(dia)), grupo.size, totalDia)
            grupo.forEach { salida += Fila.Recibo(it) }
        }
        return salida
    }

    companion object {
        private const val TIPO_DIA = 0
        private const val TIPO_RECIBO = 1

        private val ES = Locale("es")

        /** "LUN 22 NOV" → "Lun 22 nov" (FechasRango es compartido y devuelve mayúsculas). */
        private fun oracion(texto: String): String =
            texto.lowercase(ES).replaceFirstChar { it.titlecase(ES) }

        /** "00123 - NOMBRE - RUC J0310..." → "NOMBRE" (listado y detalle muestran lo mismo). */
        fun nombreLimpio(raw: String): String =
            raw.replace(Regex("^\\d+\\s*-\\s*"), "")
                .replace(Regex("\\s+-\\s*RUC.*"), "").trim()

        fun esAnulado(item: ItemReporteRecibo): Boolean =
            item.status == "4" || item.status.contains("Anul", ignoreCase = true)

        /** Monto del backend ("C$ 1,234.50") → Double; 0 si no se puede leer. */
        fun monto(raw: String): Double =
            raw.replace("C$", "").replace(",", "").trim().toDoubleOrNull() ?: 0.0
    }
}
