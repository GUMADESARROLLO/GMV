package com.unimarksa.gmv.fragments

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import com.unimarksa.gmv.BuildConfig
import com.unimarksa.gmv.R
import com.unimarksa.gmv.activities.LoginActivity
import com.unimarksa.gmv.activities.MedicalDashboardActivity
import com.unimarksa.gmv.activities.OrdenesClienteActivity
import com.unimarksa.gmv.activities.RecibosActivity
import com.unimarksa.gmv.activities.ReporteFacturacionActivity
import com.unimarksa.gmv.activities.SellerMetricsActivity
import com.unimarksa.gmv.activities.SolicitudesActivity
import com.unimarksa.gmv.tools.Config
import com.unimarksa.gmv.tools.SessionManager

class PerfilFragment : Fragment() {

    companion object {
        private val SERVIDORES_PRODUCCION = setOf("apps.gumacorp.com", "visita.unimarksa.com")
    }

    private lateinit var nestedScroll: NestedScrollView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_perfil, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        nestedScroll = view.findViewById(R.id.nested_content)

        view.findViewById<TextView>(R.id.txt_user_address).text =
            "${SessionManager.getUsername().uppercase()} - ${SessionManager.getFullName()}"
        view.findViewById<TextView>(R.id.txt_user_email).text = SessionManager.getEmail()
        view.findViewById<TextView>(R.id.txt_user_phone).text = SessionManager.getPhone()
        view.findViewById<TextView>(R.id.nv_precio).text = "Nv. Prec. N/D"

        view.findViewById<View>(R.id.AboutUs).setOnClickListener { showDialogAbout() }
        view.findViewById<View>(R.id.Reportes).setOnClickListener {
            startActivity(Intent(requireContext(), ReporteFacturacionActivity::class.java))
        }
        view.findViewById<View>(R.id.btn_order_history).setOnClickListener {
            startActivity(Intent(requireContext(), OrdenesClienteActivity::class.java))
        }
        view.findViewById<View>(R.id.id_solicitudes).setOnClickListener {
            startActivity(Intent(requireContext(), SolicitudesActivity::class.java))
        }
        view.findViewById<View>(R.id.id_mis_stat).setOnClickListener {
            startActivity(Intent(requireContext(), SellerMetricsActivity::class.java))
        }
        view.findViewById<View>(R.id.id_mis_comisiones).setOnClickListener {
            startActivity(Intent(requireContext(), com.unimarksa.gmv.activities.ComisionActivity::class.java))
        }
        view.findViewById<View>(R.id.id_visitador_medico).setOnClickListener {
            startActivity(Intent(requireContext(), MedicalDashboardActivity::class.java))
        }
        view.findViewById<View>(R.id.btn_recibos_history).setOnClickListener {
            startActivity(Intent(requireContext(), RecibosActivity::class.java))
        }
        view.findViewById<View>(R.id.txt_user_name).setOnClickListener {
            EditarPerfilBottomSheet().show(childFragmentManager, "EditarPerfil")
        }
        view.findViewById<View>(R.id.btn_edit_user).setOnClickListener {
            com.unimarksa.gmv.notificaciones.NotificacionesWorker.cancelar(requireContext())
            SessionManager.logout()
            startActivity(Intent(requireContext(), LoginActivity::class.java))
            requireActivity().finishAffinity()
        }
    }

    private fun showDialogAbout() {
        val dialog = Dialog(requireContext())
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_about)
        dialog.setCancelable(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        dialog.findViewById<TextView>(R.id.tv_version).text =
            "Versión ${BuildConfig.VERSION_NAME}"

        // La dirección solo interesa cuando la app NO apunta a producción
        val dePruebas = listOf(Config.BASE_URL, Config.BASE_AWS, Config.VisitaMedica)
            .filter { android.net.Uri.parse(it).host !in SERVIDORES_PRODUCCION }
        dialog.findViewById<TextView>(R.id.tv_servidor_pruebas).apply {
            visibility = if (dePruebas.isEmpty()) View.GONE else View.VISIBLE
            text = "Servidor de pruebas\n${dePruebas.joinToString("\n")}"
        }

        dialog.findViewById<View>(R.id.bt_close).setOnClickListener { dialog.dismiss() }

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }
}
