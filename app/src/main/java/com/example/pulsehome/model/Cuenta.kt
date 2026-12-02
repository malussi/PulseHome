package com.example.pulsehome.model

// Validaciones de los formularios de cuenta. Kotlin puro (sin Android), con pruebas unitarias.
// Cada función devuelve null si todo está bien, o el mensaje que se muestra al usuario.

private val NOMBRE = Regex("^\\p{L}[\\p{L} .'-]{2,59}$")
// Parte local sin puntos al inicio, al final ni seguidos. Dominio con etiquetas que no empiezan
// ni terminan en guion, y una terminación de 2 a 24 letras.
private val CORREO = Regex(
    "^[A-Za-z0-9_%+-]+(\\.[A-Za-z0-9_%+-]+)*@" +
        "([A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?\\.)+[A-Za-z]{2,24}$"
)

const val LARGO_MIN_CONTRASENA = 8
const val LARGO_MAX_CONTRASENA = 64

// Además del formato, el nombre debe tener al menos 3 letras (no vale "A..").
fun esNombreValido(nombre: String): Boolean =
    NOMBRE.matches(nombre.trim()) && nombre.count { it.isLetter() } >= 3

fun esCorreoValido(correo: String): Boolean =
    correo.trim().length <= 254 && correo.trim().substringBefore('@').length <= 64 &&
        CORREO.matches(correo.trim())

fun errorNombre(nombre: String): String? =
    if (esNombreValido(nombre)) null else "Escribe tu nombre (mínimo 3 letras, sin números)"

fun errorCorreo(correo: String): String? =
    if (esCorreoValido(correo)) null else "Escribe un correo válido, por ejemplo nombre@correo.cl"

// Reglas de contraseña: entre 8 y 64 caracteres, con al menos una letra y un número.
fun errorContrasena(contrasena: String): String? = when {
    contrasena.length < LARGO_MIN_CONTRASENA ->
        "La contraseña debe tener al menos $LARGO_MIN_CONTRASENA caracteres"
    contrasena.length > LARGO_MAX_CONTRASENA ->
        "La contraseña no puede superar los $LARGO_MAX_CONTRASENA caracteres"
    contrasena.none { it.isLetter() } -> "La contraseña debe incluir al menos una letra"
    contrasena.none { it.isDigit() } -> "La contraseña debe incluir al menos un número"
    else -> null
}

// Dominios de correo autorizados para crear una cuenta. Es la misma lista que usan las reglas de
// Firebase (Realtime Database y Firestore): si se cambia aquí, hay que cambiarla también allá.
val DOMINIOS_PERMITIDOS = setOf(
    "gmail.com", "googlemail.com", "outlook.com", "outlook.cl", "hotmail.com", "hotmail.cl",
    "live.com", "live.cl", "msn.com", "yahoo.com", "yahoo.es", "ymail.com", "icloud.com", "me.com",
    "proton.me", "protonmail.com", "inacapmail.cl", "inacap.cl", "pulsehome.cl"
)

fun esDominioPermitido(correo: String): Boolean =
    correo.trim().substringAfterLast('@', "").lowercase(java.util.Locale.ROOT) in DOMINIOS_PERMITIDOS

// Se usa solo en el registro (no en el login, para no bloquear cuentas que ya existen).
fun errorDominio(correo: String): String? =
    if (esDominioPermitido(correo)) null
    else "Ese correo no está autorizado. Usa Gmail, Outlook, Hotmail, Yahoo, iCloud o un correo de INACAP"

fun errorRegistro(nombre: String, correo: String, contrasena: String, repetir: String): String? =
    errorNombre(nombre)
        ?: errorCorreo(correo)
        ?: errorContrasena(contrasena)
        ?: if (contrasena != repetir) "Las contraseñas no coinciden" else null

fun errorCambioContrasena(actual: String, nueva: String, repetir: String): String? = when {
    actual.isEmpty() -> "Escribe tu contraseña actual"
    else -> errorContrasena(nueva)
        ?: if (nueva == actual) "La contraseña nueva debe ser distinta de la actual"
        else if (nueva != repetir) "Las contraseñas no coinciden"
        else null
}

// Iniciales para el avatar: primera letra de las dos primeras palabras ("Jorge López" -> "JL").
fun iniciales(nombre: String): String {
    val letras = nombre.trim().split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .mapNotNull { palabra -> palabra.firstOrNull { it.isLetter() } }
    return if (letras.isEmpty()) "?" else letras.joinToString("").uppercase()
}
