package com.unimarksa.gmv.adapters

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.activities.ClienteDetailActivity
import com.unimarksa.gmv.models.ItemCliente
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class ClientesAdapter(
    private val items: List<ItemCliente>,
    private val context: Context,
    /** Carritos pendientes por código de cliente (vacío = ninguno). */
    private val carritos: Map<String, com.unimarksa.gmv.data.local.ResumenCarrito> = emptyMap()
) : RecyclerView.Adapter<ClientesAdapter.ViewHolder>() {

    // Un solo formateador para toda la lista (antes se creaba uno nuevo por cada monto de cada fila)
    private val formato = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val clientName: TextView = view.findViewById(R.id.client_name)
        val clientDir: TextView = view.findViewById(R.id.client_dir)
        val tvDisponible: TextView = view.findViewById(R.id.id_cliente_disponible)
        val tvSaldo: TextView = view.findViewById(R.id.id_cliente_saldo)
        val tvLimite: TextView = view.findViewById(R.id.id_cliente_limite)
        val tvMoroso: TextView = view.findViewById(R.id.id_lyt_moroso)
        val tvCarrito: TextView = view.findViewById(R.id.tv_carrito_cliente)

        init { view.clipToOutline = true } // el efecto al tocar respeta las esquinas
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_cliente, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val nombre = OrdenesAdapter.nombreCliente(item.nombre).ifBlank { item.nombre }
        holder.clientName.text = "${item.codCliente} - $nombre"
        holder.clientDir.text = item.direccion.trim()
        holder.clientDir.visibility = if (item.direccion.isBlank()) View.GONE else View.VISIBLE
        holder.tvDisponible.text = "C$ ${formatNumero(item.disponible)}"
        holder.tvSaldo.text = "C$ ${formatNumero(item.saldo)}"
        holder.tvLimite.text = "C$ ${formatNumero(item.limite)}"

        val esMoroso = item.moroso.equals("S", ignoreCase = true) || item.moroso == "1" || item.moroso.equals("SI", ignoreCase = true)
        holder.tvMoroso.visibility = if (esMoroso) View.VISIBLE else View.GONE

        val carrito = carritos[item.codCliente]
        if (carrito != null) {
            holder.tvCarrito.text = "${carrito.articulos} art. · C$ ${formato.format(carrito.total)} · ${antiguedad(carrito.fechaCreacion)}"
            holder.tvCarrito.contentDescription =
                "Carrito pendiente con ${carrito.articulos} artículos, C$ ${formato.format(carrito.total)}, ${antiguedad(carrito.fechaCreacion)}"
            holder.tvCarrito.visibility = View.VISIBLE
        } else {
            holder.tvCarrito.visibility = View.GONE
        }

        holder.itemView.contentDescription = buildString {
            append(nombre)
            if (esMoroso) append(", moroso")
            append(". Código ${item.codCliente}. ")
            if (carrito != null) append(holder.tvCarrito.contentDescription).append(". ")
            append("Disponible ${holder.tvDisponible.text}. Saldo ${holder.tvSaldo.text}. Límite ${holder.tvLimite.text}")
        }

        holder.itemView.setOnClickListener {
            val intent = Intent(context, ClienteDetailActivity::class.java)
            intent.putExtra("cliente", item)
            context.startActivity(intent)
        }
    }

    override fun getItemCount() = items.size

    private fun formatNumero(valor: String): String {
        return try {
            val num = valor.replace(",", "").toDouble()
            formato.format(num)
        } catch (_: NumberFormatException) {
            valor
        }
    }

    /** "hoy", "ayer" o "hace N días" según la fecha de creación del carrito. */
    private fun antiguedad(millis: Long): String {
        val dias = -com.unimarksa.gmv.tools.FechasRango.diasDesdeHoy(
            java.util.Calendar.getInstance().apply {
                timeInMillis = millis
                set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            }.time
        )
        return when {
            dias <= 0 -> "hoy"
            dias == 1 -> "ayer"
            else -> "hace $dias días"
        }
    }
}
