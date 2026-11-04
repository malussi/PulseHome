package com.example.pulsehome.model

import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

// Lógica de las pantallas nuevas (dispositivos propios, historial, resumen, notificaciones).
// Kotlin puro: se prueba sin Android.

// ---------- Dispositivos agregados por el usuario ----------

enum class TipoDispositivo(val clave: String, val etiqueta: String) {
    SENSOR("sensor", "Sensor"),
    ACTUADOR("actuador", "Actuador"),
    CELULAR("celular", "Celular");

    companion object {
        fun desdeClave(clave: String?): TipoDispositivo? = entries.firstOrNull { it.clave == clave }
    }
}

data class DispositivoPropio(
    val id: String,
    val tipo: TipoDispositivo,
    val nombre: String,
    val ubicacion: String
)

const val MAX_DISPOSITIVOS_PROPIOS = 10
private val TEXTO_DISPOSITIVO = Regex("^[\\p{L}\\p{N}][\\p{L}\\p{N} ._-]{1,29}$")
private val ID_DISPOSITIVO = Regex("^d-[A-Za-z0-9]{6}$")

fun errorNombreDispositivo(nombre: String): String? =
    if (TEXTO_DISPOSITIVO.matches(nombre.trim())) null
    else "El nombre debe tener entre 2 y 30 letras, números, espacios, punto o guion"

fun errorUbicacionDispositivo(ubicacion: String): String? =
    if (TEXTO_DISPOSITIVO.matches(ubicacion.trim())) null
    else "La ubicación debe tener entre 2 y 30 letras, números, espacios, punto o guion"

fun errorNuevoDispositivo(
    nombre: String,
    ubicacion: String,
    existentes: List<DispositivoPropio>
): String? =
    errorNombreDispositivo(nombre)
        ?: errorUbicacionDispositivo(ubicacion)
        ?: if (existentes.size >= MAX_DISPOSITIVOS_PROPIOS) {
            "Se alcanzó el máximo de $MAX_DISPOSITIVOS_PROPIOS dispositivos agregados"
        } else if (existentes.any { it.nombre.equals(nombre.trim(), ignoreCase = true) }) {
            "Ya hay un dispositivo con ese nombre"
        } else null

private const val ALFABETO_ID = "abcdefghijkmnpqrstuvwxyz23456789"

fun generarIdDispositivo(azar: Random = Random.Default): String =
    "d-" + (1..6).map { ALFABETO_ID[azar.nextInt(ALFABETO_ID.length)] }.joinToString("")

// Se guarda como texto, un dispositivo por línea: id|tipo|nombre|ubicacion.
// Los textos validados no pueden contener "|" ni saltos de línea.
fun codificarDispositivos(lista: List<DispositivoPropio>): String =
    lista.joinToString("\n") { "${it.id}|${it.tipo.clave}|${it.nombre}|${it.ubicacion}" }

fun decodificarDispositivos(texto: String?): List<DispositivoPropio> {
    if (texto.isNullOrBlank()) return emptyList()
    return texto.lines().mapNotNull { linea ->
        val partes = linea.split("|")
        if (partes.size != 4) return@mapNotNull null
        val tipo = TipoDispositivo.desdeClave(partes[1]) ?: return@mapNotNull null
        if (!ID_DISPOSITIVO.matches(partes[0])) return@mapNotNull null
        if (errorNombreDispositivo(partes[2]) != null || errorUbicacionDispositivo(partes[3]) != null) {
            return@mapNotNull null
        }
        DispositivoPropio(partes[0], tipo, partes[2], partes[3])
    }.take(MAX_DISPOSITIVOS_PROPIOS)
}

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

fun recomendacionDeAlerta(variable: SensorVariable, titulo: String, valor: Double? = null): String = when (variable) {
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
        "Usa un humidificador o deja un recipiente con agua en la habitación, y evita la calefacción directa. El aire muy seco reseca la piel y las vías respiratorias."
    SensorVariable.GAS ->
        "Ventila el lugar, evita encender luces o llamas y llama a la casa. Si el olor persiste, llama a Bomberos (132)."
}
