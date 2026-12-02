package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.ItemArticuloComision
import com.unimarksa.gmv.tools.IndicadoresUi
import com.unimarksa.gmv.views.AnimatedProgressBar
import java.util.Locale

/** Artículos 80/20: ListAdapter para que filtrar/buscar solo redibuje lo que cambia. */
class ArticulosComisionAdapter :
    ListAdapter<ItemArticuloComision, ArticulosComisionAdapter.VH>(DIFF) {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val descripcion: TextView = view.findViewById(R.id.tv_descripcion)
        val codigo: TextView = view.findViewById(R.id.tv_codigo)
        val cumple: TextView = view.findViewById(R.id.tv_cumple)
        val barra: AnimatedProgressBar = view.findViewById(R.id.bar_cumple)
        val unidades: TextView = view.findViewById(R.id.tv_unidades)
        val venta: TextView = view.findViewById(R.id.tv_venta)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_articulo_comision, parent, false))

    override fun onBindViewHolder(h: VH, position: Int) {
        val a = getItem(position)
        h.descripcion.text = a.descripcion
        h.codigo.text = a.codigo

        val hayMeta = a.metaUnd > 0
        // "SI" del backend manda (puede cumplir por otra regla aunque el % no llegue a 100)
        IndicadoresUi.pintarChipAvance(h.cumple, if (a.cumplio) maxOf(a.cumple, 100.0) else a.cumple, hayMeta)
        if (hayMeta) h.cumple.text = if (a.cumplio) "${IndicadoresUi.pct(a.cumple)} ✓" else IndicadoresUi.pct(a.cumple)
        h.barra.setProgress(a.cumple.toFloat().coerceIn(0f, 100f), animate = false)

        val clientes = if (a.clientes == 1) "1 cliente" else "${a.clientes} clientes"
        h.unidades.text = if (hayMeta) "${und(a.ventaUnd)} de ${und(a.metaUnd)} und · $clientes"
        else "${und(a.ventaUnd)} und · $clientes"
        h.venta.text = IndicadoresUi.moneda(a.ventaValor)
        h.venta.setTextColor(h.itemView.context.getColor(if (a.ventaValor > 0) R.color.umk_success else R.color.umk_ink_muted))

        h.itemView.contentDescription = buildString {
            append(a.descripcion).append(". ")
            if (hayMeta) append("Cumplimiento ${IndicadoresUi.pct(a.cumple)}${if (a.cumplio) ", cumplido" else ""}. ")
            append(h.unidades.text).append(". Venta ").append(h.venta.text)
        }
    }

    private fun und(v: Double): String =
        if (v % 1.0 == 0.0) String.format(Locale.US, "%,d", v.toLong()) else String.format(Locale.US, "%,.1f", v)

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ItemArticuloComision>() {
            override fun areItemsTheSame(a: ItemArticuloComision, b: ItemArticuloComision) =
                a.codigo == b.codigo && a.lista == b.lista
            override fun areContentsTheSame(a: ItemArticuloComision, b: ItemArticuloComision) = a == b
        }
    }
}
