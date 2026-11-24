package com.unimarksa.gmv.widget

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.unimarksa.gmv.R

/** Alimenta el AdapterViewFlipper del widget con las promociones guardadas (una vista por promo). */
class PromocionesWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Fabrica(applicationContext)

    private class Fabrica(private val ctx: Context) : RemoteViewsFactory {
        private var promos: List<PromocionesRepositorio.Promo> = emptyList()

        override fun onCreate() {}
        override fun onDataSetChanged() {
            promos = PromocionesRepositorio.leer(ctx).promos
        }
        override fun onDestroy() { promos = emptyList() }
        override fun getCount() = promos.size
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = true
        override fun getLoadingView(): RemoteViews? = null

        override fun getViewAt(position: Int): RemoteViews {
            val p = promos.getOrNull(position)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_promocion_item)
            if (p == null) return rv

            rv.setTextViewText(R.id.tv_promo_titulo, p.titulo)
            rv.setTextViewText(R.id.tv_promo_descripcion, p.descripcion)
            rv.setViewVisibility(R.id.tv_promo_descripcion, if (p.descripcion.isBlank()) View.GONE else View.VISIBLE)
            rv.setTextViewText(R.id.tv_promo_vigencia, if (p.fechaFinal.isNotBlank()) "Hasta ${p.fechaFinal}" else "Solo hoy")
            rv.setTextViewText(R.id.tv_promo_posicion,
                "${position + 1}/${promos.size}")
            rv.setViewVisibility(R.id.tv_promo_posicion, if (promos.size > 1) View.VISIBLE else View.GONE)
            rv.setContentDescription(R.id.lyt_promo_item,
                listOf(p.titulo, p.descripcion, if (p.fechaFinal.isNotBlank()) "hasta ${p.fechaFinal}" else "")
                    .filter { it.isNotBlank() }.joinToString(". "))

            // RGB_565: la mitad de memoria; cada vista viaja al launcher por IPC (límite ~1 MB)
            val bmp = if (p.imagen.isNotBlank()) runCatching {
                val opc = BitmapFactory.Options().apply {
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    // Tope de seguridad para imágenes guardadas por versiones anteriores (más grandes)
                    val lim = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(p.imagen, lim)
                    var m = 1
                    while (lim.outWidth / m > 480 || lim.outHeight / m > 480) m *= 2
                    inSampleSize = m
                }
                BitmapFactory.decodeFile(p.imagen, opc)
            }.getOrNull() else null
            // Sin imagen: queda visible el degradado de marca del fondo
            if (bmp != null) rv.setImageViewBitmap(R.id.iv_promo, bmp)
            else rv.setImageViewResource(R.id.iv_promo, android.R.color.transparent)

            rv.setOnClickFillInIntent(
                R.id.lyt_promo_item,
                Intent().putExtra(PromocionesWidget.EXTRA_ARTICULO, p.articulo)
            )
            return rv
        }
    }
}
