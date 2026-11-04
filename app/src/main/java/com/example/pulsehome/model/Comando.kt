package com.example.pulsehome.model

// Estados por los que pasa una orden enviada desde la pantalla Activador.
enum class EstadoComando(val etiqueta: String) {
    ENVIANDO("Enviando..."),
    CONFIRMADO("Confirmado"),
    RECHAZADO("Rechazado"),
    SIN_RESPUESTA("Sin respuesta")
}

// Límites del umbral de gas, en % del LEL (alarma baja desde 10 %, la alta no supera 40 %).
const val UMBRAL_GAS_MIN = 10
const val UMBRAL_GAS_MAX = 40

// El código de hogar define el tema MQTT de cada casa: de 6 a 32 letras, números o guion.
private val CODIGO_HOGAR = Regex("^[A-Za-z0-9-]{6,32}$")

fun esCodigoHogarValido(codigo: String): Boolean = CODIGO_HOGAR.matches(codigo)

// Un código demasiado simple (solo números o casi un solo carácter repetido) se adivina fácil,
// y es lo único que separa un hogar de otro en el broker. Se rechaza al escribirlo a mano.
fun esCodigoDebil(codigo: String): Boolean =
    codigo.all { it.isDigit() } || codigo.replace("-", "").toSet().size <= 2

fun esUmbralGasValido(porcentajeLel: Int): Boolean = porcentajeLel in UMBRAL_GAS_MIN..UMBRAL_GAS_MAX
