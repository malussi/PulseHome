package com.example.pulsehome.ui.viewModel

import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.newAlerts
import com.example.pulsehome.ui.dispositivo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class UiStateTest {

    private val normal = SensorReading(24.0, 45.0, 8.0, 60_000L)
    private val calor = SensorReading(31.2, 45.0, 8.0, 120_000L)

    // ---------- Alertas e historial ----------

    @Test
    fun alertaNueva_soloSeCreaCuandoLaVariableEmpiezaAFallar() {
        val sigueCalor = SensorReading(32.0, 45.0, 8.0, 180_000L)
        assertEquals(1, newAlerts(normal, calor).size)
        assertEquals("Temperatura alta", newAlerts(normal, calor).first().title)
        assertTrue(newAlerts(calor, sigueCalor).isEmpty())
        assertEquals(1, newAlerts(null, calor).size)
    }

    @Test
    fun estadoDeLaUi_juntaAlertasDeVariosDispositivosYLimitaElHistorial() {
        var state = DevicesUiState()
        assertTrue(state.isLoading)
        state = state.withDevices(listOf(dispositivo("sala", "Sala", normal), dispositivo("cocina", "Cocina", normal)))
        assertFalse(state.isLoading)
        assertTrue(state.alerts.isEmpty())
        // Solo la cocina sale de rango: una alerta, y el resumen cuenta una habitación en alerta.
        state = state.withDevices(listOf(dispositivo("sala", "Sala", normal), dispositivo("cocina", "Cocina", calor)))
        assertEquals(1, state.alerts.size)
        assertEquals(1, state.alertCount)
        assertEquals(2, state.connectedCount)
        // Muchas alertas seguidas no pasan del máximo.
        var lectura = 10L
        repeat(40) {
            val alta = SensorReading(31.0, 45.0, 8.0, lectura++)
            val baja = SensorReading(24.0, 45.0, 8.0, lectura++)
            state = state.withDevices(listOf(dispositivo("cocina", "Cocina", alta)))
            state = state.withDevices(listOf(dispositivo("cocina", "Cocina", baja)))
        }
        assertEquals(DevicesUiState.MAX_ALERTS, state.alerts.size)
    }

    @Test
    fun cadaDispositivoGuardaSuPropioHistorialDeLecturas() {
        val a1 = SensorReading(20.0, 40.0, 5.0, 1_000)
        val a2 = SensorReading(21.0, 41.0, 5.0, 2_000)
        val b1 = SensorReading(25.0, 50.0, 7.0, 1_500)
        var s = DevicesUiState().withDevices(listOf(dispositivo("a", "Sala", a1), dispositivo("b", "Cocina", b1)))
        s = s.withDevices(listOf(dispositivo("a", "Sala", a2), dispositivo("b", "Cocina", b1)))
        assertEquals(listOf(a1, a2), s.historialLecturas["a"])
        assertEquals(listOf(b1), s.historialLecturas["b"]) // la misma lectura repetida no se duplica
    }

    @Test
    fun estadoDeLaUi_contadoresDeConexionYAlerta() {
        val state = DevicesUiState().withDevices(
            listOf(dispositivo("a", "Sala", calor), dispositivo("b", "Cocina", normal, enLinea = false))
        )
        assertEquals(1, state.connectedCount)
        assertEquals(1, state.alertCount)
        assertNull(state.errorMessage)
    }

    // ---------- Selección de dispositivo ----------

    @Test
    fun sinSeleccionSeMuestraElPrimeroYConSeleccionElElegido() {
        val lista = listOf(dispositivo("a", "Sala", normal), dispositivo("b", "Cocina", calor))
        val s = DevicesUiState().withDevices(lista)
        assertEquals("a", s.sensorNode?.id)
        assertEquals("b", s.copy(selectedDeviceId = "b").sensorNode?.id)
        // Un id que ya no existe vuelve al primero.
        assertEquals("a", s.copy(selectedDeviceId = "borrado").sensorNode?.id)
        assertEquals(listOf(calor), s.copy(selectedDeviceId = "b").lecturas)
    }

    // ---------- Textos de la interfaz ----------

    @Test
    fun formatoDeTextos() {
        val reading = SensorReading(24.6, 44.4, 10.0, 0L)
        assertEquals("24.6°C", formatValue(SensorVariable.TEMPERATURE, reading, Locale.US))
        assertEquals("44%", formatValue(SensorVariable.HUMIDITY, reading, Locale.US))
        assertEquals("--", formatValue(SensorVariable.GAS, null, Locale.US))
        assertEquals("18 a 27 °C (alerta bajo 16 o sobre 30)", formatLimit(SensorVariable.TEMPERATURE))
        assertEquals("hace 5 s", timeAgo(1_000L, 6_000L))
        assertEquals("hace 3 min", timeAgo(0L, 180_000L))
    }
}
