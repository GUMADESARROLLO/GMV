package com.unimarksa.gmv.models

import java.io.Serializable

data class ItemProducto(
    val nombre: String,
    val sku: String,
    val codArticulo: String,
    val cantidad: String,
    val und: String? = null,
    val precio: String,
    val oferta: String? = null,
    val bonificado: String? = null,
    val imagenUrl: String? = null,
    val imagenResource: Int? = null,
    /** Vencimiento dd/MM/yyyy; "" si no tiene fecha; null si la API indica no mostrarlo. */
    val vencimiento: String? = null,
    /** Días para vencer calculados por la API (negativo = ya venció); null si no los envía. */
    val diasVencimiento: Int? = null,
    /** Texto ya armado por la API: "Venc. 03/2028 · 423 días · 14.1 meses"; "" si no lo envía. */
    val textoVencimiento: String = ""
) : Serializable
