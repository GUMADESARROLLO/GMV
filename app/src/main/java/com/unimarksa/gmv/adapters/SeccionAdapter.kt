package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R

/** Un solo encabezado de sección, para combinar con ConcatAdapter. */
class SeccionAdapter(private val titulo: String) : RecyclerView.Adapter<SeccionAdapter.VH>() {
    class VH(view: View) : RecyclerView.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_seccion_clientes, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        (holder.itemView as TextView).text = titulo
    }

    override fun getItemCount() = 1
}
