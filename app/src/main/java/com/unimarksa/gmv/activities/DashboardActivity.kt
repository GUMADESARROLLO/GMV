package com.unimarksa.gmv.activities

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.ViewPager
import com.unimarksa.gmv.R
import com.unimarksa.gmv.tools.BarrasSistema
import com.unimarksa.gmv.adapters.ViewPagerAdapter
import com.unimarksa.gmv.tools.CartManager
import com.unimarksa.gmv.tools.Searchable
import com.unimarksa.gmv.tools.SessionManager

class DashboardActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager
    private lateinit var toolbar: androidx.appcompat.widget.Toolbar
    private lateinit var lytSearchMode: View
    private lateinit var etToolbarSearch: EditText
    private lateinit var btnSearchClear: ImageButton
    private lateinit var floatingNav: View
    private var isSearchOpen = false
    private var isNavHidden = false
    private var currentScrollListener: RecyclerView.OnScrollListener? = null
    private var currentScrollableView: View? = null
    private var menuCartItem: MenuItem? = null

    // Android 13+: los avisos de ntfy necesitan el permiso de notificaciones
    private val pedirPermisoNotificaciones =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        SessionManager.init(this)
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val coordinatorLayout = findViewById<View>(R.id.tab_coordinator_layout)
        ViewCompat.setOnApplyWindowInsetsListener(coordinatorLayout) { v, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            v.setPadding(statusBar.left, statusBar.top, statusBar.right, 0)
            insets
        }

        BarrasSistema.aplicar(this, R.color.umk_navy)


        viewPager = findViewById(R.id.viewpager)
        viewPager.adapter = ViewPagerAdapter(supportFragmentManager)

        toolbar = findViewById(R.id.toolbar)
        toolbar.setTitleTextColor(android.graphics.Color.WHITE)
        toolbar.title = getTabTitle(0)
        setSupportActionBar(toolbar)
        lytSearchMode = findViewById(R.id.lyt_search_mode)
        etToolbarSearch = findViewById(R.id.et_toolbar_search)
        btnSearchClear = findViewById(R.id.btn_search_clear)

        floatingNav = findViewById(R.id.floating_nav)

        val navArticulos = findViewById<android.widget.LinearLayout>(R.id.nav_articulos)
        val navClientes = findViewById<android.widget.LinearLayout>(R.id.nav_clientes)
        val navPerfil = findViewById<android.widget.LinearLayout>(R.id.nav_perfil)
        val ivArticulos = findViewById<android.widget.ImageView>(R.id.iv_nav_articulos)
        val ivClientes = findViewById<android.widget.ImageView>(R.id.iv_nav_clientes)
        val ivPerfil = findViewById<android.widget.ImageView>(R.id.iv_nav_perfil)
        val tvArticulos = findViewById<android.widget.TextView>(R.id.tv_nav_articulos_title)
        val tvClientes = findViewById<android.widget.TextView>(R.id.tv_nav_clientes_title)
        val tvPerfil = findViewById<android.widget.TextView>(R.id.tv_nav_perfil_title)

        val activeTextColor = ContextCompat.getColor(this, R.color.umk_paper)
        val inactiveColor = ContextCompat.getColor(this, R.color.nav_texto_inactivo)
        val btnBuscar = findViewById<View>(R.id.btn_nav_buscar)
        btnBuscar.setOnClickListener { if (!isSearchOpen) openSearch() }

        val tabs = listOf(navArticulos, navClientes, navPerfil)
        val iconViews = listOf(ivArticulos, ivClientes, ivPerfil)
        val textViews = listOf(tvArticulos, tvClientes, tvPerfil)
        val raiz = findViewById<android.view.ViewGroup>(R.id.main_content)
        var primeraVez = true

        // Estilo isla oscura: la activa lleva píldora + ícono; las demás solo la etiqueta.
        // El ancho de las pestañas y del botón de búsqueda cambia con una transición corta.
        fun setActive(tab: Int) {
            if (!primeraVez && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                android.transition.TransitionManager.beginDelayedTransition(
                    raiz,
                    android.transition.AutoTransition().setDuration(200)
                        .excludeTarget(R.id.tab_coordinator_layout, true)
                        .excludeChildren(R.id.tab_coordinator_layout, true)
                )
            }
            primeraVez = false
            tabs.forEachIndexed { i, tabLayout ->
                val isActive = i == tab
                tabLayout.isSelected = isActive
                iconViews[i].visibility = if (isActive) View.VISIBLE else View.GONE
                textViews[i].setTextColor(if (isActive) activeTextColor else inactiveColor)
            }
            // Perfil no filtra nada: sin botón de búsqueda
            btnBuscar.visibility = if (tab == 2) View.GONE else View.VISIBLE
            if (!isSearchOpen) toolbar.title = getTabTitle(tab)
        }

        navArticulos.setOnClickListener { viewPager.currentItem = 0 }
        navClientes.setOnClickListener { viewPager.currentItem = 1 }
        navPerfil.setOnClickListener { viewPager.currentItem = 2 }

        viewPager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
            override fun onPageSelected(position: Int) {
                setActive(position)
                if (isSearchOpen) closeSearch()
                attachScrollBehavior(position)
            }
        })

        findViewById<ImageButton>(R.id.btn_search_back).setOnClickListener { closeSearch() }

        setupCartObserver()

        btnSearchClear.setOnClickListener {
            etToolbarSearch.setText("")
            notifySearch("")
        }

        etToolbarSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                btnSearchClear.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                notifySearch(q)
            }
        })

        setActive(0)
        attachScrollBehavior(0)

        iniciarAvisos()
    }

    /**
     * Avisos de ntfy: pide el permiso (Android 13+) y programa la consulta periódica.
     * Las sesiones abiertas antes de que el login trajera `token` lo obtienen aquí
     * repitiendo el login en silencio con las credenciales guardadas.
     */
    private fun iniciarAvisos() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            pedirPermisoNotificaciones.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        val avisos = com.unimarksa.gmv.notificaciones.NotificacionesWorker
        if (SessionManager.getNtfyToken().isNotBlank()) {
            avisos.programar(this)
            avisos.ejecutarAhora(this)
            return
        }
        val usuario = SessionManager.getUsername()
        val clave = SessionManager.getPassword()
        if (usuario.isBlank() || clave.isBlank()) return
        com.unimarksa.gmv.tools.ApiService.fetchLogin(
            usuario = usuario,
            contrasena = clave,
            onSuccess = { _, _, _, _, token ->
                if (token.isNotBlank() && !isFinishing) {
                    SessionManager.saveNtfyToken(token)
                    avisos.programar(this)
                    avisos.ejecutarAhora(this)
                }
            },
            onError = {}
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.toolbar_dashboard, menu)
        menuCartItem = menu.findItem(R.id.action_cart)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_cart -> {
                startActivity(Intent(this, CartActivity::class.java))
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun openSearch() {
        isSearchOpen = true
        toolbar.title = ""
        etToolbarSearch.hint = if (viewPager.currentItem == 1) "Buscar cliente o código" else "Buscar artículo o código"
        lytSearchMode.visibility = View.VISIBLE
        etToolbarSearch.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.showSoftInput(etToolbarSearch, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        isSearchOpen = false
        etToolbarSearch.setText("")
        lytSearchMode.visibility = View.GONE
        toolbar.title = getTabTitle(viewPager.currentItem)
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(etToolbarSearch.windowToken, 0)
        // Se limpian todas las pestañas: al cambiar de una a otra, la anterior quedaba filtrada
        val adapter = viewPager.adapter as ViewPagerAdapter
        for (i in 0 until adapter.count) (adapter.fragmentEn(i) as? Searchable)?.onSearchQuery("")
    }

    private fun attachScrollBehavior(position: Int, intentos: Int = 0) {
        currentScrollListener?.let {
            (currentScrollableView as? RecyclerView)?.removeOnScrollListener(it)
        }
        (currentScrollableView as? NestedScrollView)?.setOnScrollChangeListener(null as NestedScrollView.OnScrollChangeListener?)
        currentScrollListener = null
        currentScrollableView = null
        isNavHidden = false
        floatingNav.translationY = 0f

        val adapter = viewPager.adapter as ViewPagerAdapter
        val view = adapter.fragmentEn(position)?.view
        if (view == null) {
            // La vista aún no existe: reintentar unos pocos frames (antes reintentaba sin fin)
            if (intentos < 10) viewPager.postDelayed({ attachScrollBehavior(position, intentos + 1) }, 50)
            return
        }

        val recyclerView = view.findViewById<RecyclerView>(R.id.recycler_view)
        if (recyclerView != null) {
            val listener = object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (dy > 0) hideFloatingNav() else showFloatingNav()
                }
            }
            recyclerView.addOnScrollListener(listener)
            currentScrollListener = listener
            currentScrollableView = recyclerView
            return
        }

        val nestedScroll = view.findViewById<NestedScrollView>(R.id.nested_content)
        if (nestedScroll != null) {
            nestedScroll.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                if (scrollY > oldScrollY) hideFloatingNav() else showFloatingNav()
            }
            currentScrollableView = nestedScroll
        }
    }

    private fun showFloatingNav() {
        if (!isNavHidden) return
        isNavHidden = false
        floatingNav.animate().translationY(0f).setDuration(200).start()
    }

    private fun hideFloatingNav() {
        if (isNavHidden) return
        isNavHidden = true
        floatingNav.post {
            // Alto + margen inferior, para que no quede asomando en pantallas de alta densidad
            val margen = (floatingNav.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
            val offset = floatingNav.height + margen + (8 * resources.displayMetrics.density)
            floatingNav.animate().translationY(offset).setDuration(200).start()
        }
    }

    private fun notifySearch(query: String) {
        val adapter = viewPager.adapter as ViewPagerAdapter
        (adapter.fragmentEn(viewPager.currentItem) as? Searchable)?.onSearchQuery(query)
    }

    private fun setupCartObserver() {
        fun updateBadge(count: Int) {
            menuCartItem?.let {
                if (count > 0) {
                    it.title = "Carrito ($count)"
                } else {
                    it.title = "Carrito"
                }
            }
        }

        CartManager.cartCount.observe(this) { updateBadge(it) }
        updateBadge(CartManager.itemCount)
    }

    private fun getTabTitle(tab: Int): String = when (tab) {
        0 -> getString(R.string.label_articulos)
        1 -> getString(R.string.label_clientes)
        2 -> getString(R.string.label_perfil)
        else -> getString(R.string.app_name)
    }
}
