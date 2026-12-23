package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.ItemDetalleFactura
import com.unimarksa.gmv.tools.Config
import com.unimarksa.gmv.tools.FotoProducto

class DetalleFacturaAdapter(
    private val items: List<ItemDetalleFactura>
) : RecyclerView.Adapter<DetalleFacturaAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivImagen: ImageView = view.findViewById(R.id.iv_imagen)
        val tvArticulo: TextView = view.findViewById(R.id.tv_articulo)
        val tvDescripcion: TextView = view.findViewById(R.id.tv_descripcion)
        val tvCantidad: TextView = view.findViewById(R.id.tv_cantidad)
        val tvPrecioUnitario: TextView = view.findViewById(R.id.tv_precio_unitario)
        val tvTotalLinea: TextView = view.findViewById(R.id.tv_total_linea)
        val tagBonificado: TextView = view.findViewById(R.id.tag_bonificado)

        init { view.clipToOutline = true } // la foto respeta las esquinas de la tarjeta
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_detalle_factura, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val imgUrl = if (item.imagen.isNotEmpty()) "${Config.BASE_URL}/upload/product/${item.imagen}" else null
        FotoProducto.cargar(holder.ivImagen, imgUrl)
        holder.tvArticulo.text = item.articulo
        holder.tvDescripcion.text = item.descripcion

        val qty = item.cantidad.replace(",", "").trim().toDoubleOrNull() ?: 0.0
        holder.tvCantidad.text = "${"%,.0f".format(qty)} und"

        // "venta" es el TOTAL de la línea (la suma de líneas da el saldo de la factura);
        // el unitario se obtiene dividiendo entre la cantidad.
        val totalLinea = item.ventaNumerica
        val bonificado = item.esBonificado
        holder.tagBonificado.text = "Bonificado"
        holder.tagBonificado.visibility = if (bonificado) View.VISIBLE else View.GONE
        holder.tvTotalLinea.text = "C$ ${"%,.2f".format(totalLinea)}"
        holder.tvTotalLinea.visibility = if (bonificado) View.GONE else View.VISIBLE
        val hayUnitario = !bonificado && qty > 0
        holder.tvPrecioUnitario.text = if (hayUnitario) "C$ ${"%,.2f".format(totalLinea / qty)} c/u" else ""
        holder.tvPrecioUnitario.visibility = if (hayUnitario) View.VISIBLE else View.GONE

        holder.itemView.contentDescription = buildString {
            append("${item.descripcion}. ${"%,.0f".format(qty)} unidades. ")
            append(if (bonificado) "Bonificado" else "Total ${holder.tvTotalLinea.text}")
            if (hayUnitario) append(", ${holder.tvPrecioUnitario.text}")
            append(". Código ${item.articulo}")
        }
    }

    override fun getItemCount() = items.size
}
