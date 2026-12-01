package com.example.pulsehome.model

import java.util.Calendar
import java.util.TimeZone

// Lógica de las pantallas nuevas (historial, resumen, notificaciones).
// Kotlin puro: se prueba sin Android.

// ---------- Preferencias de notificaciones ----------

data class PrefsNotificacion(
    val temperatura: Boolean = true,
    val humedad: Boolean = true,
    val gas: Boolean = true
) {
    fun permite(variable: SensorVariable): Boolean = when (variable) {
        SensorVariable.TEMPERATURE -> temperatura
        SensorVariable.HUMIDITY -> humedad
        SensorVariable.GAS -> gas
    }
}

// Alertas que se muestran: las que el usuario no silenció y que cumplen el filtro del historial.
fun filtrarAlertas(
    alertas: List<AlertEvent>,
    prefs: PrefsNotificacion,
    filtro: SensorVariable? = null
): List<AlertEvent> = alertas.filter {
    prefs.permite(it.variable) && (filtro == null || it.variable == filtro)
}

// ---------- Resumen semanal ----------

const val SIETE_DIAS_MS = 7L * 24 * 60 * 60 * 1000

data class ResumenAlertas(
    val total: Int,
    val porVariable: Map<SensorVariable, Int>,
    val ultima: AlertEvent?
)

fun resumenDeAlertas(
    alertas: List<AlertEvent>,
    ahoraMs: Long,
    ventanaMs: Long = SIETE_DIAS_MS
): ResumenAlertas {
    val enVentana = alertas.filter { ahoraMs - it.measuredAtMillis in 0..ventanaMs }
    return ResumenAlertas(
        total = enVentana.size,
        porVariable = SensorVariable.entries.associateWith { v -> enVentana.count { it.variable == v } },
        ultima = enVentana.maxByOrNull { it.measuredAtMillis }
    )
}

// ---------- Historial ----------

// "Hoy", "Ayer" o la fecha (dd/MM/aaaa) según el día en que ocurrió la alerta.
fun etiquetaDia(
    instanteMs: Long,
    ahoraMs: Long,
    zona: TimeZone = TimeZone.getDefault()
): String {
    val dias = Math.round((inicioDelDia(ahoraMs, zona) - inicioDelDia(instanteMs, zona)) / 86_400_000.0)
    if (dias <= 0L) return "Hoy"
    if (dias == 1L) return "Ayer"
    val c = Calendar.getInstance(zona).apply { timeInMillis = instanteMs }
    return "%02d/%02d/%04d".format(
        c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR)
    )
}

private fun inicioDelDia(ms: Long, zona: TimeZone): Long =
    Calendar.getInstance(zona).apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

// ---------- Detalle de alerta ----------

fun recomendacionDeAlerta(variable: SensorVariable, titulo: String, valor: Double? = null): String = when {
    // Un salto imposible de temperatura o humedad casi siempre es una falla del sensor.
    variable != SensorVariable.GAS && titulo.startsWith("Cambio brusco", ignoreCase = true) ->
        "El cambio fue demasiado rápido para ser real. Revisa que el sensor esté bien conectado y sin humedad en los cables. " +
            "Si el valor sigue raro, reinicia el sensor."
    else -> recomendacionPorVariable(variable, titulo, valor)
}

private fun recomendacionPorVariable(variable: SensorVariable, titulo: String, valor: Double?): String = when (variable) {
    SensorVariable.TEMPERATURE ->
        if (valor != null && valor >= PoliticaAvisos.TEMPERATURA_CRITICA) {
            // Con una temperatura así puede haber fuego: ventilar no es la respuesta.
            "Posible incendio. Sal del lugar, no uses el ascensor y llama a Bomberos (132)."
        } else if (titulo.contains("baja", ignoreCase = true)) {
            "Revisa que la calefacción funcione y que puertas y ventanas estén cerradas."
        } else {
            "Ventila el espacio y revisa que no haya estufas u otras fuentes de calor encendidas."
        }
    SensorVariable.HUMIDITY ->
        if (titulo.contains("alta", ignoreCase = true)) {
            "Ventila unos 10 minutos, evita secar ropa dentro y usa un deshumidificador si puedes. " +
                "La humedad alta favorece moho y ácaros."
        } else {
            "Usa un humidificador o deja un recipiente con agua en la habitación, y evita la calefacción directa. El aire muy seco reseca la piel y las vías respiratorias."
        }
    SensorVariable.GAS ->
        "Ventila el lugar, evita encender luces o llamas y llama a la casa. Si el olor persiste, llama a Bomberos (132)."
}
