package com.unimarksa.gmv.tools

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.unimarksa.gmv.R

/**
 * Estado de una lista sin filas (include_estado_lista): cargando, vacía, sin resultados o error.
 * [lista] se oculta mientras el estado está visible.
 */
class EstadoLista(private val raiz: View, private val lista: View, alReintentar: () -> Unit) {

    private val progreso: View = raiz.findViewById(R.id.progreso_estado)
    private val icono: ImageView = raiz.findViewById(R.id.iv_estado)
    private val titulo: TextView = raiz.findViewById(R.id.tv_estado_titulo)
    private val detalle: TextView = raiz.findViewById(R.id.tv_estado_detalle)
    private val boton: View = raiz.findViewById(R.id.btn_estado)

    init { boton.setOnClickListener { alReintentar() } }

    fun mostrarLista() {
        raiz.visibility = View.GONE
        lista.visibility = View.VISIBLE
    }

    fun cargando(texto: String) = pintar(null, texto, "", false)

    fun sinConexion(texto: String) =
        pintar(R.drawable.ic_cloud, texto, "Revisa tu conexión e intenta de nuevo.", true)

    fun vacia(texto: String, explicacion: String) = pintar(R.drawable.ic_inventory, texto, explicacion, true)

    fun sinResultados(consulta: String) =
        pintar(R.drawable.ic_search, "Sin resultados", "Nada coincide con “$consulta”. Prueba con otro nombre o código.", false)

    private fun pintar(@DrawableRes img: Int?, t: String, d: String, reintentar: Boolean) {
        lista.visibility = View.GONE
        raiz.visibility = View.VISIBLE
        progreso.visibility = if (img == null) View.VISIBLE else View.GONE
        icono.visibility = if (img == null) View.GONE else View.VISIBLE
        img?.let { icono.setImageResource(it) }
        titulo.text = t
        detalle.text = d
        detalle.visibility = if (d.isEmpty()) View.GONE else View.VISIBLE
        boton.visibility = if (reintentar) View.VISIBLE else View.GONE
    }
}
