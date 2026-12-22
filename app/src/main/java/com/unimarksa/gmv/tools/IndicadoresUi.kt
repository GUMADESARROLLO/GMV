package com.unimarksa.gmv.tools

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.unimarksa.gmv.R
import java.util.Calendar
import java.util.Locale

/**
 * Piezas compartidas por las pantallas de indicadores (Mis estadísticas, Mis comisiones):
 * selector de mes, chip de avance y formato de montos.
 */
object IndicadoresUi {

    val MESES = arrayOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
    private val MESES_LARGOS = arrayOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
        "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    fun moneda(v: Double): String = String.format(Locale.US, "C$ %,.2f", v)

    fun pct(p: Double): String = String.format(Locale.US, "%.1f%%", p)

    /** "Nov 2026" */
    fun periodo(mes: Int, anno: Int): String = "${MESES[mes - 1]} $anno"

    /** "noviembre de 2026": para TalkBack y mensajes. */
    fun periodoLargo(mes: Int, anno: Int): String = "${MESES_LARGOS[mes - 1]} de $anno"

    /** Chip sin dato todavía (cargando o con error). */
    fun limpiarChip(tv: TextView) {
        tv.text = "—"
        tv.backgroundTintList = ContextCompat.getColorStateList(tv.context, R.color.umk_mist)
        tv.setTextColor(ContextCompat.getColor(tv.context, R.color.umk_ink_muted))
    }

    /**
     * Fila etiqueta · valor de una lista agrupada, con separador de 1dp salvo en la primera.
     * [punto]: color de la leyenda a la izquierda.
     */
    fun fila(
        contenedor: LinearLayout, etiqueta: String, valor: String,
        @ColorRes colorValor: Int = R.color.umk_ink, negrita: Boolean = false,
        @ColorRes punto: Int? = null
    ) {
        val ctx = contenedor.context
        val dp = ctx.resources.displayMetrics.density
        if (contenedor.childCount > 0) contenedor.addView(View(ctx).apply {
            setBackgroundColor(ContextCompat.getColor(ctx, R.color.umk_line))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp.toInt().coerceAtLeast(1))
        })
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = (44 * dp).toInt()
            setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
            // TalkBack lee la fila completa de una vez
            contentDescription = "$etiqueta: $valor"
            ViewCompat.setScreenReaderFocusable(this, true)
        }
        if (punto != null) row.addView(View(ctx).apply {
            setBackgroundResource(R.drawable.bg_chip_pill)
            backgroundTintList = ContextCompat.getColorStateList(ctx, punto)
            layoutParams = LinearLayout.LayoutParams((8 * dp).toInt(), (8 * dp).toInt()).apply {
                marginEnd = (10 * dp).toInt()
            }
        })
        fun texto(t: String, tam: Float, @ColorRes color: Int, peso: Int) = TextView(ctx).apply {
            text = t
            textSize = tam
            fontFeatureSettings = "tnum"
            setTextColor(ContextCompat.getColor(ctx, color))
            typeface = android.graphics.Typeface.create(typeface, peso, false)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(texto(etiqueta, 14f, if (negrita) R.color.umk_ink else R.color.umk_ink_soft, if (negrita) 700 else 400).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (12 * dp).toInt()
            }
        })
        row.addView(texto(valor, if (negrita) 16f else 14f, colorValor, if (negrita) 700 else 600))
        contenedor.addView(row)
    }

    /**
     * % de la meta que tocaría llevar según los días ya completados del mes (hoy no cuenta, está en curso).
     * Mes cerrado: 100. Ej.: el día 16 de un mes de 30 → 50.
     */
    fun avanceEsperado(mes: Int, anno: Int): Double {
        val hoy = Calendar.getInstance()
        val enCurso = anno == hoy.get(Calendar.YEAR) && mes == hoy.get(Calendar.MONTH) + 1
        if (!enCurso) return 100.0
        return (hoy.get(Calendar.DAY_OF_MONTH) - 1) * 100.0 / hoy.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    private fun ritmo(avance: Double, esperado: Double) = if (esperado > 0) avance / esperado * 100 else 100.0

    /** Color de texto del avance, con los mismos cortes que [pintarChipAvance]. */
    @ColorRes
    fun colorAvance(avance: Double, esperado: Double): Int {
        val ritmo = ritmo(avance, esperado)
        return when {
            avance >= 100 -> R.color.status_active_text
            ritmo >= 70 -> R.color.umk_royal
            ritmo >= 40 -> R.color.status_pending_text
            else -> R.color.status_cancel_text
        }
    }

    /**
     * Chip de avance. Meta cumplida: verde. Si no, el color compara el avance con [esperado]
     * (ver [avanceEsperado]): ≥70 % de lo esperado azul, ≥40 % ámbar, menor rojo. Sin meta, neutro.
     */
    fun pintarChipAvance(tv: TextView, avance: Double, hayMeta: Boolean, esperado: Double) {
        val ritmo = ritmo(avance, esperado)
        val (texto, fondo, color) = when {
            !hayMeta -> Triple("Sin meta", R.color.umk_mist, R.color.umk_ink_muted)
            avance >= 100 -> Triple(pct(avance) + " ✓", R.color.status_active_bg, R.color.status_active_text)
            ritmo >= 70 -> Triple(pct(avance), R.color.umk_royal_tint, R.color.umk_royal)
            ritmo >= 40 -> Triple(pct(avance), R.color.status_pending_bg, R.color.status_pending_text)
            else -> Triple(pct(avance), R.color.status_cancel_bg, R.color.status_cancel_text)
        }
        tv.text = texto
        tv.backgroundTintList = ContextCompat.getColorStateList(tv.context, fondo)
        tv.setTextColor(ContextCompat.getColor(tv.context, color))
    }

    /** Selector de mes: cuadrícula 3×4 con botones de 48dp; los meses futuros quedan deshabilitados. */
    fun selectorMes(ctx: Context, mesActual: Int, annoActual: Int, onElegir: (mes: Int, anno: Int) -> Unit) {
        val dialog = BottomSheetDialog(ctx)
        dialog.setContentView(R.layout.dialog_month_picker)

        var year = annoActual
        val tvYear = dialog.findViewById<TextView>(R.id.tv_year)!!
        val lytMonths = dialog.findViewById<LinearLayout>(R.id.lyt_months)!!
        val dp = ctx.resources.displayMetrics.density
        val hoy = Calendar.getInstance()
        tvYear.text = year.toString()

        val btnSiguiente = dialog.findViewById<View>(R.id.btn_year_next)!!

        fun buildMonths() {
            lytMonths.removeAllViews()
            // No hay datos de años futuros: la flecha se ve deshabilitada en vez de no responder
            btnSiguiente.isEnabled = year < hoy.get(Calendar.YEAR)
            btnSiguiente.alpha = if (btnSiguiente.isEnabled) 1f else 0.35f
            for (fila in 0 until 4) {
                val rowLay = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for (col in 0 until 3) {
                    val idx = fila * 3 + col
                    val seleccionado = idx + 1 == mesActual && year == annoActual
                    val futuro = year > hoy.get(Calendar.YEAR) ||
                        (year == hoy.get(Calendar.YEAR) && idx > hoy.get(Calendar.MONTH))
                    rowLay.addView(TextView(ctx).apply {
                        text = MESES[idx]
                        contentDescription = periodoLargo(idx + 1, year)
                        isSelected = seleccionado
                        textSize = 15f
                        gravity = Gravity.CENTER
                        isEnabled = !futuro
                        alpha = if (futuro) 0.35f else 1f
                        typeface = android.graphics.Typeface.create(typeface, if (seleccionado) 700 else 600, false)
                        setBackgroundResource(if (seleccionado) R.drawable.bg_tarjeta_seleccionada else R.drawable.bg_tarjeta_perfil)
                        setTextColor(ContextCompat.getColor(ctx, if (seleccionado) R.color.umk_royal else R.color.umk_ink))
                        layoutParams = LinearLayout.LayoutParams(0, (48 * dp).toInt(), 1f).apply {
                            val m = (4 * dp).toInt(); setMargins(m, m, m, m)
                        }
                        setOnClickListener {
                            dialog.dismiss()
                            onElegir(idx + 1, year)
                        }
                    })
                }
                lytMonths.addView(rowLay)
            }
        }

        buildMonths()
        dialog.findViewById<View>(R.id.btn_year_prev)!!.setOnClickListener {
            year--; tvYear.text = year.toString(); buildMonths()
        }
        btnSiguiente.setOnClickListener {
            if (year < hoy.get(Calendar.YEAR)) { year++; tvYear.text = year.toString(); buildMonths() }
        }
        dialog.show()
    }
}
