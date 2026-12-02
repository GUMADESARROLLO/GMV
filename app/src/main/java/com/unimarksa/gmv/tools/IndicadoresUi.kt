package com.unimarksa.gmv.tools

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.unimarksa.gmv.R
import java.util.Calendar
import java.util.Locale

/**
 * Piezas compartidas por las pantallas de indicadores (Mis estadísticas, Mis comisiones):
 * selector de mes, chip de avance y formato de montos.
 */
object IndicadoresUi {

    val MESES = arrayOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC")

    fun moneda(v: Double): String = String.format(Locale.US, "C$ %,.2f", v)

    fun pct(p: Double): String = String.format(Locale.US, "%.1f%%", p)

    /** "NOV 2026" */
    fun periodo(mes: Int, anno: Int): String = "${MESES[mes - 1]} $anno"

    /** Chip de avance: ≥100 verde, ≥70 azul, ≥40 ámbar, menor rojo; sin meta, neutro. */
    fun pintarChipAvance(tv: TextView, avance: Double, hayMeta: Boolean) {
        val (texto, fondo, color) = when {
            !hayMeta -> Triple("Sin meta", R.color.umk_mist, R.color.umk_ink_muted)
            avance >= 100 -> Triple(pct(avance) + " ✓", R.color.status_active_bg, R.color.status_active_text)
            avance >= 70 -> Triple(pct(avance), R.color.umk_royal_tint, R.color.umk_royal)
            avance >= 40 -> Triple(pct(avance), R.color.status_pending_bg, R.color.status_pending_text)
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

        fun buildMonths() {
            lytMonths.removeAllViews()
            for (fila in 0 until 4) {
                val rowLay = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for (col in 0 until 3) {
                    val idx = fila * 3 + col
                    val seleccionado = idx + 1 == mesActual && year == annoActual
                    val futuro = year > hoy.get(Calendar.YEAR) ||
                        (year == hoy.get(Calendar.YEAR) && idx > hoy.get(Calendar.MONTH))
                    rowLay.addView(TextView(ctx).apply {
                        text = MESES[idx]
                        textSize = 15f
                        gravity = Gravity.CENTER
                        isEnabled = !futuro
                        alpha = if (futuro) 0.35f else 1f
                        typeface = android.graphics.Typeface.create(typeface, if (seleccionado) 800 else 600, false)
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
        dialog.findViewById<TextView>(R.id.btn_year_prev)!!.setOnClickListener {
            year--; tvYear.text = year.toString(); buildMonths()
        }
        dialog.findViewById<TextView>(R.id.btn_year_next)!!.setOnClickListener {
            if (year < hoy.get(Calendar.YEAR)) { year++; tvYear.text = year.toString(); buildMonths() }
        }
        dialog.show()
    }
}
