package com.example.pulsehome.model

enum class TipoAlerta { FUERA_DE_RANGO, CAMBIO_BRUSCO }

// Una alerta que un dispositivo genera cuando una variable sale de rango o cambia de forma imposible.
data class AlertEvent(
    val variable: SensorVariable,
    val value: Double,
    val measuredAtMillis: Long,
    val title: String,
    val tipo: TipoAlerta = TipoAlerta.FUERA_DE_RANGO
)

// Compara la lectura anterior con la nueva y entrega solo las alertas que recién empiezan.
// Así, una variable que sigue fuera de rango no repite la alerta en cada lectura.
// Un cambio brusco en temperatura o humedad se reporta como posible falla del sensor y reemplaza
// a la alerta de rango de esa lectura. Un salto de gas es una alerta real: una fuga sí sube rápido.
fun newAlerts(
    previous: SensorReading?,
    current: SensorReading,
    limites: LimitesAlerta = LimitesAlerta.POR_DEFECTO
): List<AlertEvent> {
    val saltos = saltosBruscos(previous, current)
    return SensorVariable.entries.mapNotNull { variable ->
        if (saltos.any { it.variable == variable }) {
            return@mapNotNull AlertEvent(
                variable = variable,
                value = current.valueOf(variable),
                measuredAtMillis = current.measuredAtMillis,
                title = tituloCambioBrusco(variable),
                tipo = TipoAlerta.CAMBIO_BRUSCO
            )
        }
        val estabaEnAlerta = previous?.isOutOfRange(variable, limites) == true
        if (current.isOutOfRange(variable, limites) && !estabaEnAlerta) {
            AlertEvent(
                variable = variable,
                value = current.valueOf(variable),
                measuredAtMillis = current.measuredAtMillis,
                title = alertTitle(variable, current, limites)
            )
        } else {
            null
        }
    }
}

fun tituloCambioBrusco(variable: SensorVariable): String = when (variable) {
    SensorVariable.TEMPERATURE -> "Cambio brusco de temperatura: revisa el sensor"
    SensorVariable.HUMIDITY -> "Cambio brusco de humedad: revisa el sensor"
    SensorVariable.GAS -> "Aumento brusco de gas"
}

private fun alertTitle(variable: SensorVariable, reading: SensorReading, limites: LimitesAlerta): String =
    when (variable) {
        SensorVariable.TEMPERATURE ->
            if (reading.temperatureCelsius > limites.tempAlertaMax) "Temperatura alta" else "Temperatura baja"
        SensorVariable.HUMIDITY ->
            if (reading.relativeHumidity > limites.humAlertaMax) "Humedad alta" else "Humedad baja"
        SensorVariable.GAS -> "Gas alto"
    }
