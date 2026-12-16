package com.unimarksa.gmv.tools

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.unimarksa.gmv.activities.LoginActivity
import com.unimarksa.gmv.activities.SessionScreenActivity
import com.unimarksa.gmv.activities.SplashActivity

/**
 * Bloqueo de la app con período de gracia.
 *
 * Cuando la última pantalla de la app pasa a segundo plano se guarda la hora de salida
 * (en SharedPreferences, para que también cuente si el sistema o el usuario cierran la app).
 * Al volver:
 *  - menos de [GRACIA_MS] fuera → entra directo, sin verificación;
 *  - más tiempo → se muestra la pantalla de bloqueo (SessionScreenActivity).
 *
 * Sirve tanto al abrir en frío (SplashActivity consulta [requiereVerificacion]) como al
 * regresar desde recientes con la app aún viva ([onActivityStarted]).
 */
object BloqueoSesion : Application.ActivityLifecycleCallbacks {

    const val GRACIA_MS = 30_000L

    private const val PREFS = "gmv_bloqueo"
    private const val KEY_SALIDA = "salida"

    private lateinit var prefs: android.content.SharedPreferences
    private var visibles = 0

    /** Pantallas que nunca disparan el bloqueo (son la entrada o el bloqueo mismo). */
    private val exentas: Set<Class<*>> = setOf(
        SplashActivity::class.java, SessionScreenActivity::class.java, LoginActivity::class.java
    )

    fun init(app: Application) {
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        app.registerActivityLifecycleCallbacks(this)
    }

    /** true si pasó el período de gracia desde que la app salió de pantalla (o nunca salió registrada). */
    fun requiereVerificacion(): Boolean {
        val salida = prefs.getLong(KEY_SALIDA, 0L)
        if (salida == 0L) return true
        val fuera = System.currentTimeMillis() - salida
        return fuera < 0 || fuera >= GRACIA_MS // reloj cambiado hacia atrás → verificar
    }

    /** Tras verificar (o iniciar sesión): no volver a pedirlo hasta la próxima salida. */
    fun desbloqueada() {
        prefs.edit().remove(KEY_SALIDA).apply()
    }

    override fun onActivityStarted(activity: Activity) {
        visibles++
        if (visibles != 1) return // solo al volver de segundo plano
        if (activity.javaClass in exentas) return
        if (!SessionManager.isLoggedIn()) return
        // Volvió con la app viva: si nunca salió (salida = 0) no hay nada que verificar
        if (prefs.getLong(KEY_SALIDA, 0L) == 0L) return
        if (requiereVerificacion()) {
            activity.startActivity(
                Intent(activity, SessionScreenActivity::class.java)
                    .putExtra(SessionScreenActivity.EXTRA_DESBLOQUEO, true)
            )
            activity.overridePendingTransition(0, 0)
        } else {
            desbloqueada()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        visibles = (visibles - 1).coerceAtLeast(0)
        // Al bloquearse la pantalla de bloqueo misma no se reinicia el conteo
        if (visibles == 0 && activity.javaClass != SessionScreenActivity::class.java && SessionManager.isLoggedIn()) {
            prefs.edit().putLong(KEY_SALIDA, System.currentTimeMillis()).apply()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
