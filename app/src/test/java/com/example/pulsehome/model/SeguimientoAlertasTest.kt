package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeguimientoAlertasTest {
    private val tiempos = mapOf(
        SensorVariable.GAS to 10_000L,
        SensorVariable.TEMPERATURE to 20_000L,
        SensorVariable.HUMIDITY to 20_000L
    )

    private fun lectura(t: Double = 24.0, h: Double = 45.0, g: Double = 8.0, ts: Long) = SensorReading(t, h, g, ts)

    @Test
    fun noAvisaAntesDelTiempoYAvisaUnaSolaVez() {
        val s = SeguimientoAlertas { tiempos}
        assertTrue(s.actualizar(lectura(g = 62.0, ts = 0)).isEmpty())
        assertTrue(s.actualizar(lectura(g = 62.0, ts = 9_000)).isEmpty())
        val aviso = s.actualizar(lectura(g = 62.0, ts = 10_000))
        assertEquals(listOf(SensorVariable.GAS), aviso.map { it.variable })
        assertTrue(s.actualizar(lectura(g = 62.0, ts = 13_000)).isEmpty())
    }

    @Test
    fun unaLecturaAisladaNoAvisa() {
        val s = SeguimientoAlertas { tiempos}
        s.actualizar(lectura(g = 62.0, ts = 0))
        s.actualizar(lectura(g = 8.0, ts = 3_000)) // volvió a la normalidad: la cuenta parte de cero
        assertTrue(s.actualizar(lectura(g = 62.0, ts = 12_000)).isEmpty())
        assertTrue(s.actualizar(lectura(g = 62.0, ts = 20_000)).isEmpty())
        assertEquals(1, s.actualizar(lectura(g = 62.0, ts = 22_000)).size)
    }

    @Test
    fun nodoDesconectadoReiniciaLaCuenta() {
        val s = SeguimientoAlertas { tiempos}
        s.actualizar(lectura(t = 35.0, ts = 0))
        s.actualizar(null)
        assertTrue(s.actualizar(lectura(t = 35.0, ts = 25_000)).isEmpty())
    }

    @Test
    fun temperaturaCriticaAvisaAlInstanteYUnaVez() {
        val s = SeguimientoAlertas { tiempos }
        val aviso = s.actualizar(lectura(t = 58.0, ts = 0))
        assertEquals(1, aviso.size)
        assertTrue(aviso.first().critica)
        assertTrue(s.actualizar(lectura(t = 58.0, ts = 25_000)).isEmpty())
    }

    @Test
    fun esperaCeroAvisaDeInmediato() {
        val s = SeguimientoAlertas { mapOf(SensorVariable.GAS to 0L) }
        assertEquals(1, s.actualizar(lectura(g = 62.0, ts = 0)).size)
    }

    @Test
    fun nodoSinConexionAvisaUnaVezPasadaLaEspera() {
        val n = SeguimientoNodo { 30_000L }
        assertEquals(null, n.actualizar(true, 0))
        assertEquals(null, n.actualizar(true, 29_000))
        assertEquals(31_000L, n.actualizar(true, 31_000))
        assertEquals(null, n.actualizar(true, 40_000))
        assertEquals(null, n.actualizar(false, 41_000))
        assertEquals(null, n.actualizar(true, 50_000))
        assertEquals(30_000L, n.actualizar(true, 80_000))
    }

    @Test
    fun textoDeDuracion() {
        assertEquals("15 s", textoDuracion(15_000))
        assertEquals("5 min", textoDuracion(300_000))
    }
}
