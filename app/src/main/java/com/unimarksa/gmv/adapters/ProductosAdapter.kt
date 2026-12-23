package com.unimarksa.gmv.adapters

import android.content.Intent
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.activities.ProductDetailActivity
import com.unimarksa.gmv.models.ItemProducto
import com.unimarksa.gmv.tools.Buscador
import com.unimarksa.gmv.tools.FotoProducto
import com.unimarksa.gmv.tools.VencimientoArticulo
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * @param permitePedido true solo en el catálogo que se abre desde un cliente (Pedido / carrito):
 * ahí el detalle deja agregar al pedido. Desde el tab Artículos es solo consulta.
 */
class ProductosAdapter(
    private val items: MutableList<ItemProducto>,
    private val originalItems: List<ItemProducto> = items.toList(),
    private val permitePedido: Boolean = false
) : RecyclerView.Adapter<ProductosAdapter.ViewHolder>() {

    private val buscador by lazy { Buscador(originalItems) { "${it.nombre} ${it.codArticulo}" } }
    private val formato = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    fun filter(query: String) {
        val visibles = if (query.isBlank()) originalItems else buscador.buscar(query)
        items.clear()
        items.addAll(visibles)
        notifyDataSetChanged()
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val productName: TextView = view.findViewById(R.id.product_name)
        val idSku: TextView = view.findViewById(R.id.id_cod_articulo)
        val idCantItem: TextView = view.findViewById(R.id.id_Cant_item)
        val productPrice: TextView = view.findViewById(R.id.product_price)
        val categoryImage: ImageView = view.findViewById(R.id.category_image)
        val bonificados: ViewGroup = view.findViewById(R.id.grupo_bonificados)

        init {
            // La foto y el efecto al tocar respetan las esquinas de la tarjeta
            view.clipToOutline = true
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_productos, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.productName.text = item.nombre
        // Código y, si la API lo permite, el vencimiento en la línea de abajo
        val vence = item.vencimiento?.takeIf { it.isNotEmpty() }
        holder.idSku.text = if (vence == null) item.codArticulo else SpannableStringBuilder("${item.codArticulo}\n").append(
            VencimientoArticulo.texto(vence, item.textoVencimiento),
            ForegroundColorSpan(ContextCompat.getColor(holder.itemView.context, VencimientoArticulo.color(item.diasVencimiento))),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        val cantidadFormateada = formatNumero(item.cantidad)
        holder.idCantItem.text = if (!item.und.isNullOrBlank()) "$cantidadFormateada [${item.und}]" else cantidadFormateada
        // Sin existencia: rojo, igual que en el detalle
        val sinExistencia = (item.cantidad.replace(",", "").toDoubleOrNull() ?: 0.0) <= 0
        holder.idCantItem.setTextColor(ContextCompat.getColor(holder.itemView.context,
            if (sinExistencia) R.color.umk_danger else R.color.umk_royal))
        holder.productPrice.text = "C$ ${formatNumero(item.precio)}"

        val partes = if (!item.bonificado.isNullOrBlank()) {
            item.bonificado!!.split(",").map { it.trim() }.filter { it.isNotEmpty() && it != "0" && it != "0.00" }
        } else emptyList()

        holder.bonificados.visibility = if (partes.isEmpty()) View.GONE else View.VISIBLE
        pintarBonificados(holder.bonificados, partes)

        holder.itemView.contentDescription = buildString {
            append(item.nombre).append(". Precio ").append(holder.productPrice.text)
            append(if (sinExistencia) ". Sin existencia" else ". Existencia $cantidadFormateada ${item.und.orEmpty()}")
            if (partes.isNotEmpty()) append(". Bonifica ").append(partes.joinToString(", "))
            if (vence != null) append(". ").append(VencimientoArticulo.texto(vence, item.textoVencimiento))
            append(". Código ").append(item.codArticulo)
        }

        FotoProducto.cargar(holder.categoryImage, item.imagenUrl)

        holder.itemView.setOnClickListener {
            val intent = Intent(holder.itemView.context, ProductDetailActivity::class.java)
            intent.putExtra("producto", item)
            intent.putExtra(ProductDetailActivity.EXTRA_PERMITE_PEDIDO, permitePedido)
            holder.itemView.context.startActivity(intent)
        }
    }

    override fun getItemCount() = items.size

    /** Una etiqueta por bonificado; reutiliza las que ya tiene la fila al desplazarse. */
    private fun pintarBonificados(grupo: ViewGroup, partes: List<String>) {
        while (grupo.childCount > partes.size) grupo.removeViewAt(grupo.childCount - 1)
        while (grupo.childCount < partes.size) {
            LayoutInflater.from(grupo.context).inflate(R.layout.item_bonificado_tag, grupo, true)
        }
        partes.forEachIndexed { i, texto -> (grupo.getChildAt(i) as TextView).text = texto }
    }

    private fun formatNumero(valor: String): String {
        return try {
            val num = valor.replace(",", "").toDouble()
            formato.format(num)
        } catch (_: NumberFormatException) {
            valor
        }
    }
}
