package com.unimarksa.gmv.data.local

/** Resumen de un carrito guardado (resultado de una consulta agregada, no es una tabla). */
data class ResumenCarrito(
    val clienteCodigo: String,
    val fechaCreacion: Long,
    val articulos: Int,
    val total: Double
)
