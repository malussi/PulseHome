package com.example.pulsehome.ui.viewModel

import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.SensorStatus
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.formatoNumero
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Funciones puras que convierten los datos del modelo en texto para las pantallas.
// Viven aparte de las Activities para poder probarlas con tests unitarios.

fun formatValue(
    variable: SensorVariable,
    reading: SensorReading?,
    locale: Locale = Locale.getDefault()
): String {
    if (reading == null) return "--"
    return formatNumber(variable, reading.valueOf(variable), locale)
}

// Da formato a un número suelto según la variable (se usa también para las alertas).
fun formatNumber(
    variable: SensorVariable,
    value: Double,
    locale: Locale = Locale.getDefault()
): String = when (variable) {
    SensorVariable.TEMPERATURE -> String.format(locale, "%.1f°C", value)
    SensorVariable.HUMIDITY, SensorVariable.GAS -> String.format(locale, "%.0f%%", value)
}

// Texto del rango que se muestra en el detalle de cada sensor, con los límites del dispositivo.
fun formatLimit(variable: SensorVariable, limites: LimitesAlerta = LimitesAlerta.POR_DEFECTO): String =
    when (variable) {
        SensorVariable.TEMPERATURE ->
            "${formatoNumero(limites.tempAvisoMin)} a ${formatoNumero(limites.tempAvisoMax)} °C " +
                "(alerta bajo ${formatoNumero(limites.tempAlertaMin)} o sobre ${formatoNumero(limites.tempAlertaMax)})"
        SensorVariable.HUMIDITY ->
            "${formatoNumero(limites.humAvisoMin)} a ${formatoNumero(limites.humAvisoMax)} % " +
                "(alerta bajo ${formatoNumero(limites.humAlertaMin)} o sobre ${formatoNumero(limites.humAlertaMax)})"
        SensorVariable.GAS -> "Alerta desde ${limites.gasAlertaPorcentaje} %"
    }

fun formatTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat("HH:mm:ss", locale).format(Date(epochMillis))

// "hace 5 s", "hace 3 min" o "hace 2 h".
fun timeAgo(measuredAtMillis: Long, nowMillis: Long): String {
    val seconds = ((nowMillis - measuredAtMillis) / 1_000L).coerceAtLeast(0L)
    return when {
        seconds < 60L -> "hace $seconds s"
        seconds < 3_600L -> "hace ${seconds / 60L} min"
        else -> "hace ${seconds / 3_600L} h"
    }
}

fun statusLabel(status: SensorStatus): String = when (status) {
    SensorStatus.NORMAL -> "Activo"
    SensorStatus.WARNING -> "Aviso"
    SensorStatus.ALERT -> "En alerta"
    SensorStatus.OFFLINE -> "Sin conexión"
}

// El gas se dice con palabras: "Aire limpio" y "Gas detectado" se entienden mejor que un porcentaje.
// Devuelve null para las demás variables o si el estado no cambia el texto habitual.
fun textoGas(variable: SensorVariable, status: SensorStatus, reading: SensorReading?): String? {
    if (variable != SensorVariable.GAS || reading == null || status == SensorStatus.OFFLINE) return null
    return when {
        !reading.gasSensorOk -> "Sin señal"
        status == SensorStatus.ALERT -> "Gas detectado"
        status == SensorStatus.NORMAL -> "Aire limpio"
        else -> null
    }
}

// Texto de la insignia de la tarjeta de lectura en las pantallas de detalle.
fun badgeLabel(status: SensorStatus): String = when (status) {
    SensorStatus.NORMAL -> "Operativo"
    SensorStatus.WARNING -> "Aviso"
    SensorStatus.ALERT -> "Alerta"
    SensorStatus.OFFLINE -> "Sin conexión"
}

// Texto de la etiqueta de cada tarjeta en la pantalla de Inicio (tvEstadoTemperatura, tvEstadoHumedad, tvEstadoGas).
fun estadoLabel(status: SensorStatus): String = when (status) {
    SensorStatus.NORMAL -> "Normal"
    SensorStatus.WARNING -> "Aviso"
    SensorStatus.ALERT -> "Alerta"
    SensorStatus.OFFLINE -> "Sin conexión"
}

// Cambio entre la lectura anterior y la actual: "↗ +0.4°C", "↘ -2%" o "→ Sin cambio".
// Devuelve "--" si falta alguna de las dos lecturas.
fun formatVariation(
    variable: SensorVariable,
    anterior: SensorReading?,
    actual: SensorReading?,
    locale: Locale = Locale.getDefault()
): String {
    if (anterior == null || actual == null) return "--"
    val diferencia = actual.valueOf(variable) - anterior.valueOf(variable)
    val sinCambio = when (variable) {
        SensorVariable.TEMPERATURE -> Math.abs(diferencia) < 0.05
        SensorVariable.HUMIDITY, SensorVariable.GAS -> Math.abs(diferencia) < 0.5
    }
    if (sinCambio) return "→ Sin cambio"
    val flecha = if (diferencia > 0) "↗" else "↘"
    val numero = when (variable) {
        SensorVariable.TEMPERATURE -> String.format(locale, "%+.1f°C", diferencia)
        SensorVariable.HUMIDITY, SensorVariable.GAS -> String.format(locale, "%+.0f%%", diferencia)
    }
    return "$flecha $numero"
}

// Estadísticas de las últimas lecturas de una variable: mínimo, promedio y máximo.
data class ResumenLecturas(val cantidad: Int, val minimo: Double, val promedio: Double, val maximo: Double)

fun resumenDeLecturas(variable: SensorVariable, lecturas: List<SensorReading>): ResumenLecturas? {
    if (lecturas.isEmpty()) return null
    val valores = lecturas.map { it.valueOf(variable) }
    return ResumenLecturas(valores.size, valores.min(), valores.average(), valores.max())
}

fun formatResumen(variable: SensorVariable, r: ResumenLecturas?): String =
    if (r == null) "Aún no hay lecturas recientes"
    else "Últimas ${r.cantidad} lecturas · mín ${formatNumber(variable, r.minimo)} · " +
        "prom ${formatNumber(variable, r.promedio)} · máx ${formatNumber(variable, r.maximo)}"
