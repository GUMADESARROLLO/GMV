package com.unimarksa.gmv.adapters

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.ItemPedidoCliente
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.TarjetaEstado
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Órdenes agrupadas por día en lista agrupada: un encabezado por fecha (Hoy / Ayer / Lun 22 nov)
 * con la cantidad de órdenes y el total del día, seguido de sus órdenes en un solo bloque blanco
 * con separadores de 1dp. Días más recientes primero.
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

    /** Posición de la fila dentro del bloque del día (define las esquinas del fondo). */
    private enum class Posicion { SOLA, ARRIBA, MEDIO, ABAJO }

    private sealed class Fila {
        data class Dia(val titulo: String, val cantidad: Int, val total: Double) : Fila()
        data class Orden(val item: ItemPedidoCliente, val posicion: Posicion) : Fila()
    }

    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val filas: List<Fila> = agrupar(items)

    class DiaVH(view: View) : RecyclerView.ViewHolder(view) {
        val titulo: TextView = view.findViewById(R.id.tvDiaTitulo)
        val conteo: TextView = view.findViewById(R.id.tvDiaConteo)
        val total: TextView = view.findViewById(R.id.tvDiaTotal)
    }

    class OrdenVH(view: View) : RecyclerView.ViewHolder(view) {
        val card: View = view.findViewById(R.id.cardOrden)
        val monto: TextView = view.findViewById(R.id.tvOrdenMonto)
        val cliente: TextView = view.findViewById(R.id.tvOrdenCliente)
        val codigos: TextView = view.findViewById(R.id.tvOrdenCodigos)
        val estado: TextView = view.findViewById(R.id.tvOrdenEstado)
        val detalle: TextView = view.findViewById(R.id.tvOrdenDetalle)
        val btnEditar: ImageButton = view.findViewById(R.id.btnOrdenEditar)
        val btnEliminar: ImageButton = view.findViewById(R.id.btnOrdenEliminar)
    }

    override fun getItemViewType(position: Int) = if (filas[position] is Fila.Dia) TIPO_DIA else TIPO_ORDEN

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TIPO_DIA) DiaVH(inflater.inflate(R.layout.item_orden_dia, parent, false))
        else OrdenVH(inflater.inflate(R.layout.item_orden, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val fila = filas[position]) {
            is Fila.Dia -> {
                holder as DiaVH
                holder.titulo.text = fila.titulo
                holder.conteo.text = "${fila.cantidad} orden${if (fila.cantidad == 1) "" else "es"}"
                holder.total.text = "C$ ${fmt.format(fila.total)}"
                holder.itemView.contentDescription =
                    "${fila.titulo}, ${holder.conteo.text}, total C$ ${fmt.format(fila.total)}"
            }
            is Fila.Orden -> bindOrden(holder as OrdenVH, fila.item, fila.posicion)
        }
    }

    /** N.º de orden y monto arriba, cliente en medio; abajo estado, hora · artículos y acciones. */
    private fun bindOrden(holder: OrdenVH, item: ItemPedidoCliente, posicion: Posicion) {
        val ctx = holder.itemView.context
        holder.card.setBackgroundResource(
            when (posicion) {
                Posicion.SOLA -> R.drawable.bg_orden_grupo_solo
                Posicion.ARRIBA -> R.drawable.bg_orden_grupo_arriba
                Posicion.MEDIO -> R.drawable.bg_orden_grupo_medio
                Posicion.ABAJO -> R.drawable.bg_orden_grupo_abajo
            }
        )

        val cat = categoria(item.estado)
        val (fondo, color) = when (cat) {
            CategoriaEstado.PENDIENTE -> TarjetaEstado.PENDIENTE
            CategoriaEstado.ANULADA -> TarjetaEstado.CANCELADO
            else -> TarjetaEstado.ACTIVO
        }
        val textoEstado = item.estado.trim().lowercase().replaceFirstChar { it.uppercase() }
        holder.estado.visibility = if (cat == CategoriaEstado.SIN_ESTADO) View.GONE else View.VISIBLE
        holder.estado.text = textoEstado
        holder.estado.backgroundTintList = ContextCompat.getColorStateList(ctx, fondo)
        holder.estado.setTextColor(ContextCompat.getColor(ctx, color))

        val montoTxt = "C$ ${fmt.format(monto(item.monto))}"
        holder.monto.text = montoTxt
        // Anulada: el valor ya no cuenta → gris tachado en vez de verde
        holder.monto.setTextColor(ContextCompat.getColor(ctx,
            if (cat == CategoriaEstado.ANULADA) R.color.umk_ink_muted else R.color.umk_success))
        holder.monto.paintFlags = if (cat == CategoriaEstado.ANULADA) holder.monto.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        else holder.monto.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        // Sin código de pedido ni RUC: el nombre del cliente es lo que identifica la orden
        holder.cliente.text = nombreCliente(item.cliente).ifBlank { "Cliente sin nombre" }
        // Código del cliente: el que trae la orden o, si no viene, el prefijo "123 - " del nombre
        val codCliente = item.codCliente.trim().ifEmpty {
            Regex("^(\\w+)\\s*-\\s*").find(item.cliente.trim())?.groupValues?.get(1).orEmpty()
        }
        holder.codigos.text = listOfNotNull(
            codCliente.takeIf { it.isNotEmpty() }?.let { "Cód. $it" },
            item.numero.trim().takeIf { it.isNotEmpty() }?.let { "Orden $it" } ?: "Sin enviar"
        ).joinToString(" · ")

        // La fecha ya está en el encabezado del día: aquí solo la hora (si viene)
        val detalle = listOfNotNull(
            HORA.find(item.fecha)?.value,
            if (item.editado.isNotBlank()) "Editado" else null
        ).joinToString(" · ")
        holder.detalle.text = detalle

        holder.card.contentDescription = listOf(
            holder.cliente.text.toString(), holder.codigos.text.toString(),
            if (cat == CategoriaEstado.SIN_ESTADO) "" else textoEstado,
            if (cat == CategoriaEstado.ANULADA) "$montoTxt, anulado" else montoTxt, detalle
        ).filter { it.isNotBlank() }.joinToString(", ")
        holder.card.setOnClickListener { onItemClick(item) }

        // Eliminar solo en órdenes guardadas en el teléfono (id de Room)
        val esLocal = item.id != -1L
        holder.btnEliminar.visibility = if (esLocal) View.VISIBLE else View.GONE
        holder.btnEliminar.contentDescription = "Eliminar orden ${item.numero}"
        holder.btnEliminar.setOnClickListener(if (esLocal) View.OnClickListener { onDeleteClick(item) } else null)

        holder.btnEditar.visibility = if (item.editable) View.VISIBLE else View.GONE
        holder.btnEditar.contentDescription = "Editar pedido ${item.numero}"
        holder.btnEditar.setOnClickListener(if (item.editable) View.OnClickListener { onEditClick(item) } else null)
    }

    override fun getItemCount() = filas.size

    // ── Agrupación ───────────────────────────────────────────────────────────

    private fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

    private fun agrupar(items: List<ItemPedidoCliente>): List<Fila> {
        val salida = mutableListOf<Fila>()
        for ((dia, grupo) in FechasRango.agruparPorDia(items) { it.fecha }) {
            salida += Fila.Dia(enOracion(FechasRango.tituloDia(dia)), grupo.size, grupo.sumOf { monto(it.monto) })
            grupo.forEachIndexed { i, orden ->
                val pos = when {
                    grupo.size == 1 -> Posicion.SOLA
                    i == 0 -> Posicion.ARRIBA
                    i == grupo.lastIndex -> Posicion.ABAJO
                    else -> Posicion.MEDIO
                }
                salida += Fila.Orden(orden, pos)
            }
        }
        return salida
    }

    companion object {
        private const val TIPO_DIA = 0
        private const val TIPO_ORDEN = 1

        /** Hora "HH:mm" dentro de la fecha del backend ("yyyy-MM-dd HH:mm:ss" o "dd/MM/yyyy HH:mm"). */
        private val HORA = Regex("""\b\d{1,2}:\d{2}""")

        /** "LUN 22 NOV" → "Lun 22 nov"; "ÚLTIMOS 7 DÍAS" → "Últimos 7 días" (FechasRango da mayúsculas). */
        /** Quita el código inicial ("123 - ") y el RUC ("- RUC 281…" o "RUC 281…") del nombre. */
        fun nombreCliente(raw: String): String =
            raw.replace(Regex("^\\d+\\s*-\\s*"), "")
                .replace(Regex("\\s*-?\\s*\\bRUC\\b.*", RegexOption.IGNORE_CASE), "").trim()

        fun enOracion(texto: String): String =
            texto.lowercase(Locale.forLanguageTag("es")).replaceFirstChar { it.titlecase(Locale.forLanguageTag("es")) }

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
