package com.example.pulsehome.model

import kotlin.random.Random

// Estado de los actuadores que el nodo sensor simulado tiene en este momento.
// En la EV3 estos valores serán los de la alarma y los umbrales reales del ESP32.
// El prototipo solo alerta: no corta el suministro de gas (ver limitaciones en el informe).
data class ActuadoresNodo(
    val alarmaActiva: Boolean = false,
    val umbralGasPorcentaje: Int = 20,
    val escenario: Escenario? = null // null = el simulador recorre las fases solo
)

// Entrega el estado nuevo después de aplicar un comando ya validado.
fun ActuadoresNodo.aplicar(comando: Comando): ActuadoresNodo = when (comando.tipo) {
    TipoComando.ALARMA -> copy(alarmaActiva = comando.valor == "activar")
    TipoComando.UMBRAL_GAS -> copy(umbralGasPorcentaje = comando.valor.toInt())
    TipoComando.ESCENARIO -> copy(escenario = Escenario.desdeClave(comando.valor))
}

// Fase del simulador que reproduce cada escenario (ver simulatedSnapshot).
fun Escenario.faseDelSimulador(): Int = when (this) {
    Escenario.NORMAL -> 0
    Escenario.TEMPERATURA_ALTA -> 2
    Escenario.HUMEDAD_BAJA -> 3
    Escenario.FUGA_GAS -> 4
    Escenario.INCENDIO -> 6 // solo se alcanza forzando el escenario, el ciclo automático no pasa por aquí
}

// Un comando solo vale si su hora está cerca de la hora actual: evita que alguien reenvíe
// más tarde un mensaje que capturó (ataque de repetición). La ventana es de 10 minutos para
// tolerar que dos celulares tengan la hora algo desfasada; el id único evita repeticiones dentro de ella.
const val VENTANA_COMANDO_MS = 600_000L

fun comandoVigente(comando: Comando, ahoraMs: Long): Boolean =
    kotlin.math.abs(ahoraMs - comando.ts) <= VENTANA_COMANDO_MS

// Código de hogar aleatorio con el formato PH-XXXX (sin letras ni números que se confunden).
private const val ALFABETO_CODIGO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

fun generarCodigoHogar(azar: Random = Random.Default): String =
    "PH-" + (1..6).map { ALFABETO_CODIGO[azar.nextInt(ALFABETO_CODIGO.length)] }.joinToString("")
