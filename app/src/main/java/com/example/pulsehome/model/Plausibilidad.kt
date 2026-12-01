package com.example.pulsehome.model

import kotlin.math.abs
import kotlin.math.ln

// Detección de cambios bruscos entre dos lecturas seguidas. Una temperatura o una humedad no
// pueden cambiar tanto en pocos segundos: casi siempre es un sensor mal conectado o con falla.
// El gas es distinto: una fuga sí puede subir rápido, así que un salto de gas es una alerta real.
// Kotlin puro: se prueba con pruebas unitarias.
object ParametrosSalto {
    // Solo se comparan lecturas separadas por esta ventana de tiempo o menos.
    const val VENTANA_MS = 10_000L
    const val TEMPERATURA_GRADOS = 5.0 // °C
    const val HUMEDAD_PUNTOS = 20.0 // puntos de humedad relativa
    const val GAS_PUNTOS = 30.0 // puntos de gas (solo subidas)
}

data class SaltoBrusco(val variable: SensorVariable, val diferencia: Double, val ventanaMs: Long)

fun saltosBruscos(anterior: SensorReading?, actual: SensorReading): List<SaltoBrusco> {
    if (anterior == null) return emptyList()
    val ventana = actual.measuredAtMillis - anterior.measuredAtMillis
    if (ventana !in 1L..ParametrosSalto.VENTANA_MS) return emptyList()
    val saltos = mutableListOf<SaltoBrusco>()
    val dTemp = actual.temperatureCelsius - anterior.temperatureCelsius
    if (abs(dTemp) >= ParametrosSalto.TEMPERATURA_GRADOS) saltos += SaltoBrusco(SensorVariable.TEMPERATURE, dTemp, ventana)
    val dHum = actual.relativeHumidity - anterior.relativeHumidity
    if (abs(dHum) >= ParametrosSalto.HUMEDAD_PUNTOS) saltos += SaltoBrusco(SensorVariable.HUMIDITY, dHum, ventana)
    val dGas = actual.gasPercent - anterior.gasPercent
    if (dGas >= ParametrosSalto.GAS_PUNTOS) saltos += SaltoBrusco(SensorVariable.GAS, dGas, ventana)
    return saltos
}

// Punto de rocío (°C) con la fórmula de Magnus. Es la temperatura a la que el vapor del aire
// empieza a condensarse sobre una superficie fría (ventanas, muros).
fun puntoDeRocio(temperaturaC: Double, humedadRelativa: Double): Double {
    val a = 17.62
    val b = 243.12
    val h = humedadRelativa.coerceIn(1.0, 100.0)
    val gamma = ln(h / 100.0) + a * temperaturaC / (b + temperaturaC)
    return b * gamma / (a - gamma)
}

enum class RiesgoCondensacion(val etiqueta: String) {
    BAJO("Bajo"), MEDIO("Medio"), ALTO("Alto")
}

// Riesgo de condensación según la distancia entre la temperatura del aire y el punto de rocío.
// Un muro o ventana más fría que el punto de rocío se moja, y la humedad sostenida favorece moho.
// Los cortes (más de 5 °C, de 2 a 5 °C, menos de 2 °C) son criterio de diseño, no una norma.
fun riesgoDeCondensacion(temperaturaC: Double, humedadRelativa: Double): RiesgoCondensacion {
    val margen = temperaturaC - puntoDeRocio(temperaturaC, humedadRelativa)
    return when {
        margen > 5.0 -> RiesgoCondensacion.BAJO
        margen >= 2.0 -> RiesgoCondensacion.MEDIO
        else -> RiesgoCondensacion.ALTO
    }
}
