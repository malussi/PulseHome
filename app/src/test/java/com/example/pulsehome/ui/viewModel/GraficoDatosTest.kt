package com.example.pulsehome.ui.viewModel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraficoDatosTest {
    private val temperatura = RangoSeguro(15.0, 30.0)

    @Test
    fun sinValoresNoHayPuntos() {
        assertTrue(calcularGrafico(emptyList(), temperatura, 100f, 50f).puntos.isEmpty())
    }

    @Test
    fun losPuntosQuedanDentroDelAreaYEnOrden() {
        val g = calcularGrafico(listOf(20.0, 25.0, 28.0), temperatura, 100f, 50f)
        assertEquals(3, g.puntos.size)
        assertEquals(0f, g.puntos.first().x, 0.01f)
        assertEquals(100f, g.puntos.last().x, 0.01f)
        assertTrue(g.puntos.all { it.y in 0f..50f })
        // un valor más alto se dibuja más arriba (y más chica)
        assertTrue(g.puntos[2].y < g.puntos[0].y)
    }

    @Test
    fun marcaLosValoresFueraDeLaZonaSegura() {
        val g = calcularGrafico(listOf(24.0, 31.2, 14.0), temperatura, 100f, 50f)
        assertEquals(listOf(false, true, true), g.puntos.map { it.fuera })
    }

    @Test
    fun laEscalaIncluyeSiempreLaZonaSegura() {
        val g = calcularGrafico(listOf(22.0, 23.0), temperatura, 100f, 50f)
        assertTrue(g.escalaMinima <= 15.0 && g.escalaMaxima >= 30.0)
        assertFalse(g.yZonaSegura == null)
    }

    @Test
    fun valoresIgualesNoDividenPorCero() {
        val g = calcularGrafico(listOf(8.0, 8.0, 8.0), RangoSeguro(null, 20.0), 100f, 50f)
        assertTrue(g.puntos.all { !it.y.isNaN() })
    }

    @Test
    fun unSoloValorQuedaAlCentro() {
        val g = calcularGrafico(listOf(24.0), temperatura, 100f, 50f)
        assertEquals(50f, g.puntos.single().x, 0.01f)
    }
}
