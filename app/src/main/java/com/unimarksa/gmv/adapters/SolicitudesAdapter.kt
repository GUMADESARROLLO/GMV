package com.unimarksa.gmv.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.unimarksa.gmv.R
import com.unimarksa.gmv.models.SolicitudItem
import com.unimarksa.gmv.tools.FechasRango
import com.unimarksa.gmv.tools.TarjetaEstado
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Solicitudes agrupadas por día (mismo patrón que Facturación): un encabezado por fecha
 * (Hoy / Ayer / LUN 22 NOV) con la cantidad de solicitudes y el Σ del día, seguido de sus
 * solicitudes. Días más recientes primero.
 */
class SolicitudesAdapter(
    items: List<SolicitudItem>,
    private val onClick: (SolicitudItem) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Fila {
        data class Dia(val titulo: String, val cantidad: Int, val total: Double) : Fila()
        data class Solicitud(val item: SolicitudItem) : Fila()
    }

    private val fmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
    private val filas: List<Fila> = agrupar(items)

    class DiaVH(view: View) : RecyclerView.ViewHolder(view) {
        val titulo: TextView = view.findViewById(R.id.tvDiaTitulo)
        val conteo: TextView = view.findViewById(R.id.tvDiaConteo)
        val total: TextView = view.findViewById(R.id.tvDiaTotal)
    }

    override fun getItemViewType(position: Int) = if (filas[position] is Fila.Dia) TIPO_DIA else TIPO_SOLICITUD

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TIPO_DIA) DiaVH(inflater.inflate(R.layout.item_reporte_dia, parent, false))
        else TarjetaEstado(inflater.inflate(R.layout.item_tarjeta_estado, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val fila = filas[position]) {
            is Fila.Dia -> {
                holder as DiaVH
                holder.titulo.text = fila.titulo
                holder.conteo.text = conteoSolicitudes(fila.cantidad)
                holder.total.text = "Σ C$ ${fmt.format(fila.total)}"
                holder.itemView.contentDescription =
                    "${fila.titulo}, ${holder.conteo.text}, total C$ ${fmt.format(fila.total)}"
            }
            is Fila.Solicitud -> bindSolicitud(holder as TarjetaEstado, fila.item)
        }
    }

    /**
     * Cliente (hasta 2 líneas, sin cortar el nombre) y n.º de solicitud arriba; en medio
     * límite actual → límite solicitado; abajo fecha/hora y cuánto sube el límite.
     * La justificación (motivo) puede ser larga: se ve al abrir la solicitud, no en la lista.
     */
    private fun bindSolicitud(holder: TarjetaEstado, item: SolicitudItem) {
        val nuevo = monto(item.monto)
        val actual = monto(item.limiteActual)

        val chip = when (estadoDe(item.estado)) {
            Estado.APROBADA -> TarjetaEstado.chip("Aprobada", TarjetaEstado.ACTIVO)
            Estado.RECHAZADA -> TarjetaEstado.chip("Rechazada", TarjetaEstado.CANCELADO)
            Estado.PENDIENTE -> TarjetaEstado.chip("Pendiente", TarjetaEstado.PENDIENTE)
        }
        val fecha = FechasRango.diaDe(item.fecha)?.let { FechasRango.FECHA_CORTA.format(it) } ?: item.fecha.trim()
        val pie = listOfNotNull(fecha.takeIf { it.isNotBlank() }, horaDe(item.fecha)).joinToString(" · ")

        // Lo que sube el límite; si no hay límite actual, se muestra el monto solicitado
        val exceso = nuevo - actual
        val (montoTexto, colorMonto) = if (actual > 0 && exceso > 0)
            "+C$ ${fmt.format(exceso)}" to R.color.umk_success
        else "C$ ${fmt.format(nuevo)}" to R.color.umk_ink

        holder.llenar(
            iconoRes = R.drawable.ic_arrow_up,
            titulo = item.cliente.ifEmpty { "Cliente" },
            subtitulo = listOfNotNull(
                item.id.takeIf { it.isNotBlank() }?.let { "#$it" },
                item.codCliente.takeIf { it.isNotBlank() }?.let { "Cód. $it" }
            ).joinToString(" · "),
            lineasTitulo = 2,
            chip = chip,
            pie = pie,
            monto = montoTexto,
            colorMonto = colorMonto,
            conReloj = pie.isNotBlank(),
            flujo = TarjetaEstado.Flujo(
                origenEtiqueta = "Límite",
                origen = "C$ ${fmt.format(actual)}",
                destinoEtiqueta = "Nuevo",
                destino = "C$ ${fmt.format(nuevo)}"
            )
        )
        holder.card.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = filas.size

    // ── Agrupación ───────────────────────────────────────────────────────────

    private fun agrupar(items: List<SolicitudItem>): List<Fila> {
        val salida = mutableListOf<Fila>()
        for ((dia, grupo) in FechasRango.agruparPorDia(items) { it.fecha }) {
            salida += Fila.Dia(FechasRango.tituloDia(dia), grupo.size, grupo.sumOf { monto(it.monto) })
            grupo.forEach { salida += Fila.Solicitud(it) }
        }
        return salida
    }

    enum class Estado { APROBADA, PENDIENTE, RECHAZADA }

    companion object {
        private const val TIPO_DIA = 0
        private const val TIPO_SOLICITUD = 1

        private val HORA = Regex("""\s(\d{1,2}):(\d{2})""")

        /** Misma clasificación en la lista y en la línea de resumen de la Activity. */
        fun estadoDe(raw: String): Estado = when {
            raw.contains("Aprob", ignoreCase = true) -> Estado.APROBADA
            raw.contains("Rechaz", ignoreCase = true) -> Estado.RECHAZADA
            else -> Estado.PENDIENTE
        }

        fun monto(raw: String) = raw.replace(",", "").trim().toDoubleOrNull() ?: 0.0

        fun conteoSolicitudes(n: Int) = "$n solicitud${if (n == 1) "" else "es"}"

        /** "HH:mm" de un texto "yyyy-MM-dd HH:mm:ss"; null si no trae hora. */
        fun horaDe(raw: String): String? =
            HORA.find(raw.trim())?.let { "${it.groupValues[1].padStart(2, '0')}:${it.groupValues[2]}" }
    }
}
