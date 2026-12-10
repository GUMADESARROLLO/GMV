package com.unimarksa.gmv.models

import java.io.Serializable

data class ItemCliente(
    val nombre: String,
    val codCliente: String,
    val telefono: String,
    val direccion: String,
    val disponible: String = "",
    val saldo: String = "",
    val limite: String = "",
    val moroso: String = "N",
    val condPago: String = "",
    /** % de descuento sobre el total de la factura al pagarla de contado. */
    val descContado: Double = 0.0,
    /** % de descuento sobre el total de la factura al cancelarla. */
    val descCancelacion: Double = 0.0,
    val badge: Int = 0,
    val avatarBgColor: Int = 0
) : Serializable
