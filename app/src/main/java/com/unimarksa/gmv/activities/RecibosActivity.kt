package com.unimarksa.gmv.activities

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.adapters.ReporteReciboAdapter
import com.unimarksa.gmv.models.ItemReporteRecibo
import com.unimarksa.gmv.tools.ApiService
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.SessionManager
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecibosActivity : AppCompatActivity() {

    private val items = mutableListOf<ItemReporteRecibo>()
    private lateinit var adapter: ReporteReciboAdapter
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))

    /** Id de la última búsqueda: descarta respuestas viejas si se cambian las fechas rápido. */
    private var busquedaActual = 0

    /** Rango rápido activo (null = fechas elegidas a mano). */
    private var rangoActivo: Int? = null

    /** Borrador del diálogo "Anular por número": no se pierde si se cierra sin anular. */
    private var borradorNumero = ""
    private var borradorFecha: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recibos)

        BarrasSistema.aplicar(this, R.color.umk_mist)

        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_anular_recibo).setOnClickListener { mostrarDialogoAnular() }

        findViewById<View>(R.id.cardDateFrom).setOnClickListener {
            showDatePicker(findViewById<TextView>(R.id.tvDateFrom).text.toString()) { updateDesde(it) }
        }
        findViewById<View>(R.id.cardDateTo).setOnClickListener {
            showDatePicker(findViewById<TextView>(R.id.tvDateTo).text.toString()) { updateHasta(it) }
        }

        val rv = findViewById<RecyclerView>(R.id.recyclerRecibos)
        rv.layoutManager = LinearLayoutManager(this)
        // Adjuntar y anular se hacen desde el detalle: los botones de 36dp de cada fila eran
        // áreas de toque chicas y dejaban la acción destructiva a un toque accidental del scroll.
        adapter = ReporteReciboAdapter(
            items = items,
            onClick = { recibo -> mostrarDetalle(recibo) }
        )
        rv.adapter = adapter

        FechasRango.RANGOS.forEach { (id, _) -> findViewById<View>(id).setOnClickListener { aplicarRango(id) } }
        aplicarRango(R.id.rango7)

        findViewById<SwipeRefreshLayout>(R.id.swipeRefresh).apply {
            setColorSchemeResources(R.color.umk_royal)
            setOnRefreshListener {
                val (d, h) = rangoActual()
                buscar(d, h, true)
            }
        }
        findViewById<View>(R.id.btnReintentar).setOnClickListener {
            val (d, h) = rangoActual()
            buscar(d, h)
        }
    }

    /** "ÚLTIMOS 7 DÍAS" → "Últimos 7 días" (FechasRango es compartido y devuelve mayúsculas). */
    private fun oracion(texto: String): String =
        texto.lowercase(Locale("es")).replaceFirstChar { it.titlecase(Locale("es")) }

    /** Fija Desde/Hasta según el rango rápido y busca. */
    private fun aplicarRango(id: Int) {
        val (desde, hasta) = FechasRango.fechasDe(id)
        findViewById<TextView>(R.id.tvDateFrom).text = desde
        findViewById<TextView>(R.id.tvDateTo).text = hasta
        marcarRango(id)
        buscar(desde, hasta)
    }

    private fun marcarRango(id: Int?) {
        rangoActivo = id
        FechasRango.marcarRango(this, id)
        findViewById<TextView>(R.id.tvResumenTitulo).text = oracion(FechasRango.tituloResumen(
            id,
            findViewById<TextView>(R.id.tvDateFrom).text.toString(),
            findViewById<TextView>(R.id.tvDateTo).text.toString()
        ))
    }

    private fun updateDesde(date: String) {
        marcarRango(null)
        findViewById<TextView>(R.id.tvDateFrom).text = date
        val hasta = findViewById<TextView>(R.id.tvDateTo).text?.toString()?.trim()
        if (!hasta.isNullOrEmpty()) buscar(date, hasta)
    }

    private fun updateHasta(date: String) {
        marcarRango(null)
        findViewById<TextView>(R.id.tvDateTo).text = date
        val desde = findViewById<TextView>(R.id.tvDateFrom).text?.toString()?.trim()
        if (!desde.isNullOrEmpty()) buscar(desde, date)
    }

    /** Fechas actuales del filtro, en orden (si "Desde" quedó después de "Hasta" se invierten). */
    private fun rangoActual(): Pair<String, String> {
        val d = findViewById<TextView>(R.id.tvDateFrom).text.toString()
        val h = findViewById<TextView>(R.id.tvDateTo).text.toString()
        return if (d > h) h to d else d to h
    }

    private fun buscar(desdeSel: String, hastaSel: String, isRefresh: Boolean = false) {
        // Rango invertido → el backend devolvía vacío; se ordena antes de consultar
        val (desde, hasta) = if (desdeSel > hastaSel) hastaSel to desdeSel else desdeSel to hastaSel

        if (rangoActivo == null) {
            findViewById<TextView>(R.id.tvResumenTitulo).text = oracion(FechasRango.rangoLegible(desde, hasta))
        }

        val id = ++busquedaActual
        if (!isRefresh) {
            findViewById<View>(R.id.lyt_loading).visibility = View.VISIBLE
        }

        ApiService.fetchRecibos(
            desde = desde,
            hasta = hasta,
            onResult = { result ->
                // Ignora respuestas de una búsqueda que ya no es la última (cambios rápidos de fecha)
                if (id != busquedaActual || isFinishing || isDestroyed) return@fetchRecibos
                items.clear()
                items.addAll(result)
                mostrarResultados(null)
            },
            onError = { error ->
                if (id != busquedaActual || isFinishing || isDestroyed) return@fetchRecibos
                items.clear()
                mostrarResultados(error)
            }
        )
    }

    /** [error] no nulo = la búsqueda falló; se muestra en el estado vacío en vez de "Sin recibos". */
    private fun mostrarResultados(error: String? = null) {
        findViewById<SwipeRefreshLayout>(R.id.swipeRefresh).isRefreshing = false
        findViewById<View>(R.id.lyt_loading).visibility = View.GONE

        // Reagrupa por día (eliminar un recibo puede dejar un día sin filas)
        adapter.actualizar()

        val anulados = items.count { ReporteReciboAdapter.esAnulado(it) }
        // El total excluye los recibos anulados
        val total = items.filterNot { ReporteReciboAdapter.esAnulado(it) }
            .sumOf { ReporteReciboAdapter.monto(it.orderTotal) }
        findViewById<TextView>(R.id.tvTotalAmount).apply {
            text = "C$ ${fmt.format(total)}"
            contentDescription = "Total cobrado sin anulados: C$ ${fmt.format(total)}"
        }
        val conteo = "${items.size} recibo${if (items.size == 1) "" else "s"}"
        findViewById<TextView>(R.id.tvReceiptCount).text =
            if (anulados > 0) "$conteo · $anulados anulado${if (anulados == 1) "" else "s"}" else conteo

        val empty = findViewById<View>(R.id.lyt_empty_result)
        val rv = findViewById<RecyclerView>(R.id.recyclerRecibos)
        if (items.isEmpty()) {
            findViewById<TextView>(R.id.tvEmptyTitulo).text =
                if (error != null) "No se pudieron cargar los recibos" else "Sin recibos"
            findViewById<TextView>(R.id.tvEmptySubtitulo).text =
                if (error != null) error
                else "No hay recibos en este rango de fechas"
            findViewById<View>(R.id.btnReintentar).visibility = if (error != null) View.VISIBLE else View.GONE
            // Error → ícono rojo; vacío normal → azul
            findViewById<android.widget.ImageView>(R.id.ivEmptyIcono).apply {
                backgroundTintList = ContextCompat.getColorStateList(context,
                    if (error != null) R.color.umk_danger_tint else R.color.umk_royal_tint)
                imageTintList = ContextCompat.getColorStateList(context,
                    if (error != null) R.color.umk_danger else R.color.umk_royal)
            }
            empty.visibility = View.VISIBLE
            rv.visibility = View.GONE
            return
        }

        empty.visibility = View.GONE
        rv.visibility = View.VISIBLE
    }

    private fun mostrarDetalle(recibo: ItemReporteRecibo) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_recibo_detalle, null)
        dialog.setContentView(view)

        val idRecibo = recibo.recibo.replace("#", "").trim()
        val anulado = ReporteReciboAdapter.esAnulado(recibo)

        // Mismo formato que la fila del listado: "Recibo #123", nombre limpio y fecha dd/MM/yyyy
        view.findViewById<TextView>(R.id.tv_recibo_numero).text = "Recibo #$idRecibo"
        view.findViewById<TextView>(R.id.tv_recibo_cliente).text =
            ReporteReciboAdapter.nombreLimpio(recibo.nombreCliente).ifEmpty { recibo.nombreCliente }
        view.findViewById<TextView>(R.id.tv_recibo_fecha).text =
            FechasRango.diaDe(recibo.fecha)?.let { FechasRango.FECHA_CORTA.format(it) } ?: recibo.fecha.trim()

        view.findViewById<TextView>(R.id.tv_recibo_total).apply {
            text = "C$ ${fmt.format(ReporteReciboAdapter.monto(recibo.orderTotal))}"
            // Anulado: el monto ya no cuenta → gris tachado, como en el listado
            setTextColor(ContextCompat.getColor(context, if (anulado) R.color.umk_ink_muted else R.color.umk_ink))
            paintFlags = if (anulado) paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
            else paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }

        // El estado solo se muestra cuando es excepcional (Anulado); "Vigente" era ruido
        view.findViewById<View>(R.id.tv_recibo_estado).visibility = if (anulado) View.VISIBLE else View.GONE

        if (recibo.comentario.isNotBlank()) {
            view.findViewById<TextView>(R.id.tv_recibo_comentario).text = recibo.comentario.trim()
            view.findViewById<View>(R.id.lyt_comentario).visibility = View.VISIBLE
        } else {
            view.findViewById<View>(R.id.lyt_comentario).visibility = View.GONE
        }

        val container = view.findViewById<ViewGroup>(R.id.lyt_detalles)
        container.removeAllViews()
        val inflater = LayoutInflater.from(this)

        for (det in recibo.detalles) {
            val row = inflater.inflate(R.layout.item_recibo_detalle_row, container, false)
            row.findViewById<TextView>(R.id.tv_factura).text = "Factura ${det.numeroFactura}"

            // Color con significado: cancelación (factura saldada) = éxito; abono (queda saldo) = pendiente.
            // Antes la cancelación salía en rojo, que se leía como error.
            val (actionBg, actionText) = when {
                det.tipoAccion.contains("Cancelacion", ignoreCase = true) ||
                    det.tipoAccion.contains("Cancelación", ignoreCase = true) ->
                    R.color.umk_success_tint to R.color.umk_success
                det.tipoAccion.contains("Abono", ignoreCase = true) ->
                    R.color.status_pending_bg to R.color.status_pending_text
                else -> R.color.umk_royal_tint to R.color.umk_royal
            }
            val tvTipoAccion = row.findViewById<TextView>(R.id.tv_tipo_accion)
            tvTipoAccion.text = det.tipoAccion
            tvTipoAccion.visibility = if (det.tipoAccion.isBlank()) View.GONE else View.VISIBLE
            // Tint sobre la píldora (setBackgroundColor reemplazaba la forma redondeada)
            tvTipoAccion.backgroundTintList = ContextCompat.getColorStateList(this, actionBg)
            tvTipoAccion.setTextColor(ContextCompat.getColor(this, actionText))

            row.findViewById<TextView>(R.id.tv_valor_recibido).text = "C$ ${fmt.format(det.valorRecibido)}"
            row.findViewById<TextView>(R.id.tv_total).text = "C$ ${fmt.format(det.total)}"
            val tvSaldo = row.findViewById<TextView>(R.id.tv_saldo_pendiente)
            tvSaldo.text = "C$ ${fmt.format(det.saldoPendiente)}"
            // Saldo pendiente no es un error: ámbar (pendiente), no rojo
            tvSaldo.setTextColor(ContextCompat.getColor(this,
                if (det.saldoPendiente > 0) R.color.status_pending_text else R.color.umk_ink_muted))

            // Deducciones: solo las que tienen monto (las filas en C$ 0.00 eran ruido)
            fun deduccion(filaId: Int, valorId: Int, monto: Double) {
                row.findViewById<View>(filaId).visibility = if (monto != 0.0) View.VISIBLE else View.GONE
                row.findViewById<TextView>(valorId).text = "C$ ${fmt.format(monto)}"
            }
            deduccion(R.id.rowRetencion, R.id.tvRetencion, det.retencion)
            deduccion(R.id.rowDescuento, R.id.tvDescuento, det.descuento)
            deduccion(R.id.rowNotaCredito, R.id.tvNotaCredito, det.nc)

            container.addView(row)
        }

        view.findViewById<View>(R.id.btn_cerrar).setOnClickListener { dialog.dismiss() }

        view.findViewById<View>(R.id.btn_adjuntar).setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, AdjuntarComprobanteActivity::class.java)
                .putExtra("id_recibo", idRecibo))
        }

        val tvAdjuntosEstado = view.findViewById<TextView>(R.id.tv_adjuntos_estado)
        ApiService.fetchAdjuntos(
            idRecibo = idRecibo,
            onResult = { adjuntos ->
                if (isFinishing || isDestroyed) return@fetchAdjuntos
                val btnAdjuntar = view.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_adjuntar)
                btnAdjuntar.text = if (adjuntos.isNotEmpty()) "Ver comprobantes (${adjuntos.size})" else "Adjuntar comprobante"

                val rvAdjuntos = view.findViewById<RecyclerView>(R.id.rv_adjuntos)
                val tvTitle = view.findViewById<TextView>(R.id.tv_adjuntos_title)
                if (adjuntos.isEmpty()) {
                    rvAdjuntos.visibility = View.GONE
                    tvTitle.visibility = View.GONE
                    tvAdjuntosEstado.visibility = View.GONE
                    return@fetchAdjuntos
                }
                tvAdjuntosEstado.visibility = View.GONE
                tvTitle.visibility = View.VISIBLE
                rvAdjuntos.visibility = View.VISIBLE
                rvAdjuntos.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
                val anchoMiniatura = (140 * resources.displayMetrics.density).toInt()
                rvAdjuntos.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                    override fun getItemCount() = adjuntos.size
                    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                        val v = LayoutInflater.from(this@RecibosActivity).inflate(R.layout.item_photo_attachment, parent, false)
                        // En la fila horizontal cada miniatura tiene ancho fijo (match_parent ocupaba toda la hoja)
                        v.layoutParams = v.layoutParams.apply { width = anchoMiniatura }
                        return object : RecyclerView.ViewHolder(v) {}
                    }
                    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                        val img = holder.itemView.findViewById<android.widget.ImageView>(R.id.ivPhoto)
                        holder.itemView.findViewById<View>(R.id.btnRemove).visibility = View.GONE
                        val item = adjuntos[position]
                        holder.itemView.contentDescription = "Abrir comprobante ${position + 1} de ${adjuntos.size}"
                        com.squareup.picasso.Picasso.get().load(item.imagenUrl)
                            .placeholder(R.drawable.ic_placeholder_product)
                            .resize(280, 200).centerCrop()
                            .into(img)
                        holder.itemView.setOnClickListener {
                            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(item.imagenUrl))
                            // Sin app para abrir la imagen: se avisa en vez de cerrar la app
                            runCatching { startActivity(intent) }.onFailure {
                                Snackbar.make(view, "No hay una app para abrir el comprobante", Snackbar.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            },
            onError = { error ->
                android.util.Log.e("Adjuntos", "Error al cargar adjuntos: $error")
                if (isFinishing || isDestroyed) return@fetchAdjuntos
                // Antes era un Toast largo que tapaba la hoja; ahora el aviso queda en su sección
                tvAdjuntosEstado.text = "No se pudieron cargar los comprobantes"
                tvAdjuntosEstado.setTextColor(ContextCompat.getColor(this, R.color.umk_danger))
                tvAdjuntosEstado.visibility = View.VISIBLE
            }
        )

        view.findViewById<View>(R.id.btn_delete_recibo).setOnClickListener {
            dialog.dismiss()
            if (items.any { it.id == recibo.id }) confirmarEliminar(recibo)
        }

        dialog.show()
    }

    private fun mostrarDialogoAnular() {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_add_recibo_anular)
        dialog.setCancelable(true)
        // La tarjeta del layout ya trae fondo y esquinas; la ventana queda transparente
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val edtRecibo = dialog.findViewById<EditText>(R.id.edt_cantidad_vineta)
        val tvFecha = dialog.findViewById<TextView>(R.id.id_text_recibo)
        val tvErrorNumero = dialog.findViewById<TextView>(R.id.tvErrorNumero)
        val tvErrorFecha = dialog.findViewById<TextView>(R.id.tvErrorFecha)

        // Restaura lo escrito si el diálogo se cerró antes sin anular
        var fechaSel: String? = borradorFecha
        edtRecibo.setText(borradorNumero)
        edtRecibo.setSelection(edtRecibo.text.length)
        fun pintarFecha() {
            tvFecha.text = fechaSel ?: "Elegir fecha"
            tvFecha.setTextColor(ContextCompat.getColor(this,
                if (fechaSel != null) R.color.umk_ink else R.color.umk_ink_muted))
        }
        pintarFecha()

        edtRecibo.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (!s.isNullOrBlank()) tvErrorNumero.visibility = View.GONE
            }
        })

        val lp = WindowManager.LayoutParams()
        lp.copyFrom(dialog.window?.attributes)
        lp.width = (resources.displayMetrics.widthPixels * 0.9f).toInt()
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT

        val lytFecha = dialog.findViewById<View>(R.id.lyt_fecha_anular)
        lytFecha.contentDescription = "Fecha del recibo: ${fechaSel ?: "sin elegir"}. Toca para elegir"
        lytFecha.setOnClickListener {
            showDatePicker(fechaSel.orEmpty()) { fecha ->
                fechaSel = fecha
                pintarFecha()
                tvErrorFecha.visibility = View.GONE
                lytFecha.contentDescription = "Fecha del recibo: $fecha. Toca para cambiar"
            }
        }

        // Guarda el borrador al cerrar (Cancelar, atrás o toque fuera); se limpia al anular
        var anulando = false
        dialog.setOnDismissListener {
            if (!anulando) {
                borradorNumero = edtRecibo.text.toString().trim()
                borradorFecha = fechaSel
            }
        }

        dialog.findViewById<View>(R.id.bt_cancel).setOnClickListener { dialog.dismiss() }

        dialog.findViewById<View>(R.id.bt_add).setOnClickListener {
            val reciboStr = edtRecibo.text.toString().trim()
            val fechaStr = fechaSel

            // Validación en línea, campo por campo (antes: Toast "Falta datos por completar")
            tvErrorNumero.visibility = if (reciboStr.isEmpty()) View.VISIBLE else View.GONE
            tvErrorFecha.visibility = if (fechaStr == null) View.VISIBLE else View.GONE
            if (reciboStr.isEmpty()) { edtRecibo.requestFocus(); return@setOnClickListener }
            if (fechaStr == null) return@setOnClickListener

            val numRec = try {
                val n = reciboStr.toInt()
                ("00000" + n.toString()).takeLast(5)
            } catch (_: Exception) { reciboStr.padStart(5, '0') }

            anulando = true
            borradorNumero = ""
            borradorFecha = null
            dialog.dismiss()

            val raiz = findViewById<View>(R.id.recyclerRecibos)
            val ruta = SessionManager.getUsername().uppercase()
            ApiService.anularReciboPorNumero(
                recibo = numRec,
                fechaRecibo = fechaStr,
                ruta = ruta,
                onResult = { response ->
                    runOnUiThread {
                        if (response.contains("Nuevo", ignoreCase = true)) {
                            Snackbar.make(raiz, "Recibo #$numRec anulado", Snackbar.LENGTH_LONG).show()
                            val (desde, hasta) = rangoActual()
                            buscar(desde, hasta)
                        } else {
                            // Se devuelve el borrador para corregir y reintentar sin reescribir
                            borradorNumero = reciboStr
                            borradorFecha = fechaStr
                            Snackbar.make(raiz, "No se pudo anular el recibo #$numRec: $response", Snackbar.LENGTH_LONG)
                                .setAction("Revisar") { mostrarDialogoAnular() }
                                .show()
                        }
                    }
                },
                onError = { error ->
                    runOnUiThread {
                        borradorNumero = reciboStr
                        borradorFecha = fechaStr
                        Snackbar.make(raiz, "Sin conexión: no se anuló el recibo #$numRec. $error", Snackbar.LENGTH_LONG)
                            .setAction("Reintentar") { mostrarDialogoAnular() }
                            .show()
                    }
                }
            )
        }

        dialog.show()
        dialog.window?.attributes = lp
    }

    /** Confirmación de la acción destructiva: verbo específico y botón rojo. */
    private fun confirmarEliminar(recibo: ItemReporteRecibo) {
        val numero = recibo.recibo.replace("#", "").trim()
        val cliente = ReporteReciboAdapter.nombreLimpio(recibo.nombreCliente).ifEmpty { recibo.nombreCliente }
        val alerta = MaterialAlertDialogBuilder(this)
            .setTitle("¿Eliminar el recibo #$numero?")
            .setMessage("$cliente · C$ ${fmt.format(ReporteReciboAdapter.monto(recibo.orderTotal))}\n\nEsta acción no se puede deshacer.")
            .setIcon(R.drawable.ic_trash)
            .setPositiveButton("Eliminar") { _, _ ->
                val numRecibo = recibo.id.replace("#", "")
                val raiz = findViewById<View>(R.id.recyclerRecibos)
                ApiService.eliminarRecibo(
                    reciboNumero = numRecibo,
                    onResult = { response ->
                        runOnUiThread {
                            if (response.contains("Anulado", ignoreCase = true)) {
                                // Se vuelve a ubicar por id: la posición pudo cambiar mientras se esperaba la respuesta
                                val pos = items.indexOfFirst { it.id == recibo.id }
                                if (pos >= 0) items.removeAt(pos)
                                // Reagrupa días, totales y conteos
                                mostrarResultados()
                                Snackbar.make(raiz, "Recibo #$numero eliminado", Snackbar.LENGTH_LONG).show()
                            } else {
                                Snackbar.make(raiz, "No se pudo eliminar el recibo #$numero: $response",
                                    Snackbar.LENGTH_LONG).show()
                            }
                        }
                    },
                    onError = { error ->
                        runOnUiThread {
                            Snackbar.make(raiz, "Sin conexión: no se eliminó el recibo #$numero. $error",
                                Snackbar.LENGTH_LONG)
                                .setAction("Reintentar") { confirmarEliminar(recibo) }
                                .show()
                        }
                    }
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
        alerta.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            ?.setTextColor(ContextCompat.getColor(this, R.color.umk_danger))
    }

    /** Abre el calendario en la fecha ya seleccionada (antes siempre abría en hoy). */
    private fun showDatePicker(actual: String, onDateSelected: (String) -> Unit) {
        val cal = Calendar.getInstance()
        runCatching { dateFormat.parse(actual) }.getOrNull()?.let { cal.time = it }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                val m = (month + 1).toString().padStart(2, '0')
                val d = day.toString().padStart(2, '0')
                onDateSelected("$year-$m-$d")
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }
}
