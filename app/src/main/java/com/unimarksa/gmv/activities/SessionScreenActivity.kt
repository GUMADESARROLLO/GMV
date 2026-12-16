package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.SessionManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class SessionScreenActivity : AppCompatActivity() {

    companion object {
        /** true = se abrió encima de una pantalla al volver de segundo plano: al verificar se cierra y se regresa a ella. */
        const val EXTRA_DESBLOQUEO = "desbloqueo"
    }

    private val modoDesbloqueo by lazy { intent.getBooleanExtra(EXTRA_DESBLOQUEO, false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_screen)

        // Atrás no debe saltarse el bloqueo: manda la app a segundo plano
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { moveTaskToBack(true) }
        })

        // Arriba blanco (íconos oscuros), abajo la franja azul rey continúa en la barra de navegación
        window.statusBarColor = ContextCompat.getColor(this, R.color.umk_paper)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.umk_royal)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = false
        }

        val fullName = SessionManager.getFullName()
        val initial = fullName.firstOrNull()?.uppercaseChar()?.toString() ?: "U"
        val firstName = fullName.split(" ").firstOrNull() ?: ""

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when {
            hour < 12 -> "Buenos días"
            hour < 18 -> "Buenas tardes"
            else -> "Buenas noches"
        }

        findViewById<TextView>(R.id.txtGreeting).text = greeting
        findViewById<TextView>(R.id.tvAvatar).text = initial
        findViewById<TextView>(R.id.txtWelcome).text = "¡Bienvenido $firstName!"

        findViewById<View>(R.id.cardSession).setOnClickListener {
            verificarBiometrico()
        }

        findViewById<View>(R.id.txtOtherUser).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Cambiar usuario")
                .setMessage("Se cerrará la sesión actual")
                .setPositiveButton("Cerrar sesión") { _, _ ->
                    com.unimarksa.gmv.notificaciones.NotificacionesWorker.cancelar(this)
                    SessionManager.logout()
                    startActivity(Intent(this, LoginActivity::class.java))
                    finishAffinity()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    /**
     * Huella/rostro, o el PIN/patrón/contraseña del teléfono como alternativa.
     * Si el teléfono no tiene ningún bloqueo configurado, se pide la contraseña de GMV
     * (antes entraba directo sin verificar nada).
     */
    private fun verificarBiometrico() {
        // BIOMETRIC_STRONG | DEVICE_CREDENTIAL no está soportado en Android 9-10
        val autenticadores = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R)
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        else
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

        if (BiometricManager.from(this).canAuthenticate(autenticadores) != BiometricManager.BIOMETRIC_SUCCESS) {
            pedirContrasena()
            return
        }

        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    entrar()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val cancelado = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    if (!cancelado) Toast.makeText(this@SessionScreenActivity, errString, Toast.LENGTH_SHORT).show()
                }
            })

        // Con DEVICE_CREDENTIAL el sistema pone su propio botón "Usar PIN"; no se define botón negativo
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Desbloquear GMV")
            .setSubtitle("Usa tu huella, rostro o el bloqueo del teléfono")
            .setAllowedAuthenticators(autenticadores)
            .build()

        prompt.authenticate(promptInfo)
    }

    /** Teléfono sin huella ni bloqueo de pantalla: se verifica con la contraseña de GMV. */
    private fun pedirContrasena() {
        val guardada = SessionManager.getPassword()
        if (guardada.isBlank()) { entrar(); return } // sesión vieja sin contraseña guardada

        val campo = com.google.android.material.textfield.TextInputEditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Contraseña"
        }
        val contenedor = com.google.android.material.textfield.TextInputLayout(this).apply {
            endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_PASSWORD_TOGGLE
            val p = (20 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, 0)
            addView(campo)
        }
        val dialogo = MaterialAlertDialogBuilder(this)
            .setTitle("Confirma tu contraseña")
            .setMessage("Este teléfono no tiene huella ni bloqueo de pantalla configurado.")
            .setView(contenedor)
            .setPositiveButton("Entrar", null)
            .setNegativeButton("Cancelar", null)
            .show()
        dialogo.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (campo.text?.toString() == guardada) {
                dialogo.dismiss()
                entrar()
            } else {
                contenedor.error = "Contraseña incorrecta"
            }
        }
    }

    private fun entrar() {
        com.unimarksa.gmv.tools.BloqueoSesion.desbloqueada()
        if (modoDesbloqueo) {
            // Regresa a la pantalla donde estaba
            finish()
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            irAlDashboard()
        }
    }

    private fun irAlDashboard() {
        startActivity(Intent(this, DashboardActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }
}
