package com.example.pulsehome.ui.viewModel

import com.example.pulsehome.data.DevicesRepository
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.ui.dispositivo
import com.example.pulsehome.model.AlertEvent
import com.example.pulsehome.model.AlertasRepositorio
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.claveAlerta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertasPersistentesTest {

    // Las pruebas unitarias no tienen hilo principal de Android, así que el ViewModel recibe su propio
    // ámbito. Como las corrutinas pueden terminar en otro hilo, se reintenta la comprobación unos segundos.
    private fun ambitoDePrueba() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun eventualmente(comprobacion: () -> Unit) {
        val limite = System.currentTimeMillis() + 3_000
        while (true) {
            try {
                comprobacion()
                return
            } catch (e: AssertionError) {
                if (System.currentTimeMillis() > limite) throw e
                Thread.sleep(20)
            }
        }
    }

    // Almacén falso: guarda en una lista lo que el ViewModel manda y entrega alertas "antiguas".
    private class AlmacenFalso(private val anteriores: List<AlertEvent> = emptyList()) : AlertasRepositorio {
        val guardadas = mutableListOf<AlertEvent>()
        override suspend fun cargar(max: Int) = anteriores
        override fun guardar(alerta: AlertEvent) { guardadas += alerta }
    }

    // Lecturas de un Arduino: normal, temperatura alta, humedad baja y gas alto, y vuelta a lo normal.
    private fun lectura(t: Double, h: Double, g: Double, ts: Long) = SensorReading(t, h, g, ts)

    private fun cicloDeLecturas(inicio: Long): List<SensorReading> = listOf(
        lectura(24.0, 45.0, 5.0, inicio),
        lectura(33.0, 45.0, 5.0, inicio + 60000L),  // temperatura alta
        lectura(24.0, 20.0, 5.0, inicio + 120000L),  // humedad baja (y la temperatura vuelve)
        lectura(24.0, 45.0, 40.0, inicio + 180000L), // gas alto (y la humedad vuelve)
        lectura(24.0, 45.0, 5.0, inicio + 240000L)   // todo normal
    )

    private fun repoConLecturas(lecturas: List<SensorReading>): DevicesRepository = object : DevicesRepository {
        override fun observeDevices(): Flow<List<Device>> = flow {
            lecturas.forEach { emit(listOf(dispositivo(lectura = it))) }
        }
    }

    @Test fun cadaAlertaNuevaSeGuardaUnaSolaVez() {
        val almacen = AlmacenFalso()
        DevicesViewModel(repoConLecturas(cicloDeLecturas(1_000L)), almacen, ambito = ambitoDePrueba())
        // un ciclo completo genera tres alertas: temperatura, humedad y gas
        eventualmente {
            assertEquals(3, almacen.guardadas.size)
            assertEquals(3, almacen.guardadas.map { claveAlerta(it) }.toSet().size)
        }
    }

    @Test fun elHistorialGuardadoSeMuestraConLasDeEstaSesion() {
        val antigua1 = AlertEvent(SensorVariable.GAS, 25.0, 10, "Gas alto")
        val antigua2 = AlertEvent(SensorVariable.HUMIDITY, 20.0, 20, "Humedad baja")
        val vm = DevicesViewModel(repoConLecturas(listOf(lectura(24.0, 45.0, 5.0, 1_000L))), AlmacenFalso(listOf(antigua2, antigua1)), ambito = ambitoDePrueba())
        // con una lectura normal no hay alertas nuevas: solo se ven las guardadas, la más reciente primero
        eventualmente { assertEquals(listOf(antigua2, antigua1), vm.uiState.value.alerts) }
    }

    @Test fun sinAlmacenFuncionaComoAntes() {
        val vm = DevicesViewModel(repoConLecturas(cicloDeLecturas(1_000L)), ambito = ambitoDePrueba())
        eventualmente {
            assertEquals(3, vm.uiState.value.alerts.size)
            assertTrue(vm.uiState.value.alerts.size <= DevicesUiState.MAX_ALERTS)
        }
    }

    @Test fun variosCiclosSeguidosNoSaturanLaNube() {
        val almacen = AlmacenFalso()
        val lecturas = (0 until 5).flatMap { cicloDeLecturas(1_000L + it * 10) }
        val vm = DevicesViewModel(repoConLecturas(lecturas), almacen, ambito = ambitoDePrueba())
        // cinco ciclos en menos de 5 minutos: solo 1 alerta guardada por tipo (3 en total)...
        eventualmente {
            assertEquals(3, almacen.guardadas.size)
            // ...pero en pantalla se ven todas las de la sesión
            assertEquals(15, vm.uiState.value.alerts.size)
        }
    }
}
