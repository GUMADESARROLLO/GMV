package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.ItemPedidoCliente
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.TarjetaEstado
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Órdenes agrupadas por día (mismo patrón que Facturación): un encabezado por fecha
 * (HOY / AYER / LUN 22 NOV) con la cantidad de órdenes y el Σ del día, seguido de sus
 * órdenes. Días más recientes primero.
 */
class OrdenesAdapter(
    items: List<ItemPedidoCliente>,
    private val onItemClick: (ItemPedidoCliente) -> Unit = {},
    private val onDeleteClick: (ItemPedidoCliente) -> Unit = {},
    /** Solo se muestra en pedidos que el servidor reporta pendientes (SAC aún no los toma). */
    private val onEditClick: (ItemPedidoCliente) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** Agrupación de estados para el chip de la fila. */
    enum class CategoriaEstado { ENVIADA, PENDIENTE, ANULADA, SIN_ESTADO }

    private sealed class Fila {
        data class Dia(val titulo: String, val cantidad: Int, val total: Double) : Fila()
        data class Orden(val item: ItemPedidoCliente) : Fila()
    }

    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val filas: List<Fila> = agrupar(items)

    class DiaVH(view: View) : RecyclerView.ViewHolder(view) {
        val titulo: TextView = view.findViewById(R.id.tvDiaTitulo)
        val conteo: TextView = view.findViewById(R.id.tvDiaConteo)
        val total: TextView = view.findViewById(R.id.tvDiaTotal)
    }

    override fun getItemViewType(position: Int) = if (filas[position] is Fila.Dia) TIPO_DIA else TIPO_ORDEN

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TIPO_DIA) DiaVH(inflater.inflate(R.layout.item_reporte_dia, parent, false))
        else TarjetaEstado(inflater.inflate(R.layout.item_tarjeta_estado, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val fila = filas[position]) {
            is Fila.Dia -> {
                holder as DiaVH
                holder.titulo.text = fila.titulo
                holder.conteo.text = "${fila.cantidad} orden${if (fila.cantidad == 1) "" else "es"}"
                holder.total.text = "Σ C$ ${fmt.format(fila.total)}"
                holder.itemView.contentDescription =
                    "${fila.titulo}, ${holder.conteo.text}, total C$ ${fmt.format(fila.total)}"
            }
            is Fila.Orden -> bindOrden(holder as TarjetaEstado, fila.item)
        }
    }

    /** N.º de orden y cliente arriba, estado en chip; abajo fecha · artículos y el total. */
    private fun bindOrden(holder: TarjetaEstado, item: ItemPedidoCliente) {
        val cat = categoria(item.estado)
        val colores = when (cat) {
            CategoriaEstado.PENDIENTE -> TarjetaEstado.PENDIENTE
            CategoriaEstado.ANULADA -> TarjetaEstado.CANCELADO
            else -> TarjetaEstado.ACTIVO
        }
        val chip = if (cat == CategoriaEstado.SIN_ESTADO) null
        else TarjetaEstado.chip(item.estado.trim().lowercase().replaceFirstChar { it.uppercase() }, colores)

        val fecha = FechasRango.diaDe(item.fecha)?.let { FechasRango.FECHA_CORTA.format(it) } ?: item.fecha.trim()
        val articulos = item.articulos.trim().toIntOrNull() ?: 0
        val pie = listOfNotNull(
            fecha.takeIf { it.isNotBlank() },
            if (articulos > 0) "$articulos artículo${if (articulos == 1) "" else "s"}" else null,
            if (item.editado.isNotBlank()) "Editado" else null
        ).joinToString(" · ")

        holder.llenar(
            iconoRes = R.drawable.ic_order_history,
            titulo = "Orden N° ${item.numero.ifEmpty { "—" }}",
            subtitulo = item.cliente.ifEmpty { "Cliente" },
            chip = chip,
            pie = pie,
            monto = "C$ ${fmt.format(monto(item.monto))}",
            montoTachado = cat == CategoriaEstado.ANULADA
        )
        holder.card.setOnClickListener { onItemClick(item) }

        // Eliminar solo en órdenes locales (id de Room)
        val esLocal = item.id != -1L
        holder.btnEliminar.visibility = if (esLocal) View.VISIBLE else View.GONE
        holder.btnEliminar.contentDescription = "Eliminar orden"
        holder.btnEliminar.setOnClickListener(if (esLocal) View.OnClickListener { onDeleteClick(item) } else null)

        // Editar: reutiliza el botón de adjuntar de la tarjeta con el ícono de lápiz
        holder.btnAdjuntar.setImageResource(R.drawable.ic_edit_pedido)
        holder.btnAdjuntar.contentDescription = "Editar pedido ${item.numero}"
        holder.btnAdjuntar.visibility = if (item.editable) View.VISIBLE else View.GONE
        holder.btnAdjuntar.setOnClickListener(if (item.editable) View.OnClickListener { onEditClick(item) } else null)
    }

    override fun getItemCount() = filas.size

    // ── Agrupación ───────────────────────────────────────────────────────────

    private fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

    private fun agrupar(items: List<ItemPedidoCliente>): List<Fila> {
        val salida = mutableListOf<Fila>()
        for ((dia, grupo) in FechasRango.agruparPorDia(items) { it.fecha }) {
            salida += Fila.Dia(FechasRango.tituloDia(dia), grupo.size, grupo.sumOf { monto(it.monto) })
            grupo.forEach { salida += Fila.Orden(it) }
        }
        return salida
    }

    companion object {
        private const val TIPO_DIA = 0
        private const val TIPO_ORDEN = 1

        fun categoria(estado: String): CategoriaEstado {
            val e = estado.trim()
            return when {
                e.isEmpty() -> CategoriaEstado.SIN_ESTADO
                e.contains("pend", true) || e.contains("sin enviar", true) -> CategoriaEstado.PENDIENTE
                e.contains("anul", true) || e.contains("cancel", true) ||
                    e.contains("rechaz", true) || e.contains("elimin", true) -> CategoriaEstado.ANULADA
                else -> CategoriaEstado.ENVIADA
            }
        }
    }
}
