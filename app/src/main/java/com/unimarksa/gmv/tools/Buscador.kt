package com.unimarksa.gmv.tools

import java.text.Normalizer

/** Búsqueda en memoria sin tildes ni mayúsculas; las palabras pueden ir en cualquier orden. */
class Buscador<T>(items: List<T>, texto: (T) -> String) {

    // Se normaliza una sola vez, al cargar: escribir solo compara
    private val indice = items.map { it to normalizar(texto(it)) }

    fun buscar(consulta: String): List<T> {
        val palabras = normalizar(consulta).split(" ").filter { it.isNotEmpty() }
        return indice.filter { (_, t) -> palabras.all { it in t } }.map { it.first }
    }

    companion object {
        private val TILDES = Regex("\\p{Mn}+")

        fun normalizar(s: String): String =
            Normalizer.normalize(s.trim().lowercase(), Normalizer.Form.NFD).replace(TILDES, "")
    }
}
