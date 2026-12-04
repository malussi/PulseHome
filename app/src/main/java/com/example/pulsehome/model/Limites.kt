package com.example.pulsehome.model

// Límites de alerta de un dispositivo. Cada variable tiene dos niveles:
//  - Aviso (amarillo): sale del rango cómodo. Se ve en la app, sin notificación.
//  - Alerta (roja): sale del rango seguro. Queda en el historial y avisa al familiar.
// Los valores recomendados dependen de la zona del país y de la estación (ver recomendados).
// Kotlin puro: se prueba con pruebas unitarias.

enum class NivelAlerta { NORMAL, AVISO, ALERTA }

// Agrupación de diseño del país. La clave es la que se guarda en la Realtime Database.
enum class Zona(val clave: String, val etiqueta: String, val detalle: String) {
    NORTE("norte", "Norte", "Arica a Coquimbo"),
    CENTRO("centro", "Centro", "Valparaíso a Maule"),
    SUR("sur", "Sur", "Ñuble a Los Lagos"),
    AUSTRAL("austral", "Austral", "Aysén y Magallanes");

    companion object {
        fun deClave(clave: String?): Zona? = entries.firstOrNull { it.clave == clave }
    }
}

enum class Estacion(val etiqueta: String) {
    VERANO("verano"), OTONO("otoño"), INVIERNO("invierno"), PRIMAVERA("primavera");

    companion object {
        // Mes del 1 al 12. Verano dic a feb, otoño mar a may, invierno jun a ago, primavera sep a nov.
        fun deMes(mes: Int): Estacion = when (mes) {
            12, 1, 2 -> VERANO
            3, 4, 5 -> OTONO
            6, 7, 8 -> INVIERNO
            else -> PRIMAVERA
        }
    }
}

// Umbral de gas en % sobre el aire limpio del lugar (no es una concentración calibrada). Los detectores certificados alarman entre 10 y 25 % del LEL.
const val UMBRAL_GAS_MIN = 10
const val UMBRAL_GAS_MAX = 40
const val UMBRAL_GAS_RECOMENDADO_MAX = 25
const val UMBRAL_GAS_POR_DEFECTO = 10

fun esUmbralGasValido(porcentajeLel: Int): Boolean = porcentajeLel in UMBRAL_GAS_MIN..UMBRAL_GAS_MAX

data class LimitesAlerta(
    val tempAvisoMin: Double,
    val tempAvisoMax: Double,
    val tempAlertaMin: Double,
    val tempAlertaMax: Double,
    val humAvisoMin: Double,
    val humAvisoMax: Double,
    val humAlertaMin: Double,
    val humAlertaMax: Double,
    val gasAlertaPorcentaje: Int
) {
    fun nivelTemperatura(valor: Double): NivelAlerta = when {
        valor < tempAlertaMin || valor > tempAlertaMax -> NivelAlerta.ALERTA
        valor < tempAvisoMin || valor > tempAvisoMax -> NivelAlerta.AVISO
        else -> NivelAlerta.NORMAL
    }

    fun nivelHumedad(valor: Double): NivelAlerta = when {
        valor < humAlertaMin || valor > humAlertaMax -> NivelAlerta.ALERTA
        valor < humAvisoMin || valor > humAvisoMax -> NivelAlerta.AVISO
        else -> NivelAlerta.NORMAL
    }

    // El gas no tiene aviso intermedio: desde el umbral es una alerta.
    fun nivelGas(valor: Double): NivelAlerta =
        if (valor >= gasAlertaPorcentaje) NivelAlerta.ALERTA else NivelAlerta.NORMAL

    fun nivelDe(variable: SensorVariable, lectura: SensorReading): NivelAlerta = when (variable) {
        SensorVariable.TEMPERATURE -> nivelTemperatura(lectura.temperatureCelsius)
        SensorVariable.HUMIDITY -> nivelHumedad(lectura.relativeHumidity)
        SensorVariable.GAS -> nivelGas(lectura.gasPercent)
    }

    companion object {
        // Valores neutros para un dispositivo sin límites guardados (no se eligió zona).
        val POR_DEFECTO = LimitesAlerta(
            tempAvisoMin = 18.0, tempAvisoMax = 27.0, tempAlertaMin = 16.0, tempAlertaMax = 30.0,
            humAvisoMin = 30.0, humAvisoMax = 60.0, humAlertaMin = 25.0, humAlertaMax = 70.0,
            gasAlertaPorcentaje = UMBRAL_GAS_POR_DEFECTO
        )
    }
}

// Límites recomendados por zona y estación. El piso de frío (aviso 18 °C, alerta 16 °C) viene de la OMS
// y casi no cambia entre zonas. El techo de calor y de humedad sí cambia con el clima. Las cifras por
// zona son criterio de diseño: ninguna fuente publica límites de alerta por zona.
fun recomendados(zona: Zona, estacion: Estacion): LimitesAlerta {
    // Temperatura: aviso máximo y alerta máxima.
    val (avisoMax, alertaMax) = when (zona) {
        Zona.NORTE -> if (estacion == Estacion.INVIERNO) 25.0 to 28.0 else 27.0 to 30.0
        Zona.CENTRO -> when (estacion) {
            Estacion.VERANO -> 28.0 to 32.0
            Estacion.INVIERNO -> 25.0 to 28.0
            else -> 27.0 to 30.0
        }
        Zona.SUR -> when (estacion) {
            Estacion.VERANO -> 27.0 to 30.0
            else -> 25.0 to 28.0
        }
        Zona.AUSTRAL -> 25.0 to 28.0
    }
    // Humedad: aviso máximo y alerta máxima.
    val (humAvisoMax, humAlertaMax) = when {
        zona == Zona.NORTE -> 65.0 to 70.0
        estacion == Estacion.OTONO || estacion == Estacion.INVIERNO -> 60.0 to 70.0
        else -> 60.0 to 65.0
    }
    return LimitesAlerta(
        tempAvisoMin = 18.0, tempAvisoMax = avisoMax, tempAlertaMin = 16.0, tempAlertaMax = alertaMax,
        humAvisoMin = 30.0, humAvisoMax = humAvisoMax, humAlertaMin = 25.0, humAlertaMax = humAlertaMax,
        gasAlertaPorcentaje = UMBRAL_GAS_POR_DEFECTO
    )
}

// Resultado de revisar unos límites. "errores" impiden guardar. "advertencias" dejan guardar
// si la persona confirma, porque el valor es posible pero poco común.
data class ResultadoValidacion(val errores: List<String>, val advertencias: List<String>) {
    val valido: Boolean get() = errores.isEmpty()
}

fun validarLimites(l: LimitesAlerta): ResultadoValidacion {
    val errores = mutableListOf<String>()
    val avisos = mutableListOf<String>()

    val temperaturas = listOf(l.tempAvisoMin, l.tempAvisoMax, l.tempAlertaMin, l.tempAlertaMax)
    val humedades = listOf(l.humAvisoMin, l.humAvisoMax, l.humAlertaMin, l.humAlertaMax)
    if (temperaturas.any { !it.isFinite() || it < 10.0 || it > 40.0 }) {
        errores += "Hay una temperatura poco realista para una casa. Usa valores entre 10 y 40 °C."
    }
    if (humedades.any { !it.isFinite() || it < 20.0 || it > 80.0 }) {
        errores += "Hay una humedad poco realista para una casa. Usa valores entre 20 y 80 %."
    }
    if (!esUmbralGasValido(l.gasAlertaPorcentaje)) {
        errores += "El umbral de gas es poco realista. Usa un valor entre $UMBRAL_GAS_MIN y $UMBRAL_GAS_MAX %."
    }
    if (l.tempAvisoMin >= l.tempAvisoMax) errores += "En temperatura, el mínimo de aviso debe ser menor que el máximo."
    if (l.tempAlertaMin > l.tempAvisoMin) errores += "En temperatura, la alerta de frío no puede ser mayor que el aviso de frío."
    if (l.tempAlertaMax < l.tempAvisoMax) errores += "En temperatura, la alerta de calor no puede ser menor que el aviso de calor."
    if (l.humAvisoMin >= l.humAvisoMax) errores += "En humedad, el mínimo de aviso debe ser menor que el máximo."
    if (l.humAlertaMin > l.humAvisoMin) errores += "En humedad, la alerta de aire seco no puede ser mayor que el aviso."
    if (l.humAlertaMax < l.humAvisoMax) errores += "En humedad, la alerta de humedad alta no puede ser menor que el aviso."
    if (errores.isNotEmpty()) return ResultadoValidacion(errores, emptyList())

    if (l.tempAvisoMin < 16.0) avisos += "Un aviso de frío bajo 16 °C es poco común. Se recomienda 18 °C, el mínimo de la OMS."
    if (l.tempAlertaMin < 14.0) avisos += "Una alerta de frío bajo 14 °C llegaría tarde. Se recomienda 16 °C."
    if (l.tempAvisoMax > 30.0) avisos += "Un aviso de calor sobre 30 °C es poco común. Se recomienda entre 25 y 28 °C."
    if (l.tempAlertaMax > 34.0) avisos += "Una alerta de calor sobre 34 °C llegaría tarde. Se recomienda entre 28 y 32 °C."
    if (l.humAvisoMin < 25.0) avisos += "Un aviso de aire seco bajo 25 % es poco común. Se recomienda 30 %."
    if (l.humAvisoMax > 70.0) avisos += "Humedad sobre 70 % favorece hongos y condensación. Se recomienda hasta 60 %."
    if (l.humAlertaMax > 75.0) avisos += "Una alerta de humedad sobre 75 % llegaría tarde. Se recomienda 65 a 70 %."
    if (l.gasAlertaPorcentaje > UMBRAL_GAS_RECOMENDADO_MAX) {
        avisos += "Un umbral de gas sobre $UMBRAL_GAS_RECOMENDADO_MAX % es más permisivo que los detectores certificados. Se recomienda 10 %."
    }
    return ResultadoValidacion(emptyList(), avisos)
}

// Texto corto de lo recomendado, para el formulario: "Temperatura 18 a 28 °C, humedad 30 a 60 %, gas desde 10 %".
fun resumenDeLimites(l: LimitesAlerta): String =
    "Temperatura ${formatoNumero(l.tempAvisoMin)} a ${formatoNumero(l.tempAvisoMax)} °C " +
        "(alerta bajo ${formatoNumero(l.tempAlertaMin)} o sobre ${formatoNumero(l.tempAlertaMax)}), " +
        "humedad ${formatoNumero(l.humAvisoMin)} a ${formatoNumero(l.humAvisoMax)} % " +
        "(alerta bajo ${formatoNumero(l.humAlertaMin)} o sobre ${formatoNumero(l.humAlertaMax)}), " +
        "gas desde ${l.gasAlertaPorcentaje} %"

// 18.0 se escribe "18" y 18.5 se escribe "18.5".
fun formatoNumero(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
