package com.example.pulsehome.data

import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.Escenario
import com.example.pulsehome.model.faseDelSimulador
import com.example.pulsehome.model.SensorReading
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull

// Simulador local del nodo sensor. No usa red ni hardware.
class FakeDeviceRepository(
    private val intervalMillis: Long = 3_000L,
    // Cuántos intervalos dura cada fase del ciclo automático (los tests la reducen a 1).
    private val ticksPorFase: (Int) -> Int = { ticksDeLaFase(it) },
    private val nowMillis: () -> Long = {
        System.currentTimeMillis()
    }
) : DevicesRepository {

    init {
        require(intervalMillis > 0)
    }

    // Escenario pedido por el monitor (comando "escenario"). null = recorre las fases solo.
    private val escenarioForzado = MutableStateFlow<Escenario?>(null)

    fun forzarEscenario(escenario: Escenario?) {
        escenarioForzado.value = escenario
    }

    override fun observeDevices(): Flow<List<Device>> = flow {
        var previous = emptyList<Device>()
        var phase = 0
        var ticks = 0 // intervalos completos que lleva la fase actual
        while (currentCoroutineContext().isActive) {
            val forzado = escenarioForzado.value
            val fase = forzado?.faseDelSimulador() ?: phase
            previous = simulatedSnapshot(fase, previous, nowMillis())
            emit(previous)
            // Espera el intervalo, o menos si el monitor cambia el escenario.
            withTimeoutOrNull(intervalMillis) { escenarioForzado.first { it != forzado } }
            if (forzado == null && escenarioForzado.value == null) {
                ticks++
                if (ticks >= ticksPorFase(phase)) {
                    phase = (phase + 1) % PHASES
                    ticks = 0
                }
            }
        }
    }

    companion object {
        const val PHASES = 6

        // Cuántos intervalos (de 3 s) dura cada fase del ciclo automático. Las fases de alerta duran
        // 27 s (9 lecturas, 24 s entre la primera y la última) para que se alcance a cumplir el tiempo de aviso (15 s gas, 20 s temperatura y humedad);
        // las demás duran 12 s. Así los valores cambian a un ritmo que se puede seguir en la demostración.
        fun ticksDeLaFase(fase: Int): Int = if (fase in 2..4) 9 else 4
        const val SENSOR_NODE_ID = "nodo-sensor-01"
        const val CENTRAL_NODE_ID = "nodo-central-01"
        const val PHONE_ID = "celular-01"
    }
}

// Función pura: dada la fase, entrega la foto de los dispositivos en ese instante.
// Fases 0 y 1: todo normal. Fase 2: temperatura alta. Fase 3: humedad baja.
// Fase 4: gas alto. Fase 5: el nodo sensor pierde la conexión.
fun simulatedSnapshot(
    phase: Int,
    previous: List<Device>,
    nowMillis: Long
): List<Device> {
    val previousReading = previous
        .firstOrNull { it.id == FakeDeviceRepository.SENSOR_NODE_ID }
        ?.reading

    val reading: SensorReading? = when (phase) {
        0 -> SensorReading(24.0, 45.0, 8.0, nowMillis)
        1 -> SensorReading(24.6, 44.0, 10.0, nowMillis)
        2 -> SensorReading(31.2, 41.0, 12.0, nowMillis)
        3 -> SensorReading(25.0, 27.0, 11.0, nowMillis)
        4 -> SensorReading(24.2, 46.0, 62.0, nowMillis)
        // Posible incendio: temperatura muy alta, humedad baja y el MQ-2 también responde al humo.
        6 -> SensorReading(58.0, 18.0, 35.0, nowMillis)
        else -> previousReading // sin conexión: queda la última lectura guardada
    }
    val sensorConnection =
        if (phase != 5) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED

    return listOf(
        Device(
            id = FakeDeviceRepository.SENSOR_NODE_ID,
            name = "Sensor de la casa",
            location = "Casa monitoreada",
            connection = sensorConnection,
            kind = DeviceKind.SENSOR_NODE,
            reading = reading
        ),
        Device(
            id = FakeDeviceRepository.CENTRAL_NODE_ID,
            name = "Central de alertas",
            location = "Casa del familiar",
            connection = ConnectionStatus.CONNECTED,
            kind = DeviceKind.CENTRAL_NODE
        ),
        Device(
            id = FakeDeviceRepository.PHONE_ID,
            name = "Este celular",
            location = "Casa del familiar",
            connection = ConnectionStatus.CONNECTED,
            kind = DeviceKind.PHONE
        )
    )
}
