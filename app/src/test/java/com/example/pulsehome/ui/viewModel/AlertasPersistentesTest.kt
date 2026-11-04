package com.example.pulsehome.ui.viewModel

import com.example.pulsehome.data.DevicesRepository
import com.example.pulsehome.data.FakeDeviceRepository
import com.example.pulsehome.data.simulatedSnapshot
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

    private fun repoConFases(fases: List<Int>): DevicesRepository = object : DevicesRepository {
        override fun observeDevices(): Flow<List<Device>> = flow {
            var previo = emptyList<Device>()
            fases.forEachIndexed { i, fase ->
                previo = simulatedSnapshot(fase, previo, 1_000L + i)
                emit(previo)
            }
        }
    }

    @Test fun cadaAlertaNuevaSeGuardaUnaSolaVez() {
        val almacen = AlmacenFalso()
        DevicesViewModel(repoConFases((0 until FakeDeviceRepository.PHASES).toList()), almacen, ambito = ambitoDePrueba())
        // un ciclo completo genera tres alertas: temperatura, humedad y gas
        eventualmente {
            assertEquals(3, almacen.guardadas.size)
            assertEquals(3, almacen.guardadas.map { claveAlerta(it) }.toSet().size)
        }
    }

    @Test fun elHistorialGuardadoSeMuestraConLasDeEstaSesion() {
        val antigua1 = AlertEvent(SensorVariable.GAS, 25.0, 10, "Gas alto")
        val antigua2 = AlertEvent(SensorVariable.HUMIDITY, 20.0, 20, "Humedad baja")
        val vm = DevicesViewModel(repoConFases(listOf(0)), AlmacenFalso(listOf(antigua2, antigua1)), ambito = ambitoDePrueba())
        // en la fase 0 no hay alertas nuevas: solo se ven las guardadas, la más reciente primero
        eventualmente { assertEquals(listOf(antigua2, antigua1), vm.uiState.value.alerts) }
    }

    @Test fun sinAlmacenFuncionaComoAntes() {
        val vm = DevicesViewModel(repoConFases((0 until FakeDeviceRepository.PHASES).toList()), ambito = ambitoDePrueba())
        eventualmente {
            assertEquals(3, vm.uiState.value.alerts.size)
            assertTrue(vm.uiState.value.alerts.size <= DevicesUiState.MAX_ALERTS)
        }
    }

    @Test fun variosCiclosSeguidosNoSaturanLaNube() {
        val almacen = AlmacenFalso()
        val fases = (0 until 5).flatMap { (0 until FakeDeviceRepository.PHASES).toList() }
        val vm = DevicesViewModel(repoConFases(fases), almacen, ambito = ambitoDePrueba())
        // cinco ciclos en menos de 5 minutos: solo 1 alerta guardada por tipo (3 en total)...
        eventualmente {
            assertEquals(3, almacen.guardadas.size)
            // ...pero en pantalla se ven todas las de la sesión
            assertEquals(15, vm.uiState.value.alerts.size)
        }
    }
}
