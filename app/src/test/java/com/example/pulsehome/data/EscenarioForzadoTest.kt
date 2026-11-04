package com.example.pulsehome.data

import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.Escenario
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EscenarioForzadoTest {

    private fun gas(lista: List<com.example.pulsehome.model.Device>) =
        lista.first { it.kind == DeviceKind.SENSOR_NODE }.reading?.gasPercent

    @Test
    fun escenarioForzadoAntesDeEmpezar_defineLaPrimeraLectura() = runBlocking {
        val repo = FakeDeviceRepository(intervalMillis = 10_000L)
        repo.forzarEscenario(Escenario.FUGA_GAS)
        assertEquals(62.0, gas(repo.observeDevices().first()) ?: 0.0, 0.0)
    }

    @Test
    fun cambiarElEscenarioMientrasEspera_emiteDeInmediato() = runBlocking {
        val repo = FakeDeviceRepository(intervalMillis = 10_000L) // sin el cambio tardaría 10 s
        val lecturas = async { repo.observeDevices().take(2).toList() }
        kotlinx.coroutines.delay(200)
        repo.forzarEscenario(Escenario.FUGA_GAS)
        val dos = withTimeout(3_000) { lecturas.await() }
        assertEquals(8.0, gas(dos[0]) ?: 0.0, 0.0)   // fase 0 al empezar
        assertEquals(62.0, gas(dos[1]) ?: 0.0, 0.0)  // fuga de gas apenas llega la orden
    }

    @Test
    fun escenarioNormalNoAvanzaDeFase() = runBlocking {
        val repo = FakeDeviceRepository(intervalMillis = 20L)
        repo.forzarEscenario(Escenario.NORMAL)
        val lecturas = withTimeout(3_000) { repo.observeDevices().take(5).toList() }
        assertTrue(lecturas.all { (gas(it) ?: 99.0) <= 20.0 })
        assertTrue(lecturas.all { l -> l.none { it.hasCurrentAlert } })
    }

    @Test
    fun lasFasesDeAlertaDuranLoSuficienteParaAvisar() {
        // Con intervalos de 3 s, entre la primera y la última lectura de una fase pasan (lecturas - 1) * 3 s.
        // Ese tiempo debe superar el mayor tiempo de aviso simulado (20 s).
        for (fase in 2..4) assertTrue((FakeDeviceRepository.ticksDeLaFase(fase) - 1) * 3 >= 20)
        assertTrue((FakeDeviceRepository.ticksDeLaFase(0) - 1) * 3 >= 9)
    }
}
