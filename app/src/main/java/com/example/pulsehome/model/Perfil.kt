package com.example.pulsehome.model

// Datos de la cuenta y reglas de acceso que no dependen de Android ni de Firebase.
// Kotlin puro: se prueba con pruebas unitarias.

// Perfil que se guarda en Firestore, en el documento users/{uid}.
data class PerfilUsuario(
    val nombre: String,
    val correo: String
)

// Convierte el perfil en el mapa que se escribe en Firestore (solo campos conocidos).
fun perfilAMapa(p: PerfilUsuario): Map<String, Any> = buildMap {
    put("nombre", p.nombre)
    put("correo", p.correo)
}

// Lee un documento de Firestore. Todo lo que viene de la nube se valida: un campo inválido
// se descarta en vez de usarse.
fun perfilDesdeMapa(datos: Map<String, Any?>?, correoRespaldo: String = ""): PerfilUsuario? {
    if (datos == null) return null
    val nombre = (datos["nombre"] as? String)?.trim()?.takeIf { esNombreValido(it) } ?: return null
    val correo = (datos["correo"] as? String)?.trim()?.takeIf { esCorreoValido(it) } ?: correoRespaldo
    return PerfilUsuario(nombre, correo)
}

// Mensajes para el usuario según el código de error de Firebase Authentication.
// Para el login se usa el mismo mensaje cuando el correo no existe o la contraseña es incorrecta:
// así nadie puede descubrir qué correos tienen cuenta.
fun mensajeDeErrorAuth(codigo: String?): String = when (codigo) {
    "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
        "Correo o contraseña incorrectos"
    "ERROR_INVALID_EMAIL" -> "El correo no tiene un formato válido"
    "ERROR_EMAIL_ALREADY_IN_USE" -> "Ya existe una cuenta con ese correo"
    "ERROR_WEAK_PASSWORD" -> "La contraseña es demasiado débil"
    "ERROR_USER_MISMATCH" -> "Esa cuenta de Google no es la de esta sesión"
    "ERROR_USER_DISABLED" -> "Esta cuenta está deshabilitada"
    "ERROR_TOO_MANY_REQUESTS" -> "Demasiados intentos. Espera unos minutos e inténtalo de nuevo"
    "ERROR_REQUIRES_RECENT_LOGIN" -> "Por seguridad, vuelve a iniciar sesión para hacer este cambio"
    "ERROR_NETWORK_REQUEST_FAILED" -> "Sin conexión a internet. Revisa tu red e inténtalo de nuevo"
    else -> "No se pudo completar la operación. Inténtalo de nuevo"
}

// Protección contra adivinar contraseñas: tras MAX_INTENTOS fallos seguidos, el login queda
// bloqueado BLOQUEO_MS milisegundos. Es una barrera adicional a la de Firebase.
class LimiteIntentos(
    private val maxIntentos: Int = 5,
    private val bloqueoMs: Long = 30_000L
) {
    private var fallos = 0
    private var bloqueadoHasta = 0L

    // Segundos que faltan para poder reintentar (0 si se puede intentar ahora).
    fun segundosRestantes(ahoraMs: Long): Int =
        if (ahoraMs >= bloqueadoHasta) 0 else ((bloqueadoHasta - ahoraMs + 999) / 1000).toInt()

    fun registrarFallo(ahoraMs: Long) {
        fallos++
        if (fallos >= maxIntentos) {
            bloqueadoHasta = ahoraMs + bloqueoMs
            fallos = 0
        }
    }

    fun registrarExito() {
        fallos = 0
        bloqueadoHasta = 0L
    }
}

// Códigos de Firebase que significan "la contraseña o el usuario no coinciden".
fun esErrorDeCredencial(codigo: String?): Boolean = codigo in setOf(
    "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND"
)

// Firebase guarda los correos en minúscula; se normaliza antes de enviarlo.
fun normalizarCorreo(correo: String): String = correo.trim().lowercase(java.util.Locale.ROOT)
