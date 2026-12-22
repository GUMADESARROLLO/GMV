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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityOrderDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BarrasSistema.aplicar(this, R.color.umk_paper)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        // Solo productos y total: los datos del pedido y la nota no se muestran
        binding.cardOrderInfo.visibility = View.GONE
        binding.cardObservaciones.visibility = View.GONE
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

        binding.tvItemsTitle.text = "ARTÍCULOS (${items.size})"
        binding.lytItems.removeAllViews()
        val inflater = LayoutInflater.from(this)

        for (item in items) {
            val row = inflater.inflate(R.layout.item_summary_product, binding.lytItems, false)
            row.findViewById<TextView>(R.id.tv_item_name).text = item.nombre
            row.findViewById<TextView>(R.id.tv_item_sku).text = item.codArticulo
            row.findViewById<TextView>(R.id.tv_item_qty).text = "x${item.cantidad}"
            row.findViewById<TextView>(R.id.tv_item_price).text = "C$ ${fmt.format(item.precio)}"
            row.findViewById<TextView>(R.id.tv_item_subtotal).text = "C$ ${fmt.format(item.lineaSubtotal)}"
            val tvBonif = row.findViewById<TextView>(R.id.tv_item_bonificado)
            if (!item.bonificado.isNullOrBlank()) {
                tvBonif.text = "| ${item.bonificado}"
                tvBonif.visibility = View.VISIBLE
            } else {
                tvBonif.visibility = View.GONE
            }
            (row.findViewById<View>(R.id.tv_item_image).parent as? View)?.visibility = View.GONE
            binding.lytItems.addView(row)
        }

        binding.tvTotalAmount.text = "C$ ${fmt.format(order.total)}"
    }

    private fun mostrarVacio() {
        binding.lytLoading.visibility = View.GONE
        binding.lytEmpty.visibility = View.VISIBLE
    }
}
