package com.example.pulsehome.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Pruebas de la lista de dominios autorizados para el registro.
class DominioPermitidoTest {

    @Test
    fun aceptaDominiosComunes() {
        assertTrue(esDominioPermitido("nico@gmail.com"))
        assertTrue(esDominioPermitido("nico@outlook.cl"))
        assertTrue(esDominioPermitido("nico@pulsehome.cl"))
    }

    @Test
    fun noDistingueMayusculasNiEspacios() {
        assertTrue(esDominioPermitido("  Nico@GMAIL.com "))
    }

    @Test
    fun rechazaDominiosFueraDeLaLista() {
        assertFalse(esDominioPermitido("djdjdj@djdndj.cl"))
        assertFalse(esDominioPermitido("nico@gmail.com.falso.cl"))
        assertFalse(esDominioPermitido("sin-arroba"))
    }

    @Test
    fun errorDominioDevuelveMensajeSoloSiNoEstaPermitido() {
        assertNull(errorDominio("nico@gmail.com"))
        assertNotNull(errorDominio("djdjdj@djdndj.cl"))
    }
}
