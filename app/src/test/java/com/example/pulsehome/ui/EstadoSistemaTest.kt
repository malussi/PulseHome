package com.example.pulsehome.ui

import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.ui.viewModel.ConexionSistema
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.ResumenSistema
import com.example.pulsehome.ui.viewModel.formatVariation
import com.example.pulsehome.ui.viewModel.withDevices
import com.example.pulsehome.model.SensorVariable
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EstadoSistemaTest {
    private val normal = SensorReading(24.0, 45.0, 8.0, 1_000)
    private val gasAlto = SensorReading(24.0, 45.0, 62.0, 2_000)

    // enRed = este celular llega a internet; sensorOk = el Arduino está enviando datos.
    private fun estado(lectura: SensorReading?, sensorOk: Boolean, enRed: Boolean) =
        DevicesUiState().withDevices(listOf(dispositivo(lectura = lectura, enLinea = sensorOk)))
            .copy(redDisponible = enRed)

    @Test fun sinDatosNoDiceTodoEnOrden() {
        assertEquals(ResumenSistema.SIN_DATOS, estado(null, false, true).resumen)
        assertEquals(ResumenSistema.SIN_DATOS, estado(normal, false, true).resumen) // nodo caído
    }

    @Test fun conLecturaNormalEsTodoEnOrden() {
        assertEquals(ResumenSistema.TODO_EN_ORDEN, estado(normal, true, true).resumen)
    }

    @Test fun conGasAltoHayAlertas() {
        assertEquals(ResumenSistema.HAY_ALERTAS, estado(gasAlto, true, true).resumen)
    }

    @Test fun conexionSegunRedYDispositivo() {
        assertEquals(ConexionSistema.CONECTADO, estado(normal, true, true).conexion)
        assertEquals(ConexionSistema.NODO_SIN_CONEXION, estado(normal, false, true).conexion)
        assertEquals(ConexionSistema.SIN_CONEXION, estado(normal, false, false).conexion)
        assertEquals(ConexionSistema.SIN_CONEXION, estado(normal, true, false).conexion)
        // Sin dispositivos agregados todavía.
        assertEquals(ConexionSistema.SIN_DISPOSITIVOS, DevicesUiState().conexion)
    }

    @Test fun sinDispositivosNoDiceTodoEnOrden() {
        assertEquals(ResumenSistema.SIN_DATOS, DevicesUiState().withDevices(emptyList()).resumen)
    }

    @Test fun alertaEnOtraHabitacionSeAvisaAunqueSeMireOtra() {
        val s = DevicesUiState().withDevices(
            listOf(dispositivo("a", "Sala", normal), dispositivo("b", "Cocina", gasAlto))
        ).copy(selectedDeviceId = "a")
        assertEquals(ResumenSistema.HAY_ALERTAS, s.resumen)
    }

    @Test fun variacionEntreLecturas() {
        val a = SensorReading(24.0, 45.0, 8.0, 1_000)
        val b = SensorReading(24.6, 41.0, 8.0, 2_000)
        val l = Locale.US
        assertEquals("↗ +0.6°C", formatVariation(SensorVariable.TEMPERATURE, a, b, l))
        assertEquals("↘ -4%", formatVariation(SensorVariable.HUMIDITY, a, b, l))
        assertEquals("→ Sin cambio", formatVariation(SensorVariable.GAS, a, b, l))
        assertEquals("--", formatVariation(SensorVariable.GAS, null, b, l))
        assertEquals("--", formatVariation(SensorVariable.GAS, a, null, l))
    }

    @Test fun lecturaAnteriorSeActualizaSoloConLecturaNueva() {
        val l1 = SensorReading(24.0, 45.0, 8.0, 1_000)
        val l2 = SensorReading(24.6, 44.0, 10.0, 2_000)
        val e1 = DevicesUiState().withDevices(listOf(dispositivo(lectura = l1)))
        assertNull(e1.previousReading)
        val e2 = e1.withDevices(listOf(dispositivo(lectura = l2)))
        assertEquals(l1, e2.previousReading)
        val e3 = e2.withDevices(listOf(dispositivo(lectura = l2))) // misma lectura repetida
        assertEquals(l1, e3.previousReading)
    }
}
