package com.unimarksa.gmv.activities

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.material.card.MaterialCardView
import com.squareup.picasso.Picasso
import com.unimarksa.gmv.R
import com.unimarksa.gmv.databinding.ActivityProductDetailBinding
import com.unimarksa.gmv.models.ItemProducto
import com.unimarksa.gmv.tools.CartManager
import com.unimarksa.gmv.tools.VencimientoArticulo
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Detalle del artículo. Con cliente seleccionado permite agregarlo al pedido (o cambiar la cantidad
 * si ya está); sin cliente queda en modo consulta.
 */
class ProductDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProductDetailBinding
    private var producto: ItemProducto? = null
    private var ultimoConteo = -1

    /** Solo se agrega al pedido si se entró desde el catálogo de un cliente; desde Artículos es consulta. */
    private val puedePedir: Boolean
        get() = intent.getBooleanExtra(EXTRA_PERMITE_PEDIDO, false) && CartManager.currentCliente != null

    // Cantidad en curso (solo al pedir)
    private var entrada = "1"
    private var empezo = false
    /** Bonificado elegido a mano (chip) y el que aplica ahora (elegido o detectado por la cantidad). */
    private var fijado: String? = null
    private var aplicado: String? = null
    /** Huella de la línea del pedido cargada; solo se recarga si cambió (p. ej. se editó en el carrito). */
    private var huellaLinea: String? = "sin cargar"

    private val fmtMonto = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val fmtCantidad = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityProductDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (Build.VERSION.SDK_INT < 35) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
        }
        // Íconos claros: la barra de estado queda sobre la foto con velo azul
        ViewCompat.getWindowInsetsController(window.decorView)?.isAppearanceLightStatusBars = false
        aplicarInsets()

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.btnShare.setOnClickListener { compartirProducto() }
        binding.btnCarrito.setOnClickListener { abrirCarrito() }
        binding.btnAdd.setOnClickListener { agregarAlPedido() }
        binding.encabezado.setOnClickListener { verImagenCompleta() }
        setupTituloAlColapsar()

        producto = intent.getSerializableExtra("producto") as? ItemProducto
        producto?.let { bindData(it) }
        if (puedePedir) setupTeclado()

    }

    override fun onResume() {
        super.onResume()
        actualizarCarrito()
        // Al volver (p. ej. del carrito) se toma lo que haya en el pedido para este artículo
        if (puedePedir) cargarDesdePedido()
        pintarModo()
    }

    private fun abrirCarrito() {
        startActivity(Intent(this, CartActivity::class.java))
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    // ───────────── Datos ─────────────

    private fun bindData(item: ItemProducto) {
        binding.productName.text = item.nombre
        binding.tvTituloBarra.text = item.nombre
        binding.productSku.text = "Código ${item.codArticulo}"
        binding.productPrice.text = "C$ ${formatMonto(item.precio)}"
        binding.encabezado.contentDescription = "Ver foto de ${item.nombre}"
        binding.tvUndCantidad.text = unidad(item)

        pintarExistencia(item)
        pintarVencimiento(item)

        Picasso.get()
            .load(item.imagenUrl)
            .placeholder(R.drawable.ic_placeholder_product)
            .error(R.drawable.ic_placeholder_product)
            .fit()
            .centerCrop()
            .into(binding.imgProduct)

        // Bonificados: al pedir se eligen con un toque; en consulta son informativos
        val bonificados = bonificadosDe(item)
        binding.lytBonificados.visibility = if (bonificados.isEmpty()) View.GONE else View.VISIBLE
        binding.tvAyudaBonif.visibility = if (puedePedir) View.VISIBLE else View.GONE
        binding.bonusContainer.removeAllViews()
        bonificados.forEach { texto ->
            val chip = crearChip(binding.bonusContainer, texto)
            chip.tag = texto
            if (puedePedir) {
                chip.contentDescription = "Bonificado $texto"
                chip.setOnClickListener { elegirBonificado(texto) }
            } else {
                chip.isClickable = false
                chip.isFocusable = false
            }
            binding.bonusContainer.addView(chip)
        }
    }

    /** Existencia al lado del precio con su unidad, p. ej. "120.00 [CJA]"; en rojo si está agotado. */
    private fun pintarExistencia(item: ItemProducto) {
        val stock = existencia(item)
        val texto = "${fmtMonto.format(stock)} [${unidad(item)}]"
        binding.productQuantity.text = texto
        binding.productQuantity.setTextColor(
            ContextCompat.getColor(this, if (stock <= 0) R.color.umk_danger else R.color.umk_royal)
        )
        binding.productQuantity.contentDescription =
            if (stock <= 0) "Agotado" else "Existencia: ${fmtMonto.format(stock)} ${unidad(item)}"
    }

    /** Solo si la API lo permite para este artículo (campo Vencimiento). */
    private fun pintarVencimiento(item: ItemProducto) {
        val fecha = item.vencimiento
        binding.tvVencimiento.visibility = if (fecha == null) View.GONE else View.VISIBLE
        if (fecha == null) return
        val faltan = VencimientoArticulo.faltan(fecha)
        binding.tvVencimiento.text = VencimientoArticulo.texto(fecha) + (faltan?.let { " · $it" } ?: "")
        binding.tvVencimiento.setTextColor(ContextCompat.getColor(this, VencimientoArticulo.color(fecha)))
    }

    /** Consulta: solo el aviso abajo. Pedido: cantidad, total, teclado y botón en el contenido. */
    private fun pintarModo() {
        val prod = producto ?: return
        val pedir = puedePedir
        binding.lytCantidad.visibility = if (pedir) View.VISIBLE else View.GONE
        binding.lytTotal.visibility = if (pedir) View.VISIBLE else View.GONE
        binding.lytPedir.visibility = if (pedir) View.VISIBLE else View.GONE
        // La tarjeta solo se muestra si tiene algo: lo del pedido o, en consulta, los bonificados
        val hayBonif = bonificadosDe(prod).isNotEmpty()
        binding.tarjetaPedido.visibility = if (pedir || hayBonif) View.VISIBLE else View.GONE
        (binding.lytBonificados.layoutParams as android.view.ViewGroup.MarginLayoutParams).topMargin =
            if (pedir) (16 * resources.displayMetrics.density).toInt() else 0
        binding.lytBonificados.requestLayout()
        // La barra fija solo existe en consulta; al pedir, el contenido llega hasta abajo
        binding.barraAccion.visibility = if (pedir) View.GONE else View.VISIBLE
        if (!pedir) {
            binding.tvEnPedido.text = "Modo consulta · Para pedir, entra desde el perfil del cliente"
            return
        }
        val linea = CartManager.lineaDe(prod.codArticulo)
        binding.tvEnPedidoChip.visibility = if (linea != null) View.VISIBLE else View.GONE
        if (linea != null) {
            binding.tvEnPedidoChip.text = "En el pedido: ${fmtCantidad.format(linea.cantidad)}" +
                (linea.selectedBonificado?.let { " · $it" } ?: "")
        }
        binding.btnAdd.text = if (linea != null) "Actualizar pedido" else "Agregar al pedido"
        refrescarCantidad(animar = false)
    }

    private fun actualizarCarrito() {
        val count = CartManager.itemCount
        binding.btnCarrito.contentDescription =
            if (count > 0) "Ver pedido, $count artículo${if (count == 1) "" else "s"}" else "Ver pedido"
        if (count > 0) {
            binding.cartBadge.text = if (count > 99) "99+" else count.toString()
            binding.cartBadge.visibility = View.VISIBLE
            // Solo se anima cuando el número cambia, no cada vez que se vuelve a la pantalla
            if (ultimoConteo >= 0 && count != ultimoConteo && ValueAnimator.areAnimatorsEnabled()) {
                binding.cartBadge.scaleX = 0.6f
                binding.cartBadge.scaleY = 0.6f
                binding.cartBadge.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }
        } else {
            binding.cartBadge.visibility = View.GONE
        }
        ultimoConteo = count
    }

    /**
     * La barra superior flota transparente sobre la foto y se vuelve azul a medida que el encabezado
     * sale de la vista (sigue al dedo); al final aparece el nombre en ella.
     */
    private fun setupTituloAlColapsar() {
        val fondo = binding.barraSuperior.background.mutate()
        fondo.alpha = 0
        binding.nestedScroll.setOnScrollChangeListener { _: androidx.core.widget.NestedScrollView, _, y, _, _ ->
            val rango = (binding.encabezado.height - binding.barraSuperior.height).takeIf { it > 0 }
                ?: return@setOnScrollChangeListener
            val p = (y.toFloat() / rango).coerceIn(0f, 1f)
            fondo.alpha = (p * 255).toInt()
            binding.tvTituloBarra.alpha = ((p - 0.7f) / 0.3f).coerceIn(0f, 1f)
        }
    }

    /** Pantalla de borde a borde: la foto pasa bajo la barra de estado; los controles respetan las barras. */
    private fun aplicarInsets() {
        val dp = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { _, insets ->
            val sb = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            binding.barraSuperior.setPadding(binding.barraSuperior.paddingLeft, sb.top,
                binding.barraSuperior.paddingRight, 0)
            binding.textoEncabezado.setPadding(binding.textoEncabezado.paddingLeft, sb.top + (76 * dp).toInt(),
                binding.textoEncabezado.paddingRight, binding.textoEncabezado.paddingBottom)
            binding.barraAccion.setPadding(binding.barraAccion.paddingLeft, binding.barraAccion.paddingTop,
                binding.barraAccion.paddingRight, sb.bottom + (12 * dp).toInt())
            insetInferior = sb.bottom
            ajustarRellenoInferior()
            insets
        }
        // En consulta, la barra del aviso tapa el final: el contenido deja libre su alto
        binding.barraAccion.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> ajustarRellenoInferior() }
    }

    private var insetInferior = 0

    private fun ajustarRellenoInferior() {
        val base = (24 * resources.displayMetrics.density).toInt() + insetInferior
        val extra = if (binding.barraAccion.visibility == View.VISIBLE) binding.barraAccion.height else 0
        val total = base + extra
        if (binding.nestedScroll.paddingBottom != total)
            binding.nestedScroll.setPadding(0, 0, 0, total)
    }

    // ───────────── Cantidad (en la misma pantalla) ─────────────

    /** Si el artículo ya está en el pedido, arranca con su cantidad y bonificado. */
    private fun cargarDesdePedido() {
        val linea = producto?.let { CartManager.lineaDe(it.codArticulo) }
        val huella = linea?.let { "${it.cantidad}|${it.selectedBonificado}" }
        // Volver de compartir u otra app no debe borrar lo que el vendedor estaba tecleando
        if (huella == huellaLinea) return
        huellaLinea = huella
        if (linea != null) {
            entrada = fmtCantidad.format(linea.cantidad).replace(",", "")
            fijado = linea.selectedBonificado
            empezo = true
        } else {
            entrada = "1"
            fijado = null
            empezo = false
        }
        aplicado = fijado
    }

    private fun setupTeclado() {
        val prod = producto ?: return
        val permiteDecimales = !esUnidadEntera(prod.und)
        findViewById<View>(R.id.btn_dot).visibility = if (permiteDecimales) View.VISIBLE else View.INVISIBLE

        val digitos = mapOf(
            R.id.btn_0 to "0", R.id.btn_1 to "1", R.id.btn_2 to "2", R.id.btn_3 to "3",
            R.id.btn_4 to "4", R.id.btn_5 to "5", R.id.btn_6 to "6", R.id.btn_7 to "7",
            R.id.btn_8 to "8", R.id.btn_9 to "9"
        )
        for ((id, d) in digitos) {
            findViewById<Button>(id).setOnClickListener {
                val candidato = if (!empezo) d else entrada + d
                if (candidato.toDoubleOrNull() != null && candidato.length <= 10) {
                    empezo = true
                    entrada = candidato.trimStart('0').ifEmpty { "0" }.let { if (it.startsWith(".")) "0$it" else it }
                    alTeclear()
                }
            }
        }
        findViewById<Button>(R.id.btn_dot).setOnClickListener {
            if (permiteDecimales && !entrada.contains(".")) {
                entrada = if (!empezo) "0." else "$entrada."
                empezo = true
                alTeclear()
            }
        }
        val borrar = findViewById<View>(R.id.btn_delete)
        borrar.setOnClickListener {
            entrada = entrada.dropLast(1)
            if (entrada.isEmpty() || entrada == "0") { entrada = "0"; empezo = false }
            alTeclear()
        }
        // Mantener presionado ⌫ borra toda la cantidad
        borrar.setOnLongClickListener {
            entrada = "0"; empezo = false
            it.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            alTeclear()
            true
        }
        borrar.contentDescription = "Borrar dígito. Mantén presionado para borrar todo"
    }

    private fun alTeclear() = refrescarCantidad(animar = true)

    private fun elegirBonificado(texto: String) {
        if (fijado == texto) {
            fijado = null
        } else {
            fijado = texto
            aplicado = texto
            // Al elegir un bonificado, la cantidad pasa a las unidades que se pagan
            parseBonificado(texto)?.first?.toInt()?.let { entrada = it.toString(); empezo = true }
        }
        refrescarCantidad(animar = true)
    }

    private fun refrescarCantidad(animar: Boolean) {
        val prod = producto ?: return
        val stock = existencia(prod)
        val precioUni = prod.precio.replace(",", "").toDoubleOrNull() ?: 0.0
        val und = unidad(prod)

        binding.tvCantidad.text = entrada
        if (animar && ValueAnimator.areAnimatorsEnabled()) {
            binding.tvCantidad.scaleX = 0.92f; binding.tvCantidad.scaleY = 0.92f
            binding.tvCantidad.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
        }
        val qty = entrada.toDoubleOrNull() ?: 0.0

        // Bonificado: el elegido, o el que coincide exacto con las unidades que se pagan
        val porPagadas = bonificadosDe(prod).mapNotNull { b -> parseBonificado(b)?.let { it.first.toInt() to b } }.toMap()
        if (fijado == null) aplicado = qty.takeIf { it == Math.floor(it) }?.let { porPagadas[it.toInt()] }
        for (i in 0 until binding.bonusContainer.childCount) {
            val chip = binding.bonusContainer.getChildAt(i) as MaterialCardView
            pintarChip(chip, chip.tag == aplicado)
        }

        // Total con la misma regla de bonificado que el carrito
        val bonif = aplicado?.let { parseBonificado(it) }
        val (pagadas, regalo) = bonif ?: Pair(qty, 0.0)
        val ciclo = pagadas + regalo
        val efectivas = if (bonif != null && ciclo > 0) {
            val ciclos = (qty / ciclo).toInt()
            (ciclos * pagadas) + (qty - ciclos * ciclo).coerceAtMost(pagadas)
        } else qty
        binding.tvTotal.text = "C$ ${fmtMonto.format(efectivas * precioUni)}"
        binding.tvBonusTotal.visibility = if (bonif != null) View.VISIBLE else View.GONE
        if (bonif != null) {
            val gratis = qty - efectivas
            binding.tvBonusTotal.text = if (gratis > 0)
                "Bonificado $aplicado · pagas ${fmtCantidad.format(efectivas)}, ${fmtCantidad.format(gratis)} de regalo"
            else "Bonificado $aplicado aplicado"
        }

        // Supera la existencia (el dato ya está arriba, junto al precio): el campo se pone rojo
        val excede = qty > stock
        val error = excede || stock <= 0
        binding.campoCantidad.setBackgroundResource(
            if (error) R.drawable.bg_campo_monto_error else R.drawable.bg_campo_monto_activo
        )
        binding.tvCantidad.setTextColor(ContextCompat.getColor(this, if (error) R.color.umk_danger else R.color.umk_ink))
        binding.tvUndCantidad.setTextColor(ContextCompat.getColor(this, if (error) R.color.umk_danger else R.color.umk_ink_muted))
        // El color no se escucha: TalkBack sí dice el motivo
        binding.tvCantidad.contentDescription = when {
            stock <= 0 -> "$entrada $und, sin existencia para pedir"
            excede -> "$entrada $und, supera la existencia de ${fmtCantidad.format(stock)}"
            else -> "$entrada $und"
        }
        val valido = qty > 0 && !excede
        binding.btnAdd.isEnabled = valido
        binding.btnAdd.alpha = if (valido) 1f else 0.5f
    }

    private fun agregarAlPedido() {
        val prod = producto ?: return
        if (!puedePedir) return
        val qty = entrada.toDoubleOrNull() ?: return
        if (qty <= 0 || qty > existencia(prod)) return
        val yaEstaba = CartManager.lineaDe(prod.codArticulo) != null
        CartManager.agregarOReemplazar(prod, qty, aplicado)
        huellaLinea = "$qty|$aplicado"
        fijado = aplicado
        empezo = true
        actualizarCarrito()
        pintarModo()
        confirmarAgregado(if (yaEstaba) "Pedido actualizado" else "Agregado al pedido")
    }

    /**
     * Confirmación que se nota sin interrumpir: el botón pasa a verde con ✓ durante 1.5 s, vibra y
     * el contador del carrito late. TalkBack lo anuncia.
     */
    private fun confirmarAgregado(texto: String) {
        val btn = binding.btnAdd
        btn.isClickable = false
        btn.alpha = 1f
        btn.text = "✓  $texto"
        btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.umk_success)
        btn.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM
            else android.view.HapticFeedbackConstants.LONG_PRESS
        )
        btn.announceForAccessibility(texto)
        if (ValueAnimator.areAnimatorsEnabled()) {
            binding.cartBadge.animate().cancel()
            binding.cartBadge.scaleX = 1.35f; binding.cartBadge.scaleY = 1.35f
            binding.cartBadge.animate().scaleX(1f).scaleY(1f).setDuration(260).start()
        }
        btn.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.umk_royal)
            btn.isClickable = true
            pintarModo()
        }, 1500)
    }

    // ───────────── Foto a pantalla completa ─────────────

    /**
     * Abre la foto en grande. Arranca con la imagen que ya se ve (sin esperar) y luego carga la
     * original sin recortar. Se cierra con la X, atrás o arrastrando hacia abajo.
     */
    private fun verImagenCompleta() {
        val prod = producto ?: return
        if (prod.imagenUrl.isNullOrBlank() && binding.imgProduct.drawable == null) return

        val dialog = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val vista = layoutInflater.inflate(R.layout.dialog_imagen_completa, null)
        dialog.setContentView(vista)

        val fondo = vista.findViewById<View>(R.id.fondoVisor)
        val img = vista.findViewById<com.unimarksa.gmv.views.ZoomImageView>(R.id.imgCompleta)
        val barra = vista.findViewById<View>(R.id.barraVisor)
        val ayuda = vista.findViewById<View>(R.id.tvAyudaVisor)
        vista.findViewById<TextView>(R.id.tvTituloVisor).text = prod.nombre
        vista.findViewById<View>(R.id.btnCerrarVisor).setOnClickListener { dialog.dismiss() }
        img.contentDescription = "Foto de ${prod.nombre}"

        // Respeta la barra de estado y la de navegación
        ViewCompat.setOnApplyWindowInsetsListener(vista) { _, insets ->
            val sb = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            barra.setPadding(barra.paddingLeft, sb.top + 8, barra.paddingRight, barra.paddingBottom)
            (ayuda.layoutParams as android.widget.FrameLayout.LayoutParams).bottomMargin = sb.bottom + 28
            insets
        }

        // Arrastrar para cerrar: el fondo y los controles se atenúan con el gesto
        img.onArrastre = { p ->
            fondo.background.mutate().alpha = (255 * (1f - 0.6f * p)).toInt()
            barra.alpha = 1f - p; ayuda.alpha = 1f - p
        }
        img.onCerrar = { dialog.dismiss() }
        // Un toque muestra u oculta los controles para ver la foto limpia
        img.onToque = {
            val visible = barra.alpha < 0.5f
            val destino = if (visible) 1f else 0f
            if (ValueAnimator.areAnimatorsEnabled()) {
                barra.animate().alpha(destino).setDuration(150).start()
                ayuda.animate().alpha(destino).setDuration(150).start()
            } else { barra.alpha = destino; ayuda.alpha = destino }
        }

        // Copia de la imagen ya cargada: compartir el mismo Drawable entre dos vistas desajusta sus límites
        val previa = binding.imgProduct.drawable?.constantState?.newDrawable(resources)?.mutate()
        img.setImageDrawable(previa)
        if (!prod.imagenUrl.isNullOrBlank()) {
            Picasso.get().load(prod.imagenUrl)
                .placeholder(previa ?: ContextCompat.getDrawable(this, R.drawable.ic_placeholder_product)!!)
                .error(R.drawable.ic_placeholder_product)
                .resize(2048, 2048).onlyScaleDown().centerInside()
                .into(img)
        }

        // La ayuda se desvanece sola después de un momento
        ayuda.postDelayed({
            if (ValueAnimator.areAnimatorsEnabled()) ayuda.animate().alpha(0f).setDuration(300).start() else ayuda.alpha = 0f
        }, 2500)

        dialog.window?.setWindowAnimations(android.R.style.Animation_Dialog)
        dialog.show()
    }

    // ───────────── Chips ─────────────

    private fun crearChip(padre: LinearLayout, texto: String): MaterialCardView {
        val chip = layoutInflater.inflate(R.layout.item_bonificado_card, padre, false) as MaterialCardView
        chip.findViewById<TextView>(R.id.cardText).text = texto
        return chip
    }

    private fun pintarChip(chip: MaterialCardView, seleccionado: Boolean) {
        val fondo = if (seleccionado) R.color.umk_royal else R.color.umk_paper
        val borde = if (seleccionado) R.color.umk_royal else R.color.umk_line
        val texto = if (seleccionado) R.color.umk_paper else R.color.umk_ink
        chip.setCardBackgroundColor(ContextCompat.getColor(this, fondo))
        chip.strokeColor = ContextCompat.getColor(this, borde)
        chip.findViewById<TextView>(R.id.cardText).setTextColor(ContextCompat.getColor(this, texto))
        chip.isSelected = seleccionado
    }

    // ───────────── Compartir ─────────────

    /**
     * Comparte una ficha del artículo generada por la app: foto completa (sin el recorte del
     * encabezado), nombre, código y precio con la marca Unimark. Sin existencia. Se guarda en la caché
     * y se comparte con FileProvider, sin copiar nada a la galería.
     */
    private fun compartirProducto() {
        val prod = producto ?: return
        binding.btnShare.isEnabled = false
        binding.btnShare.alpha = 0.5f
        val precio = "C$ ${formatMonto(prod.precio)}"
        val texto = "${prod.nombre}\nCódigo ${prod.codArticulo}\nPrecio: $precio"

        lifecycleScope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    // Foto original en buena resolución; si falla, la que ya está en pantalla
                    val foto: Bitmap? = prod.imagenUrl?.takeIf { it.isNotBlank() }?.let { url ->
                        runCatching { Picasso.get().load(url).resize(1080, 1080).onlyScaleDown().centerInside().get() }.getOrNull()
                    }
                    val ficha = withContext(Dispatchers.Main) { dibujarFicha(prod, precio, foto) }
                    val carpeta = File(cacheDir, "compartir").apply { mkdirs() }
                    val archivo = File(carpeta, "articulo_${prod.codArticulo}.jpg")
                    FileOutputStream(archivo).use { ficha.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    FileProvider.getUriForFile(this@ProductDetailActivity, "$packageName.archivos", archivo)
                }.getOrNull()
            }
            binding.btnShare.isEnabled = true
            binding.btnShare.alpha = 1f

            val intent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, texto)
                if (uri != null) {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
            }
            startActivity(Intent.createChooser(intent, "Compartir artículo"))
        }
    }

    /** Infla la ficha fuera de pantalla, la mide a 360dp de ancho y la dibuja a un Bitmap. */
    private fun dibujarFicha(prod: ItemProducto, precio: String, foto: Bitmap?): Bitmap {
        val vista = layoutInflater.inflate(R.layout.ficha_compartir_articulo, null)
        vista.findViewById<TextView>(R.id.tvNombreFicha).text = prod.nombre
        vista.findViewById<TextView>(R.id.tvCodigoFicha).text = "Código ${prod.codArticulo}"
        vista.findViewById<TextView>(R.id.tvPrecioFicha).text = precio
        val img = vista.findViewById<android.widget.ImageView>(R.id.imgFicha)
        when {
            foto != null -> img.setImageBitmap(foto)
            binding.imgProduct.drawable != null ->
                img.setImageDrawable(binding.imgProduct.drawable.constantState?.newDrawable(resources)?.mutate())
        }
        val ancho = (360 * resources.displayMetrics.density).toInt()
        vista.measure(
            View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        vista.layout(0, 0, vista.measuredWidth, vista.measuredHeight)
        return Bitmap.createBitmap(vista.measuredWidth, vista.measuredHeight, Bitmap.Config.ARGB_8888).also {
            val c = Canvas(it)
            c.drawColor(android.graphics.Color.WHITE)
            vista.draw(c)
        }
    }

    // ───────────── Utilidades ─────────────

    private fun existencia(item: ItemProducto): Double =
        item.cantidad.replace(",", "").toDoubleOrNull() ?: 0.0

    private fun unidad(item: ItemProducto): String = item.und?.takeIf { it.isNotBlank() } ?: "UND"

    /** Unidades que se venden enteras: no se permiten decimales en la cantidad. */
    private fun esUnidadEntera(und: String?): Boolean {
        val u = und?.trim()?.uppercase().orEmpty()
        return u.isEmpty() || u.startsWith("UND") || u.startsWith("UNI") || u == "U" || u.startsWith("PZ") || u.startsWith("PIEZA")
    }

    private fun bonificadosDe(item: ItemProducto): List<String> =
        item.bonificado?.split(",")?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it != "0" && it != "0.00" } ?: emptyList()

    private fun parseBonificado(b: String): Pair<Double, Double>? {
        val partes = b.split("+").map { it.trim().toDoubleOrNull() }
        return if (partes.size == 2 && partes[0] != null && partes[1] != null) partes[0]!! to partes[1]!! else null
    }

    private fun formatMonto(valor: String): String =
        valor.replace(",", "").toDoubleOrNull()?.let { fmtMonto.format(it) } ?: valor

    companion object {
        const val EXTRA_PERMITE_PEDIDO = "permitePedido"
    }

}
