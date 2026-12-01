package com.example.pulsehome.data

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

// Pruebas del contador de escrituras guardadas en el celular a la espera de conexión.
class EscriturasPendientesTest {

    @Before fun empezarEnCero() {
        while (EscriturasPendientes.cantidad.value > 0) EscriturasPendientes.restar()
    }

    @Test fun sumaYRestaUnaPorUna() {
        EscriturasPendientes.sumar()
        EscriturasPendientes.sumar()
        assertEquals(2, EscriturasPendientes.cantidad.value)
        EscriturasPendientes.restar()
        assertEquals(1, EscriturasPendientes.cantidad.value)
    }

    @Test fun nuncaBajaDeCero() {
        EscriturasPendientes.restar()
        EscriturasPendientes.restar()
        assertEquals(0, EscriturasPendientes.cantidad.value)
    }
}
