package com.unimarksa.gmv.activities

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.data.local.AppDatabase
import com.unimarksa.gmv.data.local.OrderEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OrderPrintActivity : AppCompatActivity() {

    private lateinit var binding: com.unimarksa.gmv.databinding.ActivityOrderPrintBinding
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val scope = CoroutineScope(Dispatchers.IO)
    private lateinit var db: AppDatabase
    private var contentBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = com.unimarksa.gmv.databinding.ActivityOrderPrintBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BarrasSistema.aplicar(this, R.color.umk_paper)

        db = AppDatabase.getInstance(this)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        // Mismo origen que el detalle: servidor con código; sin señal o sin código, la copia del teléfono
        val codigo = intent.getStringExtra(OrderDetailActivity.EXTRA_CODIGO)
        val orderId = intent.getLongExtra(OrderDetailActivity.EXTRA_ORDER_ID, -1L)
        if (codigo.isNullOrBlank() && orderId == -1L) { finish(); return }
        com.unimarksa.gmv.tools.PedidoCargador.cargar(this, codigo, orderId) { order, items ->
            if (isFinishing || isDestroyed) return@cargar
            if (order != null && items.isNotEmpty()) mostrarVista(order, items)
            else {
                // Error visible y explicado (antes un Toast pasajero y la pantalla se cerraba sola)
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("No se pudo cargar el pedido")
                    .setMessage("No está en el servidor ni guardado en este teléfono. Revisa la conexión e inténtalo de nuevo.")
                    .setPositiveButton("OK") { _, _ -> finish() }
                    .setOnCancelListener { finish() }
                    .show()
            }
        }
    }

    private fun mostrarVista(order: OrderEntity, items: List<com.unimarksa.gmv.data.local.OrderItemEntity>) {
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
        binding.txtFecha.text = dateFmt.format(Date(order.fechaCreacion))
        binding.txtCodePedido.text = "Pedido: ${order.codigo}"
        binding.txtName.text = order.clienteNombre
        binding.txtCodeClient.text = "Código: ${order.clienteCodigo}"
        binding.txtDir.text = order.clienteDireccion.ifEmpty { "Sin dirección" }

        // Líneas: los montos sin "C$" para que quepan en las columnas (el total sí lo lleva)
        var subtotal = 0.0
        binding.lytItems.removeAllViews()
        for (item in items) {
            val row = LayoutInflater.from(this).inflate(R.layout.item_print_row, binding.lytItems, false)
            val nombre = item.nombre + (item.bonificado?.let { " ($it)" } ?: "")
            row.findViewById<TextView>(R.id.tv_desc).text = nombre
            row.findViewById<TextView>(R.id.tv_cant).text = "${item.cantidad}"
            row.findViewById<TextView>(R.id.tv_precio).text = fmt.format(item.precio)
            row.findViewById<TextView>(R.id.tv_importe).text = fmt.format(item.lineaSubtotal)
            binding.lytItems.addView(row)
            subtotal += item.lineaSubtotal
        }

        val iva = (order.total - subtotal).coerceAtLeast(0.0)
        val taxPct = if (subtotal > 0) Math.round(iva / subtotal * 100).toInt() else 0
        binding.lytTotales.removeAllViews()
        agregarTotal("Subtotal", "C$ ${fmt.format(subtotal)}", false)
        agregarTotal("IVA ($taxPct%)", "C$ ${fmt.format(iva)}", false)
        agregarTotal("TOTAL", "C$ ${fmt.format(order.total)}", true)

        binding.txtTotal.text = "C$ ${fmt.format(order.total)}"
        binding.lytCargando.visibility = View.GONE
        binding.lytTicket.visibility = View.VISIBLE
        binding.btnPrint.isEnabled = true
        binding.btnPrint.setOnClickListener { printOrder() }
    }

    /** Línea de totales del ticket: etiqueta a la izquierda, monto alineado a la derecha. */
    private fun agregarTotal(etiqueta: String, monto: String, destacado: Boolean) {
        val fila = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setPadding(0, (2 * resources.displayMetrics.density).toInt(), 0, 0)
        }
        fun texto(t: String, peso: Float, fin: Boolean) = TextView(this).apply {
            text = t
            textSize = if (destacado) 19f else 16f
            setTextColor(android.graphics.Color.BLACK)
            fontFeatureSettings = "tnum"
            typeface = android.graphics.Typeface.create(typeface, if (destacado) 800 else 400, false)
            gravity = if (fin) android.view.Gravity.END else android.view.Gravity.START
            layoutParams = android.widget.LinearLayout.LayoutParams(
                if (peso > 0) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, peso
            )
        }
        fila.addView(texto(etiqueta, 1f, false))
        fila.addView(texto(monto, 0f, true))
        binding.lytTotales.addView(fila)
    }

    private fun getBitmapFromView(view: View): Bitmap {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        view.draw(canvas)
        return bitmap
    }

    private fun printOrder() {
        // Solo el ticket (sin la hoja/sombra de la vista previa)
        contentBitmap = getBitmapFromView(binding.lytTicket)

        val printManager = getSystemService(PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Pedido_${System.currentTimeMillis()}"
        printManager.print(jobName, object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: android.os.Bundle?
            ) {
                val info = PrintDocumentInfo.Builder("pedido")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pageRanges: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                val bitmap = contentBitmap ?: run {
                    callback?.onWriteFailed("Bitmap no disponible")
                    return@onWrite
                }

                // Ancho completo de la página con margen; si el ticket es largo se reparte en varias
                // páginas (antes se cortaba al final de la primera)
                val pdfWidth = 595
                val pdfHeight = 842
                val margen = 24
                val anchoUtil = pdfWidth - margen * 2
                val escala = anchoUtil.toFloat() / bitmap.width
                val altoUtilEnBitmap = ((pdfHeight - margen * 2) / escala).toInt()
                val paginas = ((bitmap.height + altoUtilEnBitmap - 1) / altoUtilEnBitmap).coerceAtLeast(1)

                val pdfDocument = PdfDocument()
                for (i in 0 until paginas) {
                    val page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pdfWidth, pdfHeight, i + 1).create())
                    val canvas = page.canvas
                    canvas.drawColor(android.graphics.Color.WHITE)
                    val top = i * altoUtilEnBitmap
                    val bottom = minOf(bitmap.height, top + altoUtilEnBitmap)
                    val origen = android.graphics.Rect(0, top, bitmap.width, bottom)
                    val destino = android.graphics.RectF(
                        margen.toFloat(), margen.toFloat(),
                        (margen + anchoUtil).toFloat(), margen + (bottom - top) * escala
                    )
                    canvas.drawBitmap(bitmap, origen, destino, null)
                    pdfDocument.finishPage(page)
                }

                try {
                    destination?.let { pfd ->
                        FileOutputStream(pfd.fileDescriptor).use { fos ->
                            pdfDocument.writeTo(fos)
                        }
                        callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                } finally {
                    pdfDocument.close()
                }
            }
        }, PrintAttributes.Builder().build())
    }
}
