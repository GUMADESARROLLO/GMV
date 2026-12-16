package com.unimarksa.gmv

import android.app.Application
import com.unimarksa.gmv.tools.BloqueoSesion
import com.unimarksa.gmv.tools.SessionManager

/** Inicializa lo que debe existir antes de cualquier pantalla: sesión y bloqueo por inactividad. */
class GmvApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SessionManager.init(this)
        BloqueoSesion.init(this)
    }
}
