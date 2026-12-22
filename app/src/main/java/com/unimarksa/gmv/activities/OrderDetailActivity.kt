package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.unimarksa.gmv.R
import com.unimarksa.gmv.data.local.OrderEntity
import com.unimarksa.gmv.data.local.OrderItemEntity
import com.unimarksa.gmv.databinding.ActivityOrderDetailBinding
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.tools.PedidoCargador
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Productos y total de un pedido, con opción de imprimir el comprobante. */
class OrderDetailActivity : AppCompatActivity() {

    companion object {
        /** Código del pedido en el servidor (null = pedido que solo está en el teléfono). */
        const val EXTRA_CODIGO = "codigo"
        /** Id de la copia en el teléfono (-1 = no hay). */
        const val EXTRA_ORDER_ID = "orderId"
    }

    private lateinit var binding: ActivityOrderDetailBinding
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val fechaFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityOrderDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BarrasSistema.aplicar(this, R.color.umk_mist)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        // Productos y total; el header dice qué pedido es (n.º, cliente y fecha)
        binding.btnPrint.visibility = View.GONE

        val codigo = intent.getStringExtra(EXTRA_CODIGO)
        val orderId = intent.getLongExtra(EXTRA_ORDER_ID, -1L)
        PedidoCargador.cargar(this, codigo, orderId) { order, items ->
            if (isFinishing || isDestroyed) return@cargar
            if (order == null || items.isEmpty()) mostrarVacio() else mostrarProductos(order, items)
        }

        // Imprime lo mismo que se ve aquí (servidor o, sin señal, la copia del teléfono)
        binding.btnPrint.setOnClickListener {
            startActivity(Intent(this, OrderPrintActivity::class.java)
                .putExtra(EXTRA_CODIGO, codigo)
                .putExtra(EXTRA_ORDER_ID, orderId))
        }
    }

    private fun mostrarProductos(order: OrderEntity, items: List<OrderItemEntity>) {
        binding.lytLoading.visibility = View.GONE
        binding.cardItems.visibility = View.VISIBLE
        binding.cardTotal.visibility = View.VISIBLE
        binding.btnPrint.visibility = View.VISIBLE

        // Wayfinding: qué pedido es y de quién
        binding.tvTitulo.text = if (order.codigo.isNotBlank()) "Pedido N° ${order.codigo}" else "Pedido sin enviar"
        binding.tvSubtitulo.text = listOf(order.clienteNombre.trim(), fechaFmt.format(Date(order.fechaCreacion)))
            .filter { it.isNotBlank() }.joinToString(" · ")
        binding.tvSubtitulo.visibility = View.VISIBLE

        binding.tvItemsTitle.text = "${items.size} artículo${if (items.size == 1) "" else "s"}"
        binding.lytItems.removeAllViews()
        val inflater = LayoutInflater.from(this)

        items.forEachIndexed { i, item ->
            val row = inflater.inflate(R.layout.item_orden_linea, binding.lytItems, false)
            row.findViewById<View>(R.id.vLineaSeparador).visibility = if (i == 0) View.GONE else View.VISIBLE
            val subtotal = "C$ ${fmt.format(item.lineaSubtotal)}"
            val detalle = listOf(item.codArticulo.trim(), "${item.cantidad} × C$ ${fmt.format(item.precio)}")
                .filter { it.isNotBlank() }.joinToString(" · ")
            row.findViewById<TextView>(R.id.tvLineaNombre).text = item.nombre
            row.findViewById<TextView>(R.id.tvLineaSubtotal).text = subtotal
            row.findViewById<TextView>(R.id.tvLineaDetalle).text = detalle
            val tvBonif = row.findViewById<TextView>(R.id.tvLineaBonificado)
            val bonif = item.bonificado?.trim().orEmpty()
            tvBonif.visibility = if (bonif.isNotEmpty()) View.VISIBLE else View.GONE
            tvBonif.text = "Bonificación $bonif"
            row.contentDescription = listOf(
                item.nombre, "${item.cantidad} a C$ ${fmt.format(item.precio)}", subtotal,
                if (bonif.isNotEmpty()) "bonificación $bonif" else ""
            ).filter { it.isNotBlank() }.joinToString(", ")
            binding.lytItems.addView(row)
        }

        binding.tvTotalAmount.text = "C$ ${fmt.format(order.total)}"
    }

    private fun mostrarVacio() {
        binding.lytLoading.visibility = View.GONE
        binding.lytEmpty.visibility = View.VISIBLE
    }
}
