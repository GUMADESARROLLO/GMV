package com.unimarksa.gmv.tools

import android.widget.ImageView
import com.squareup.picasso.Callback
import com.squareup.picasso.Picasso
import com.unimarksa.gmv.R

/** Foto a todo el alto de la tarjeta de un artículo (listas de Artículos y detalle de factura). */
object FotoProducto {

    /** La foto llena su columna; el dibujo de "sin foto" se ve completo, sin recortar. */
    fun cargar(destino: ImageView, url: String?) {
        destino.scaleType = ImageView.ScaleType.CENTER_INSIDE
        Picasso.get()
            .load(url)
            .placeholder(R.drawable.img_empty_history)
            .resize(450, 450)
            .onlyScaleDown()
            .centerInside()
            .into(destino, object : Callback.EmptyCallback() {
                override fun onSuccess() {
                    destino.scaleType = ImageView.ScaleType.CENTER_CROP
                }
            })
    }
}
