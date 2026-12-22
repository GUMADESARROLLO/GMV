package com.unimarksa.gmv.models

/**
 * Comisión del mes (SAC: api/getcomision/{ruta}/{mes}/{año}).
 * Las listas 80/20 son los grupos de artículos con factor de comisión propio.
 */
data class ListaComision(
    /** SKUs (en el total: ítems facturados) */
    val skus: String,
    val venta: Double,
    /** Factor de comisión tal como llega ("2", "-" si no aplica) */
    val factor: String,
    val comision: Double,
    val notasCredito: Double
)

data class ItemComision(
    val lista80: ListaComision,
    val lista20: ListaComision,
    val total: ListaComision,
    /** Comisión por ventas (80 + 20, ya con notas de crédito) */
    val comisionVentas: Double,
    /** Bono por cobertura de clientes */
    val bonoCobertura: Double,
    val pctCobertura: Double,
    val clientesPromedio: Double,
    val clientesMeta: Double,
    val clientesFacturados: Double,
    val salarioBase: Double,
    /** Total a recibir: salario + comisiones + bonos */
    val totalCompensacion: Double,
    /** % de cumplimiento promedio de los artículos 80/20 */
    val cumplimiento: Double
)

/** Artículo de las listas 80/20 con su meta y venta del mes (SAC: api/getHistoryItems). */
data class ItemArticuloComision(
    val codigo: String,
    val descripcion: String,
    /** "80" o "20" */
    val lista: String,
    val metaUnd: Double,
    val ventaUnd: Double,
    val ventaValor: Double,
    val clientes: Int,
    val cumple: Double,
    val cumplio: Boolean
) {
    /** Unidades por vender para la meta; 0 si ya cumplió o no tiene meta. */
    val faltanUnd: Double get() = if (cumplio) 0.0 else (metaUnd - ventaUnd).coerceAtLeast(0.0)
}
