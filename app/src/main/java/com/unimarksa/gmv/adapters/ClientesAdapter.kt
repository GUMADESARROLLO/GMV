package com.unimarksa.gmv.adapters

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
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
        val card: CardView = view as CardView
        val clientName: TextView = view.findViewById(R.id.client_name)
        val clientDir: TextView = view.findViewById(R.id.client_dir)
        val tvDisponible: TextView = view.findViewById(R.id.id_cliente_disponible)
        val tvSaldo: TextView = view.findViewById(R.id.id_cliente_saldo)
        val tvLimite: TextView = view.findViewById(R.id.id_cliente_limite)
        val ivAvatar: ImageView = view.findViewById(R.id.id_moroso_img)
        val tvMoroso: TextView = view.findViewById(R.id.id_lyt_moroso)
        val ivPlan: ImageView = view.findViewById(R.id.id_img_plan)
        val lytPin: View = view.findViewById(R.id.id_lyt_pin)
        val btnVerificacion: ImageView = view.findViewById(R.id.btn_verificacion)
        val tvCodigo: TextView = view.findViewById(R.id.id_cliente_codigo)
        val lytParent: LinearLayout = view.findViewById(R.id.lyt_parent)
        val tvCarrito: TextView = view.findViewById(R.id.tv_carrito_cliente)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_cliente, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.clientName.text = "${item.codCliente} - ${item.nombre}"
        holder.clientDir.text = item.direccion
        holder.tvDisponible.text = "C$ ${formatNumero(item.disponible)}"
        holder.tvSaldo.text = "C$ ${formatNumero(item.saldo)}"
        holder.tvLimite.text = "C$ ${formatNumero(item.limite)}"
        holder.tvCodigo.text = item.codCliente

        val esMoroso = item.moroso.equals("S", ignoreCase = true) || item.moroso == "1" || item.moroso.equals("SI", ignoreCase = true)
        holder.tvMoroso.visibility = if (esMoroso) View.VISIBLE else View.GONE

        if (esMoroso) {
            setSelectableBackground(holder.lytParent, R.color.mora_danger_bg)
        } else {
            holder.lytParent.background = null
        }

        val carrito = carritos[item.codCliente]
        if (carrito != null) {
            holder.tvCarrito.text = "${carrito.articulos} art. · C$ ${formato.format(carrito.total)} · ${antiguedad(carrito.fechaCreacion)}"
            holder.tvCarrito.contentDescription =
                "Carrito pendiente con ${carrito.articulos} artículos, C$ ${formato.format(carrito.total)}, ${antiguedad(carrito.fechaCreacion)}"
            holder.tvCarrito.visibility = View.VISIBLE
        } else {
            holder.tvCarrito.visibility = View.GONE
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

    private fun setSelectableBackground(view: View, baseColorResId: Int) {
        val baseColor = ContextCompat.getColor(context, baseColorResId)
        val typedValue = TypedValue()
        context.theme.resolveAttribute(android.R.attr.colorControlHighlight, typedValue, true)
        val rippleColor = ColorStateList.valueOf(typedValue.data)
        val rippleDrawable = RippleDrawable(rippleColor, ColorDrawable(baseColor), null)
        view.background = rippleDrawable
    }
}
