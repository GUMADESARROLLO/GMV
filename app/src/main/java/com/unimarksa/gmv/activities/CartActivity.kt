package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.adapters.CartAdapter
import com.unimarksa.gmv.databinding.ActivityCartBinding
import com.unimarksa.gmv.models.ItemCarrito
import com.unimarksa.gmv.tools.CartManager
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class CartActivity : AppCompatActivity() {

    companion object {
        /** Abierto desde Órdenes para editar un pedido (no hay catálogo debajo en la pila). */
        const val EXTRA_DESDE_ORDENES = "desdeOrdenes"
    }

    private val desdeOrdenes: Boolean get() = intent.getBooleanExtra(EXTRA_DESDE_ORDENES, false)

    private lateinit var binding: ActivityCartBinding
    private lateinit var adapter: CartAdapter
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityCartBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BarrasSistema.aplicar(this, R.color.umk_mist)

        setupToolbar()
        setupRecyclerView()
        setupListeners()
        setupSalidaEdicion()
        observeCart()
    }

    /**
     * En edición abierta desde Órdenes, salir con atrás pregunta si se descartan los cambios.
     * Desde el catálogo atrás vuelve al catálogo (la edición sigue abierta).
     */
    private fun setupSalidaEdicion() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val ed = CartManager.edicion
                if (ed == null || !desdeOrdenes) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    return
                }
                MaterialAlertDialogBuilder(this@CartActivity)
                    .setTitle("Salir sin guardar")
                    .setMessage("Los cambios al pedido ${ed.codigo} se descartarán. El pedido queda como estaba.")
                    .setPositiveButton("Descartar") { _, _ ->
                        CartManager.terminarEdicion()
                        finish()
                    }
                    .setNegativeButton("Seguir editando", null)
                    .show()
            }
        })
    }

    /** En edición desde Órdenes no hay catálogo debajo: se abre para agregar artículos. */
    private fun seguirComprando() {
        if (CartManager.edicion != null && desdeOrdenes) {
            startActivity(Intent(this, CatalogoActivity::class.java))
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
        finish()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
    }

    private fun setupRecyclerView() {
        adapter = CartAdapter(
            items = CartManager.currentItems.toMutableList(),
            onDelete = { item ->
                CartManager.remove(item.producto.codArticulo, item.selectedBonificado)
                Snackbar.make(binding.root, "${item.producto.nombre} eliminado", Snackbar.LENGTH_SHORT)
                    .setAction("Deshacer") {
                        CartManager.add(item.producto, item.cantidad, item.selectedBonificado)
                    }
                    .setAnchorView(binding.lytSummary)
                    .show()
            }
        )
        binding.rvCart.layoutManager = LinearLayoutManager(this)
        binding.rvCart.adapter = adapter
    }

    private fun setupListeners() {
        binding.btnContinueShopping.setOnClickListener { seguirComprando() }
        // "Seguir comprando" sobraba: regresar ya vuelve al catálogo. Solo al editar un pedido desde
        // Órdenes (no hay catálogo debajo) queda como "Agregar artículos".
        val editandoDesdeOrdenes = CartManager.edicion != null && desdeOrdenes
        binding.btnContinueShoppingBottom.visibility = if (editandoDesdeOrdenes) View.VISIBLE else View.GONE
        binding.btnContinueShoppingBottom.text = "Agregar artículos"
        binding.btnContinueShoppingBottom.setOnClickListener { seguirComprando() }
        binding.btnCheckout.setOnClickListener {
            if (CartManager.currentItems.isEmpty()) return@setOnClickListener
            val cliente = CartManager.currentCliente
            if (cliente != null) {
                val saldo = cliente.saldo.replace(",", "").replace("C$", "").trim().toDoubleOrNull() ?: 0.0
                val limite = cliente.limite.replace(",", "").replace("C$", "").trim().toDoubleOrNull() ?: 0.0
                val disponible = limite - saldo
                if (CartManager.subtotal > disponible) {
                    val exceso = CartManager.subtotal - disponible
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Límite de crédito excedido")
                        .setMessage("El total del pedido (C$ ${fmt.format(CartManager.subtotal)}) excede su disponible (C$ ${fmt.format(disponible)}) por C$ ${fmt.format(exceso)}.\n\nReduzca el pedido para continuar.")
                        .setPositiveButton("Cerrar", null)
                        .show()
                    return@setOnClickListener
                }
            }
            startActivity(Intent(this, OrderSummaryActivity::class.java))
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
        binding.btnClear.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Vaciar carrito")
                .setMessage("¿Estás seguro de vaciar el carrito?")
                .setIcon(R.drawable.ic_trash)
                .setPositiveButton("Vaciar") { _, _ ->
                    CartManager.clear()
                    Snackbar.make(binding.root, "Carrito vaciado", Snackbar.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun observeCart() {
        CartManager.items.observe(this, Observer { items ->
            adapter.items.clear()
            adapter.items.addAll(items)
            adapter.notifyDataSetChanged()
            updateUI()
        })
        updateUI()
    }

    private fun updateUI() {
        val isEmpty = CartManager.currentItems.isEmpty()
        val count = CartManager.currentItems.size
        val edicion = CartManager.edicion
        binding.tvCartTitle.text = when {
            edicion != null -> "Editando pedido"
            count > 0 -> "Carrito ($count)"
            else -> "Carrito"
        }
        // Cliente del carrito bajo el título: evita armar un pedido para el cliente equivocado
        val cliente = CartManager.currentCliente
        binding.tvCartCliente.text = when {
            edicion != null -> "${edicion.codigo} · ${cliente?.nombre.orEmpty()}"
            else -> cliente?.let { "${it.codCliente} · ${it.nombre}" }.orEmpty()
        }
        binding.tvCartCliente.visibility = if (cliente != null || edicion != null) View.VISIBLE else View.GONE
        binding.lytEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvCart.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.lytSummary.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.summaryDivider.visibility = if (isEmpty) View.GONE else View.VISIBLE
        // Vaciar no aplica a un pedido en edición (se quitan artículos uno a uno)
        binding.btnClear.visibility = if (isEmpty || edicion != null) View.GONE else View.VISIBLE
        updateSummary()
    }

    private fun updateSummary() {
        val pct = (CartManager.ivaPorcentaje * 100).toInt()
        binding.tvIvaLabel.text = "IVA (${pct}%)"
        binding.tvSubtotal.text = "C$ ${fmt.format(CartManager.subtotal)}"
        binding.tvIva.text = "C$ ${fmt.format(CartManager.iva)}"
        binding.tvTotal.text = "C$ ${fmt.format(CartManager.total)}"
    }
}
