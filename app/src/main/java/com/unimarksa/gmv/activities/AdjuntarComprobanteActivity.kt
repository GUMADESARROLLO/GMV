package com.unimarksa.gmv.activities

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.squareup.picasso.Picasso
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.models.ItemAdjunto
import com.unimarksa.gmv.tools.ApiService
import java.io.ByteArrayOutputStream
import java.io.InputStream

class AdjuntarComprobanteActivity : AppCompatActivity() {

    private var idRecibo = ""
    private val existingAttachments = mutableListOf<ItemAdjunto>()
    private val newUris = mutableListOf<Uri>()
    private lateinit var adapter: AttachmentAdapter

    /** true mientras se suben fotos: bloquea botones y la salida. */
    private var subiendo = false

    /** Estado de la carga de comprobantes guardados (para el mensaje del estado vacío). */
    private var cargandoGuardados = false
    private var errorGuardados: String? = null

    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            newUris.addAll(uris)
            adapter.notifyDataSetChanged()
            updateUI()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_adjuntar_comprobante)

        // Header claro (antes toolbar azul con flecha blanca): mismo lenguaje que Recibos
        BarrasSistema.aplicar(this, R.color.umk_mist)

        idRecibo = intent.getStringExtra("id_recibo") ?: ""

        // Wayfinding: el título dice de qué recibo son los comprobantes
        findViewById<TextView>(R.id.tvSubtitulo).text =
            if (idRecibo.isNotEmpty()) "Recibo #$idRecibo" else "Recibo"

        // Atrás (botón o gesto) no descarta fotos sin subir sin preguntar
        val salida = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { intentarSalir() }
        }
        onBackPressedDispatcher.addCallback(this, salida)
        findViewById<View>(R.id.btn_back).setOnClickListener { intentarSalir() }

        val rv = findViewById<RecyclerView>(R.id.rvFotos)
        rv.layoutManager = GridLayoutManager(this, 2)
        adapter = AttachmentAdapter(existingAttachments, newUris) { index ->
            val i = index - existingAttachments.size
            if (!subiendo && i in newUris.indices) {
                newUris.removeAt(i)
                adapter.notifyDataSetChanged()
                updateUI()
            }
        }
        rv.adapter = adapter

        findViewById<MaterialButton>(R.id.btnAgregar).setOnClickListener {
            imagePicker.launch(arrayOf("image/*"))
        }

        findViewById<MaterialButton>(R.id.btnSubir).setOnClickListener {
            if (newUris.isEmpty() || subiendo) return@setOnClickListener
            uploadAll()
        }

        if (idRecibo.isNotEmpty()) {
            cargarAdjuntos()
        }
        updateUI()
    }

    /** Sale directo si no hay fotos pendientes; si las hay, confirma antes de descartarlas. */
    private fun intentarSalir() {
        if (subiendo) {
            Snackbar.make(findViewById(R.id.btnSubir), "Espera a que termine la subida", Snackbar.LENGTH_SHORT).show()
            return
        }
        if (newUris.isEmpty()) { finish(); return }
        val n = newUris.size
        val alerta = MaterialAlertDialogBuilder(this)
            .setTitle(if (n == 1) "¿Descartar la foto sin subir?" else "¿Descartar las $n fotos sin subir?")
            .setMessage("Si sales ahora, no se guardan en el recibo.")
            .setPositiveButton("Descartar") { _, _ -> finish() }
            .setNegativeButton("Seguir aquí", null)
            .show()
        alerta.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            ?.setTextColor(ContextCompat.getColor(this, R.color.umk_danger))
    }

    private fun cargarAdjuntos() {
        cargandoGuardados = true
        errorGuardados = null
        updateUI()
        ApiService.fetchAdjuntos(
            idRecibo = idRecibo,
            onResult = { items ->
                if (isFinishing || isDestroyed) return@fetchAdjuntos
                cargandoGuardados = false
                existingAttachments.clear()
                existingAttachments.addAll(items)
                adapter.notifyDataSetChanged()
                updateUI()
            },
            onError = { error ->
                if (isFinishing || isDestroyed) return@fetchAdjuntos
                // Antes se ignoraba en silencio y la pantalla parecía vacía
                cargandoGuardados = false
                errorGuardados = error
                updateUI()
            }
        )
    }

    private fun uploadAll() {
        val pendientes = newUris.toList()
        val total = pendientes.size
        val subidas = mutableListOf<Uri>()
        var terminadas = 0
        var ultimoError: String? = null

        subiendo = true
        val progreso = findViewById<LinearProgressIndicator>(R.id.progresoSubida)
        progreso.max = total
        progreso.setProgressCompat(0, false)
        progreso.visibility = View.VISIBLE
        updateUI()

        /** Cada foto cuenta al terminar (bien o mal): antes un error dejaba el diálogo abierto para siempre. */
        fun terminar(uri: Uri, ok: Boolean, error: String?) {
            terminadas++
            if (ok) subidas += uri else ultimoError = error
            progreso.setProgressCompat(terminadas, android.animation.ValueAnimator.areAnimatorsEnabled())
            findViewById<MaterialButton>(R.id.btnSubir).text = "Subiendo $terminadas de $total…"
            if (terminadas < total) return

            subiendo = false
            progreso.visibility = View.GONE
            // Solo se quitan las que subieron: las que fallaron quedan para reintentar
            newUris.removeAll(subidas)
            adapter.notifyDataSetChanged()
            updateUI()
            if (subidas.isNotEmpty()) cargarAdjuntos()

            val raiz = findViewById<View>(R.id.btnSubir)
            val fallidas = total - subidas.size
            if (fallidas == 0) {
                Snackbar.make(raiz,
                    if (total == 1) "Comprobante subido" else "$total comprobantes subidos",
                    Snackbar.LENGTH_LONG).show()
            } else {
                Snackbar.make(raiz,
                    "No se ${if (fallidas == 1) "pudo subir 1 foto" else "pudieron subir $fallidas fotos"}" +
                        (ultimoError?.let { ": $it" } ?: ""),
                    Snackbar.LENGTH_LONG)
                    .setAction("Reintentar") { if (!subiendo && newUris.isNotEmpty()) uploadAll() }
                    .show()
            }
        }

        for ((i, uri) in pendientes.withIndex()) {
            try {
                val inputStream: InputStream? = contentResolver.openInputStream(uri)
                val bitmap: Bitmap? = inputStream?.use { BitmapFactory.decodeStream(it) }
                if (bitmap == null) {
                    terminar(uri, false, "no se pudo leer la imagen")
                    continue
                }
                val resized = resizeBitmap(bitmap, 800)
                val base64 = bitmapToBase64(resized)
                if (resized !== bitmap) resized.recycle()
                bitmap.recycle()

                ApiService.enviarAdjunto(
                    idRecibo = idRecibo,
                    nombre = "img_${System.currentTimeMillis()}_$i",
                    imagenBase64 = base64,
                    onResult = { runOnUiThread { terminar(uri, true, null) } },
                    onError = { error -> runOnUiThread { terminar(uri, false, error) } }
                )
            } catch (e: Exception) {
                terminar(uri, false, e.message ?: "error al procesar la imagen")
            }
        }
    }

    private fun resizeBitmap(bitmap: Bitmap, maxSize: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val ratio = if (width > height) maxSize.toFloat() / width else maxSize.toFloat() / height
        if (ratio >= 1f) return bitmap
        val newWidth = (width * ratio).toInt()
        val newHeight = (height * ratio).toInt()
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.DEFAULT)
    }

    private fun updateUI() {
        val guardados = existingAttachments.size
        val porSubir = newUris.size

        // Conteo en oración y con plural correcto (antes "N comprobante(s)")
        val partes = mutableListOf<String>()
        if (guardados > 0) partes += if (guardados == 1) "1 guardado" else "$guardados guardados"
        if (porSubir > 0) partes += "$porSubir por subir"
        findViewById<TextView>(R.id.tvCounter).apply {
            text = if (partes.isEmpty()) "Sin comprobantes" else partes.joinToString(" · ")
            visibility = if (partes.isEmpty()) View.GONE else View.VISIBLE
        }

        // Estado vacío / carga / error en pantalla
        val vacio = guardados + porSubir == 0
        findViewById<View>(R.id.lytVacio).visibility = if (vacio) View.VISIBLE else View.GONE
        if (vacio) {
            val error = errorGuardados
            findViewById<TextView>(R.id.tvVacioTitulo).text = when {
                cargandoGuardados -> "Buscando comprobantes…"
                error != null -> "No se pudieron cargar los comprobantes"
                else -> "Aún no hay comprobantes"
            }
            findViewById<TextView>(R.id.tvVacioSubtitulo).text =
                if (error != null && !cargandoGuardados) "$error\nPuedes agregar fotos igual."
                else "Agrega fotos del depósito o la transferencia de este recibo."
            findViewById<ImageView>(R.id.ivVacio).apply {
                backgroundTintList = ContextCompat.getColorStateList(context,
                    if (error != null) R.color.umk_danger_tint else R.color.umk_royal_tint)
                imageTintList = ContextCompat.getColorStateList(context,
                    if (error != null) R.color.umk_danger else R.color.umk_royal)
            }
        }

        findViewById<MaterialButton>(R.id.btnAgregar).isEnabled = !subiendo
        findViewById<MaterialButton>(R.id.btnSubir).apply {
            isEnabled = porSubir > 0 && !subiendo
            if (!subiendo) text = when (porSubir) {
                0 -> "Subir"
                1 -> "Subir 1 foto"
                else -> "Subir $porSubir fotos"
            }
        }
    }

    class AttachmentAdapter(
        private val existing: List<ItemAdjunto>,
        private val uris: List<Uri>,
        private val onRemove: (Int) -> Unit
    ) : RecyclerView.Adapter<AttachmentAdapter.ViewHolder>() {

        override fun getItemCount() = existing.size + uris.size

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivPhoto: ImageView = view.findViewById(R.id.ivPhoto)
            val btnRemove: ImageButton = view.findViewById(R.id.btnRemove)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_photo_attachment, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            if (position < existing.size) {
                val item = existing[position]
                Picasso.get().load(item.imagenUrl)
                    .placeholder(R.drawable.ic_placeholder_product)
                    .resize(300, 200).centerCrop().into(holder.ivPhoto)
                holder.btnRemove.visibility = View.GONE
                holder.itemView.contentDescription = "Comprobante ${position + 1}, guardado"
            } else {
                val uri = uris[position - existing.size]
                Picasso.get().load(uri).resize(300, 200).centerCrop().into(holder.ivPhoto)
                holder.btnRemove.visibility = View.VISIBLE
                holder.itemView.contentDescription = "Foto ${position + 1}, por subir"
                // Posición al momento del toque (la de bind queda desfasada tras quitar otra)
                holder.btnRemove.setOnClickListener {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) onRemove(pos)
                }
            }
        }
    }
}
