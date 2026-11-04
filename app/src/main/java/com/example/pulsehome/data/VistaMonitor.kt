package com.example.pulsehome.data

import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.EstadoNodo
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.Temas
import com.example.pulsehome.model.decodificarEstadoNodo
import com.example.pulsehome.model.decodificarLectura

// Lo que el monitor sabe del hogar a partir de los mensajes MQTT que va recibiendo.
// Es Kotlin puro: no usa Android ni red, así se prueba con pruebas unitarias.
class VistaMonitor(
    private val codigoHogar: String,
    private val tiempoSinLecturasMs: Long = TIEMPO_SIN_LECTURAS_MS
) {
    private var ultimaLectura: SensorReading? = null
    private var nodo = EstadoNodo.DESCONECTADO
    private var ultimaRecepcionMs = 0L
    private var enLinea = false

    // Procesa un mensaje. Devuelve true si algo cambió y hay que emitir una foto nueva.
    fun alMensaje(tema: String, texto: String, ahoraMs: Long): Boolean {
        return when (tema) {
            Temas.lecturas(codigoHogar) -> {
                // La hora de la lectura es la de llegada a ESTE celular: así un reloj distinto o
                // adelantado en el nodo (típico entre emuladores) no hace que se descarten datos
                // ni que "hace X s" salga mal. TCP entrega los mensajes en orden.
                val lectura = decodificarLectura(texto)?.copy(measuredAtMillis = ahoraMs) ?: return false
                ultimaLectura = lectura
                ultimaRecepcionMs = ahoraMs
                nodo = EstadoNodo.CONECTADO // si llegan lecturas, el nodo está vivo
                true
            }
            Temas.estado(codigoHogar) -> {
                val estado = decodificarEstadoNodo(texto) ?: return false
                if (estado == nodo) return false
                nodo = estado
                if (estado == EstadoNodo.CONECTADO) ultimaRecepcionMs = ahoraMs
                true
            }
            else -> false
        }
    }

    // Se llama cada segundo: si el nodo dejó de enviar lecturas, se marca desconectado.
    fun alTic(ahoraMs: Long): Boolean {
        if (nodo == EstadoNodo.CONECTADO && ahoraMs - ultimaRecepcionMs > tiempoSinLecturasMs) {
            nodo = EstadoNodo.DESCONECTADO
            return true
        }
        return false
    }

    fun alCambiarConexion(conectado: Boolean): Boolean {
        if (conectado == enLinea) return false
        enLinea = conectado
        return true
    }

    fun dispositivos(): List<Device> = dispositivosDelHogar(
        lectura = ultimaLectura,
        sensorConectado = enLinea && nodo == EstadoNodo.CONECTADO,
        enLinea = enLinea
    )

    companion object {
        const val TIEMPO_SIN_LECTURAS_MS = 10_000L
    }
}

// Arma la lista de dispositivos que muestra la app. El nodo central hace de broker MQTT en la
// simulación; el celular está conectado cuando tiene conexión con el broker.
fun dispositivosDelHogar(
    lectura: SensorReading?,
    sensorConectado: Boolean,
    enLinea: Boolean
): List<Device> {
    val estadoRed = if (enLinea) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED
    return listOf(
        Device(
            id = FakeDeviceRepository.SENSOR_NODE_ID,
            name = "Sensor de la casa",
            location = "Casa monitoreada",
            connection = if (sensorConectado) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED,
            kind = DeviceKind.SENSOR_NODE,
            reading = lectura
        ),
        Device(
            id = FakeDeviceRepository.CENTRAL_NODE_ID,
            name = "Central de alertas",
            location = "Casa del familiar",
            connection = estadoRed,
            kind = DeviceKind.CENTRAL_NODE
        ),
        Device(
            id = FakeDeviceRepository.PHONE_ID,
            name = "Este celular",
            location = "Casa del familiar",
            connection = estadoRed,
            kind = DeviceKind.PHONE
        )
    )
}
