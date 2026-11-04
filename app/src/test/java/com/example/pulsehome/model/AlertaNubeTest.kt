package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertaNubeTest {

    private val alerta = AlertEvent(SensorVariable.GAS, 24.5, 1_700_000_000_000L, "Gas alto")

    @Test fun alertaDaLaVuelta() {
        assertEquals(alerta, alertaDesdeMapa(alertaAMapa(alerta)))
    }

    @Test fun firestoreDevuelveEnterosYDecimalesComoNumber() {
        // Firestore puede entregar el valor como Long si es entero (por ejemplo 25).
        val mapa = mapOf("variable" to "TEMPERATURE", "valor" to 31L, "ts" to 5, "titulo" to "Temperatura alta")
        assertEquals(31.0, alertaDesdeMapa(mapa)!!.value, 0.0)
        assertEquals(5L, alertaDesdeMapa(mapa)!!.measuredAtMillis)
    }

    @Test fun documentosInvalidosSeDescartan() {
        val ok = alertaAMapa(alerta)
        assertNull(alertaDesdeMapa(null))
        assertNull(alertaDesdeMapa(ok + ("variable" to "OXIGENO")))
        assertNull(alertaDesdeMapa(ok + ("valor" to "alto")))
        assertNull(alertaDesdeMapa(ok + ("valor" to Double.NaN)))
        assertNull(alertaDesdeMapa(ok + ("ts" to 0L)))
        assertNull(alertaDesdeMapa(ok + ("titulo" to "")))
        assertNull(alertaDesdeMapa(ok + ("titulo" to "x".repeat(61))))
        assertNull(alertaDesdeMapa(ok - "ts"))
    }

    @Test fun claveEsEstableYDistingueVariableYHora() {
        assertEquals("GAS_1700000000000", claveAlerta(alerta))
        assertTrue(claveAlerta(alerta) != claveAlerta(alerta.copy(variable = SensorVariable.HUMIDITY)))
        assertTrue(claveAlerta(alerta) != claveAlerta(alerta.copy(measuredAtMillis = 1L)))
    }

    @Test fun combinarQuitaRepetidasOrdenaYLimita() {
        val a = AlertEvent(SensorVariable.GAS, 25.0, 300, "Gas alto")
        val b = AlertEvent(SensorVariable.HUMIDITY, 20.0, 200, "Humedad baja")
        val c = AlertEvent(SensorVariable.TEMPERATURE, 31.0, 100, "Temperatura alta")
        val r = combinarAlertas(listOf(b), listOf(c, b, a))
        assertEquals(listOf(a, b, c), r)
        assertEquals(2, combinarAlertas(listOf(b), listOf(c, b, a), max = 2).size)
        assertEquals(emptyList<AlertEvent>(), combinarAlertas(emptyList(), emptyList()))
    }

    @Test fun limiteDeGuardadoPorTipoDeAlerta() {
        val l = LimiteGuardado(intervaloMs = 300_000)
        val gas = AlertEvent(SensorVariable.GAS, 25.0, 1_000, "Gas alto")
        assertTrue(l.permite(gas))                                   // la primera siempre se guarda
        assertEquals(false, l.permite(gas.copy(measuredAtMillis = 19_000)))   // 18 s después: no
        assertEquals(false, l.permite(gas.copy(measuredAtMillis = 300_999)))  // casi 5 minutos: no
        assertTrue(l.permite(gas.copy(measuredAtMillis = 301_000)))  // pasados 5 minutos: sí
        // otro tipo de alerta tiene su propio contador
        assertTrue(l.permite(AlertEvent(SensorVariable.HUMIDITY, 20.0, 2_000, "Humedad baja")))
    }
}
