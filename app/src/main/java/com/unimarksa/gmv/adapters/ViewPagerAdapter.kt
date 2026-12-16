package com.unimarksa.gmv.adapters

import android.util.SparseArray
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentPagerAdapter
import com.unimarksa.gmv.fragments.ArticulosFragment
import com.unimarksa.gmv.fragments.ClientesFragment
import com.unimarksa.gmv.fragments.PerfilFragment

class ViewPagerAdapter(fm: FragmentManager)
    : FragmentPagerAdapter(fm, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT) {

    /**
     * Fragments realmente mostrados. getItem() solo se llama la primera vez: si Android
     * recrea la Activity, el FragmentManager restaura los suyos y una lista propia quedaría
     * con copias que nunca se muestran (la búsqueda iba a un fragment fantasma).
     */
    private val activos = SparseArray<Fragment>()

    override fun getItem(position: Int): Fragment = when (position) {
        0 -> ArticulosFragment()
        1 -> ClientesFragment()
        else -> PerfilFragment()
    }

    override fun getCount(): Int = 3

    override fun instantiateItem(container: ViewGroup, position: Int): Any {
        val f = super.instantiateItem(container, position) as Fragment
        activos.put(position, f)
        return f
    }

    override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
        activos.remove(position)
        super.destroyItem(container, position, obj)
    }

    /** Fragment en pantalla para esa pestaña, o null si aún no se creó. */
    fun fragmentEn(position: Int): Fragment? = activos.get(position)
}
