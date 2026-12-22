package com.unimarksa.gmv.activities

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.databinding.ActivityListadoPagosBinding
import com.unimarksa.gmv.models.ItemPagoFactura
import com.unimarksa.gmv.tools.PagoManager
import com.unimarksa.gmv.tools.FilaPago
import com.unimarksa.gmv.views.FilaDeslizable
import com.google.android.material.snackbar.Snackbar
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class ListadoPagosActivity : AppCompatActivity() {

    private lateinit var binding: ActivityListadoPagosBinding
    /** Cliente de esta pantalla: solo se listan y se vacían sus pagos. */
    private var codCliente = ""
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityListadoPagosBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val codClient = intent.getStringExtra("codCliente") ?: ""
        codCliente = codClient
        val namClient = intent.getStringExtra("nomCliente") ?: ""


        BarrasSistema.aplicar(this, R.color.umk_mist)
        // Título fijo "Pagos registrados"; subtítulo = código · nombre del cliente
        val cliente = listOf(codClient, namClient).filter { it.isNotBlank() }.joinToString(" · ")
        if (cliente.isNotBlank()) {
            binding.tvClientePagos.text = cliente
            binding.tvClientePagos.visibility = View.VISIBLE
        }

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        binding.btnContinuar.setOnClickListener {
            startActivity(
                Intent(this, ReciboColectorActivity::class.java)
                .putExtra("codCliente", codClient)
                .putExtra("nomCliente", namClient))
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }

        binding.btnClearPagos.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Vaciar pagos")
                .setMessage("Se eliminarán los pagos registrados de este cliente. ¿Continuar?")
                .setIcon(R.drawable.ic_trash)
                .setPositiveButton("Vaciar") { _, _ ->
                    PagoManager.vaciarCliente(codCliente)
                    refreshPagos()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        refreshPagos()
    }

    override fun onResume() {
        super.onResume()
        refreshPagos()
    }

    private fun refreshPagos() {
        val pagos = PagoManager.pagosDe(codCliente)
        binding.btnClearPagos.visibility = if (pagos.isEmpty()) View.GONE else View.VISIBLE
        binding.lytPagos.removeAllViews()

        if (pagos.isEmpty()) {
            binding.lytEmpty.visibility = View.VISIBLE
            binding.scrollPagos.visibility = View.GONE
            binding.btnContinuar.isEnabled = false
            binding.btnContinuar.alpha = 0.5f
        } else {
            binding.lytEmpty.visibility = View.GONE
            binding.scrollPagos.visibility = View.VISIBLE
            binding.btnContinuar.isEnabled = true
            binding.btnContinuar.alpha = 1.0f

            val inflater = LayoutInflater.from(this)
            for (pago in pagos) {
                val row = inflater.inflate(R.layout.item_resumen_pago, binding.lytPagos, false)
                FilaPago.llenar(row, pago)
                // Índice en la lista completa (de todos los clientes), que es la que se modifica
                val global = PagoManager.indiceDe(pago.numero)
                row.setOnLongClickListener {
                    removePago(global)
                    true
                }
                // Deslizar a la izquierda para eliminar (con "Deshacer")
                val fila = FilaDeslizable(this, row)
                fila.onEliminar = { eliminarConDeshacer(global) }
                binding.lytPagos.addView(fila)
            }
        }
    }

    private fun eliminarConDeshacer(index: Int) {
        val pago = PagoManager.pagos.getOrNull(index) ?: return
        PagoManager.removeAt(index)
        refreshPagos()
        Snackbar.make(binding.root, "Pago de Fact. ${pago.numero} eliminado", Snackbar.LENGTH_LONG)
            .setAction("Deshacer") {
                PagoManager.insertAt(index, pago)
                refreshPagos()
            }
            .setActionTextColor(ContextCompat.getColor(this, R.color.umk_cyan))
            .show()
    }

    private fun removePago(index: Int) {
        val pago = PagoManager.pagos.getOrNull(index) ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("Eliminar pago")
            .setMessage("Eliminar pago de Fact. ${pago.numero}?")
            .setPositiveButton("Eliminar") { _, _ ->
                PagoManager.removeAt(index)
                refreshPagos()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
