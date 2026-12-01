package com.example.pulsehome.model

// Estado de la conexión de un dispositivo con el sistema.
enum class ConnectionStatus {
    CONNECTED, DISCONNECTED
}

// Tipo de dispositivo que muestra PulseHome. Hoy solo hay nodos sensores (Arduino/ESP32 con
// temperatura, humedad y gas); cada uno se instala en una habitación.
enum class DeviceKind {
    SENSOR_NODE
}

// Configuración de un dispositivo, en users/{uid}/devices/{id}/config.
//  - alarmaActiva: la escribe el Arduino después de ejecutar una orden de la app.
//  - zona y limites: son ajustes de la persona. Los escribe la app y el Arduino los lee.
data class ConfigDispositivo(
    val alarmaActiva: Boolean = false,
    val zona: Zona? = null,
    val limites: LimitesAlerta = LimitesAlerta.POR_DEFECTO
) {
    val umbralGasPorcentaje: Int get() = limites.gasAlertaPorcentaje
}

// Variables que mide cada dispositivo.
enum class SensorVariable(val label: String) {
    TEMPERATURE("Temperatura"),
    HUMIDITY("Humedad"),
    GAS("Gas")
}

// Estado de una variable para pintar la tarjeta: verde, amarilla (aviso), roja o gris.
enum class SensorStatus {
    NORMAL, WARNING, ALERT, OFFLINE
}

data class SensorReading(
    val temperatureCelsius: Double,
    val relativeHumidity: Double,
    val gasPercent: Double,
    val measuredAtMillis: Long,
    // Intensidad de la señal Wi-Fi del sensor en dBm (por ejemplo -58). Es opcional: un sensor que no la envía deja null.
    val wifiDbm: Int? = null,
    // false cuando el sensor de gas no manda señal (cable suelto o sin corriente). Sin este dato se asume true.
    val gasSensorOk: Boolean = true
) {
    // Nivel de una variable según los límites del dispositivo.
    fun nivel(variable: SensorVariable, limites: LimitesAlerta): NivelAlerta = limites.nivelDe(variable, this)

    // Una variable en alerta (roja). Los avisos amarillos no cuentan como alerta.
    fun isOutOfRange(variable: SensorVariable, limites: LimitesAlerta): Boolean =
        nivel(variable, limites) == NivelAlerta.ALERTA

    fun isOutsideRange(limites: LimitesAlerta): Boolean =
        SensorVariable.entries.any { isOutOfRange(it, limites) }

    fun valueOf(variable: SensorVariable): Double = when (variable) {
        SensorVariable.TEMPERATURE -> temperatureCelsius
        SensorVariable.HUMIDITY -> relativeHumidity
        SensorVariable.GAS -> gasPercent
    }
}

data class Device(
    val id: String,
    val name: String,
    val location: String,
    val connection: ConnectionStatus,
    val kind: DeviceKind = DeviceKind.SENSOR_NODE,
    val reading: SensorReading? = null,
    val config: ConfigDispositivo = ConfigDispositivo()
) {
    val limites: LimitesAlerta get() = config.limites

    val hasCurrentAlert: Boolean
        get() = connection == ConnectionStatus.CONNECTED &&
                reading?.isOutsideRange(limites) == true

    // Alguna variable en aviso (amarillo) y ninguna en alerta.
    val hasCurrentWarning: Boolean
        get() = connection == ConnectionStatus.CONNECTED && !hasCurrentAlert &&
                reading != null && (!reading.gasSensorOk ||
                    SensorVariable.entries.any { reading.nivel(it, limites) == NivelAlerta.AVISO })

    // Estado de una variable concreta: sirve para las tarjetas de Inicio y de Detalle.
    fun statusOf(variable: SensorVariable): SensorStatus = when {
        connection != ConnectionStatus.CONNECTED || reading == null -> SensorStatus.OFFLINE
        else -> when (reading.nivel(variable, limites)) {
            NivelAlerta.ALERTA -> SensorStatus.ALERT
            NivelAlerta.AVISO -> SensorStatus.WARNING
            NivelAlerta.NORMAL -> SensorStatus.NORMAL
        }
    }
}
