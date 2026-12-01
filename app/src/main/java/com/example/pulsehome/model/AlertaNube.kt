package com.example.pulsehome.model

// Las alertas que se guardan en Cloud Firestore (users/{uid}/alertas) y las reglas para
// juntarlas con las de la sesión actual. Kotlin puro: se prueba con pruebas unitarias.

// Dónde se guardan y se leen las alertas del usuario. La implementación real usa Firestore;
// en las pruebas se usa una falsa.
interface AlertasRepositorio {
    // Las alertas más recientes primero. Si no hay red o no hay sesión, devuelve una lista vacía.
    suspend fun cargar(max: Int): List<AlertEvent>

    // Guarda una alerta nueva. No espera respuesta: si falla, la app sigue funcionando.
    fun guardar(alerta: AlertEvent)
}

// Repositorio que no guarda nada (para pruebas o si no hay nube).
object SinAlertasGuardadas : AlertasRepositorio {
    override suspend fun cargar(max: Int): List<AlertEvent> = emptyList()
    override fun guardar(alerta: AlertEvent) = Unit
}

const val MAX_HISTORIAL = 50
private const val LARGO_MAX_TITULO = 60

// Identificador de una alerta: sirve como id del documento, así guardar la misma dos veces
// no crea un duplicado.
fun claveAlerta(a: AlertEvent): String = "${a.variable.name}_${a.measuredAtMillis}"

fun alertaAMapa(a: AlertEvent): Map<String, Any> = mapOf(
    "variable" to a.variable.name,
    "valor" to a.value,
    "ts" to a.measuredAtMillis,
    "titulo" to a.title
)

// Lee una alerta de la nube. Lo que venga mal formado se descarta (nunca llega a pantalla).
fun alertaDesdeMapa(datos: Map<String, Any?>?): AlertEvent? {
    if (datos == null) return null
    val variable = SensorVariable.entries.firstOrNull { it.name == datos["variable"] } ?: return null
    val valor = (datos["valor"] as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: return null
    val ts = (datos["ts"] as? Number)?.toLong()?.takeIf { it > 0 } ?: return null
    val titulo = (datos["titulo"] as? String)?.trim()?.takeIf { it.isNotEmpty() && it.length <= LARGO_MAX_TITULO }
        ?: return null
    return AlertEvent(variable, valor, ts, titulo)
}

// Junta las alertas de la sesión con las guardadas: sin repetidas, la más reciente primero.
fun combinarAlertas(sesion: List<AlertEvent>, guardadas: List<AlertEvent>, max: Int = MAX_HISTORIAL): List<AlertEvent> =
    (sesion + guardadas)
        .distinctBy { claveAlerta(it) }
        .sortedByDescending { it.measuredAtMillis }
        .take(max)

// Límite de escrituras: cada tipo de alerta se guarda en la nube como máximo una vez cada
// INTERVALO_GUARDADO_MS. Un sensor que oscila puede generar alertas cada pocos segundos y el plan gratuito de
// Firebase tiene un tope diario de escrituras. En pantalla se siguen mostrando todas.
const val INTERVALO_GUARDADO_MS = 5 * 60 * 1000L

class LimiteGuardado(private val intervaloMs: Long = INTERVALO_GUARDADO_MS) {
    private val ultimo = HashMap<SensorVariable, Long>()

    // true si esta alerta se puede guardar ahora (y deja anotado que se guardó).
    fun permite(alerta: AlertEvent): Boolean {
        val anterior = ultimo[alerta.variable]
        if (anterior != null && alerta.measuredAtMillis - anterior < intervaloMs) return false
        ultimo[alerta.variable] = alerta.measuredAtMillis
        return true
    }
}
