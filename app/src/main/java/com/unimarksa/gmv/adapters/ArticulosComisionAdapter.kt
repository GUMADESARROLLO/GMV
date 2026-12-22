package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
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

    /** Avance que tocaría llevar en el mes mostrado; define el color del % cumplido. */
    var esperado = 100.0

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val divisor: View = view.findViewById(R.id.div_fila)
        val descripcion: TextView = view.findViewById(R.id.tv_descripcion)
        val codigo: TextView = view.findViewById(R.id.tv_codigo)
        val cumple: TextView = view.findViewById(R.id.tv_cumple)
        val barra: AnimatedProgressBar = view.findViewById(R.id.bar_cumple)
        val meta: TextView = view.findViewById(R.id.tv_meta)
        val unidades: TextView = view.findViewById(R.id.tv_unidades)
        val clientes: TextView = view.findViewById(R.id.tv_clientes)
        val faltan: TextView = view.findViewById(R.id.tv_faltan)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_articulo_comision, parent, false))

    /** Al filtrar cambia qué fila es la primera y la última: se repintan los bordes del grupo. */
    fun mostrar(items: List<ItemArticuloComision>, alTerminar: () -> Unit = {}) =
        submitList(items) {
            notifyItemRangeChanged(0, itemCount, BORDES)
            alTerminar()
        }

    private fun pintarBordes(h: VH, position: Int) {
        val primera = position == 0
        val ultima = position == itemCount - 1
        h.itemView.setBackgroundResource(
            when {
                primera && ultima -> R.drawable.bg_tarjeta_perfil
                primera -> R.drawable.bg_grupo_fila_arriba
                ultima -> R.drawable.bg_grupo_fila_abajo
                else -> R.drawable.bg_grupo_fila_medio
            }
        )
        h.divisor.visibility = if (primera) View.GONE else View.VISIBLE
    }

    override fun onBindViewHolder(h: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == BORDES }) pintarBordes(h, position)
        else super.onBindViewHolder(h, position, payloads)
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        pintarBordes(h, position)
        val a = getItem(position)
        h.descripcion.text = a.descripcion

        val hayMeta = a.metaUnd > 0
        val ctx = h.itemView.context
        fun TextView.cifra(t: String, @ColorRes color: Int) {
            text = t
            setTextColor(ContextCompat.getColor(ctx, color))
        }
        // En cero o sin dato, gris: lo que tiene movimiento salta a la vista
        fun conValor(v: Double) = if (v > 0) R.color.umk_ink else R.color.umk_ink_muted

        h.meta.cifra(if (hayMeta) und(a.metaUnd) else "—", R.color.umk_ink_muted)
        h.unidades.cifra(und(a.ventaUnd), conValor(a.ventaUnd))
        h.clientes.cifra(String.format(Locale.US, "%,d", a.clientes), conValor(a.clientes.toDouble()))
        // "SI" del backend manda (puede cumplir por otra regla aunque el % no llegue a 100)
        if (hayMeta) h.cumple.cifra(IndicadoresUi.pct(a.cumple),
            IndicadoresUi.colorAvance(if (a.cumplio) maxOf(a.cumple, 100.0) else a.cumple, esperado))
        else h.cumple.cifra("—", R.color.umk_ink_muted)

        h.barra.visibility = if (hayMeta) View.VISIBLE else View.GONE
        h.barra.setProgress(a.cumple.toFloat().coerceIn(0f, 100f), animate = false)

        val venta = IndicadoresUi.moneda(a.ventaValor)
        h.codigo.text = "${a.codigo} · $venta"
        h.faltan.cifra(
            when {
                !hayMeta -> "Sin meta"
                a.cumplio -> "Cumplida ✓"
                a.faltanUnd > 0 -> "Faltan ${und(a.faltanUnd)}"
                else -> "Unidades completas"
            },
            when {
                !hayMeta -> R.color.umk_ink_muted
                a.cumplio -> R.color.umk_success
                else -> R.color.umk_ink_soft
            }
        )

        h.itemView.contentDescription = buildString {
            append(a.descripcion).append(". Venta: ").append(h.unidades.text).append(" unidades")
            append(". Clientes: ").append(h.clientes.text).append(". ")
            if (hayMeta) append("Meta: ${h.meta.text}. Cumplido ${h.cumple.text}. ${h.faltan.text}. ") else append("Sin meta. ")
            append("Importe $venta. Código ${a.codigo}")
        }
    }

    private fun und(v: Double): String =
        if (v % 1.0 == 0.0) String.format(Locale.US, "%,d", v.toLong()) else String.format(Locale.US, "%,.1f", v)

    companion object {
        private const val BORDES = "bordes"

        private val DIFF = object : DiffUtil.ItemCallback<ItemArticuloComision>() {
            override fun areItemsTheSame(a: ItemArticuloComision, b: ItemArticuloComision) =
                a.codigo == b.codigo && a.lista == b.lista
            override fun areContentsTheSame(a: ItemArticuloComision, b: ItemArticuloComision) = a == b
        }
    }
}
