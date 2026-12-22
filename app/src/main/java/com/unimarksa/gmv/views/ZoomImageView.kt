package com.unimarksa.gmv.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs

/**
 * Imagen con zoom: pellizcar (1×–4×), doble toque para acercar/alejar en el punto tocado y arrastrar
 * para mover cuando está ampliada. Sin zoom, arrastrar hacia abajo (o arriba) la cierra: la imagen
 * sigue al dedo 1:1 y al soltar decide por distancia o velocidad.
 */
class ZoomImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    /** Progreso del arrastre para cerrar (0 = en su lugar, 1 = umbral). Sirve para atenuar el fondo. */
    var onArrastre: ((Float) -> Unit)? = null
    var onCerrar: (() -> Unit)? = null
    var onToque: (() -> Unit)? = null

    private val base = Matrix()
    private val actual = Matrix()
    private val valores = FloatArray(9)
    private var escala = 1f
    private var arrastrandoCierre = false
    private var velocidad: VelocityTracker? = null
    private var animador: ValueAnimator? = null

    private val animar get() = ValueAnimator.areAnimatorsEnabled()

    init {
        scaleType = ScaleType.MATRIX
    }

    private val pellizco = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val nueva = (escala * d.scaleFactor).coerceIn(MIN, MAX)
            val factor = nueva / escala
            escala = nueva
            actual.postScale(factor, factor, d.focusX, d.focusY)
            ajustarBordes()
            return true
        }
    })

    private val gestos = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            onToque?.invoke(); return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val destino = if (escala > 1.05f) MIN else DOBLE_TOQUE
            animarEscala(destino, e.x, e.y)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (pellizco.isInProgress) return false
            if (escala > 1.01f) {
                actual.postTranslate(-dx, -dy)
                ajustarBordes()
            } else if (arrastrandoCierre || abs(dy) > abs(dx)) {
                arrastrandoCierre = true
                translationY -= dy
                onArrastre?.invoke((abs(translationY) / umbralCierre()).coerceIn(0f, 1f))
            }
            return true
        }
    })

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        recalcularBase()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recalcularBase()
    }

    /** Ajusta la imagen centrada a la pantalla y reinicia el zoom. */
    private fun recalcularBase() {
        val d = drawable ?: return
        if (width == 0 || height == 0 || d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return
        base.setRectToRect(
            RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()),
            Matrix.ScaleToFit.CENTER
        )
        actual.reset()
        escala = 1f
        aplicar()
    }

    private fun aplicar() {
        val m = Matrix(base); m.postConcat(actual)
        imageMatrix = m
    }

    /** Evita que la imagen ampliada deje bordes vacíos; si es más chica que la pantalla, la centra. */
    private fun ajustarBordes() {
        val d = drawable ?: return aplicar()
        val m = Matrix(base); m.postConcat(actual)
        val r = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        m.mapRect(r)
        var dx = 0f; var dy = 0f
        if (r.width() <= width) dx = (width - r.width()) / 2f - r.left
        else if (r.left > 0) dx = -r.left
        else if (r.right < width) dx = width - r.right
        if (r.height() <= height) dy = (height - r.height()) / 2f - r.top
        else if (r.top > 0) dy = -r.top
        else if (r.bottom < height) dy = height - r.bottom
        actual.postTranslate(dx, dy)
        aplicar()
    }

    private fun animarEscala(destino: Float, fx: Float, fy: Float) {
        animador?.cancel()
        if (!animar) {
            val f = destino / escala; escala = destino
            actual.postScale(f, f, fx, fy); ajustarBordes(); return
        }
        // Parte del valor actual en pantalla, así se puede interrumpir con otro gesto
        animador = ValueAnimator.ofFloat(escala, destino).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val v = it.animatedValue as Float
                val f = v / escala; escala = v
                actual.postScale(f, f, fx, fy); ajustarBordes()
            }
            start()
        }
    }

    private fun umbralCierre() = height * 0.18f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            animador?.cancel()
            animate().cancel()
            velocidad?.recycle(); velocidad = VelocityTracker.obtain()
        }
        velocidad?.addMovement(event)
        pellizco.onTouchEvent(event)
        gestos.onTouchEvent(event)

        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (arrastrandoCierre) soltarCierre()
            arrastrandoCierre = false
            velocidad?.recycle(); velocidad = null
        }
        return true
    }

    /** Decide por distancia o por velocidad (un tirón corto también cierra). */
    private fun soltarCierre() {
        velocidad?.computeCurrentVelocity(1000)
        val vy = velocidad?.yVelocity ?: 0f
        val cerrar = abs(translationY) > umbralCierre() || (abs(vy) > 1800f && vy * translationY > 0)
        if (cerrar) {
            onCerrar?.invoke()
        } else if (animar) {
            animate().translationY(0f).setDuration(200).setInterpolator(DecelerateInterpolator())
                .setUpdateListener { onArrastre?.invoke((abs(translationY) / umbralCierre()).coerceIn(0f, 1f)) }
                .start()
        } else {
            translationY = 0f; onArrastre?.invoke(0f)
        }
    }

    private companion object {
        const val MIN = 1f
        const val MAX = 4f
        const val DOBLE_TOQUE = 2.5f
    }
}
