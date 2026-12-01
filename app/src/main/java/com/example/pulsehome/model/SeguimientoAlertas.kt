package com.example.pulsehome.model

// Una variable que lleva fuera de rango el tiempo suficiente como para avisar al familiar.
// "critica" es true cuando la temperatura llega a un nivel que podría ser un incendio: en ese caso
// se avisa al instante, sin esperar el tiempo sostenido.
data class AlertaSostenida(
    val variable: SensorVariable,
    val valor: Double,
    val duracionMs: Long,
    val critica: Boolean = false
)

// Cuánto tiempo seguido debe estar fuera de rango cada variable antes de notificar al monitor.
// Una lectura mala aislada no avisa: si el problema sigue pasados unos minutos, el familiar puede
// llamar a la casa. Cada persona puede cambiar estos tiempos en Control de notificaciones.
object PoliticaAvisos {
    // Desde esta temperatura se avisa de inmediato: puede ser un incendio. (El DHT22 mide hasta 80 °C;
    // algunos sensores baratos solo llegan a 50 °C.)
    const val TEMPERATURA_CRITICA = 50.0

    // Opciones que puede elegir el usuario en Control de notificaciones (0 = al instante).
    val OPCIONES_MS = listOf(0L, 30_000L, 60_000L, 120_000L, 300_000L, 600_000L, 900_000L)

    private const val MINUTO = 60_000L

    // Cuánto debe estar el dispositivo sin conexión antes de avisar al familiar.
    fun esperaNodo(): Long = 3 * MINUTO

    fun tiempos(): Map<SensorVariable, Long> = mapOf(
        SensorVariable.GAS to 2 * MINUTO,
        SensorVariable.TEMPERATURE to 5 * MINUTO,
        SensorVariable.HUMIDITY to 10 * MINUTO
    )
}

// Lleva la cuenta de cuánto lleva cada variable fuera de rango. Entrega cada aviso una sola vez por
// episodio: si la variable vuelve a la normalidad, o el nodo se desconecta, la cuenta parte de cero.
// Kotlin puro: se prueba con pruebas unitarias.
// "tiempos" se consulta en cada lectura, así un cambio en Control de notificaciones se aplica al instante.
class SeguimientoAlertas(private val tiempos: () -> Map<SensorVariable, Long> = { PoliticaAvisos.tiempos() }) {
    private val desde = HashMap<SensorVariable, Long>()
    private val avisadas = HashSet<SensorVariable>()
    private var criticaAvisada = false

    // Variables que acaban de volver a la normalidad después de haber avisado (en la última llamada a actualizar).
    // Sirve para decirle a la persona "Gas volvió a la normalidad" y no dejar el aviso viejo colgado.
    var recuperadas: List<SensorVariable> = emptyList()
        private set

    // "lectura" es la última del nodo, o null si el nodo está desconectado.
    fun actualizar(lectura: SensorReading?, limites: LimitesAlerta = LimitesAlerta.POR_DEFECTO): List<AlertaSostenida> {
        recuperadas = emptyList()
        if (lectura == null) {
            desde.clear(); avisadas.clear(); criticaAvisada = false
            return emptyList()
        }
        val avisos = mutableListOf<AlertaSostenida>()
        val vueltas = mutableListOf<SensorVariable>()
        val esperas = tiempos()
        if (lectura.temperatureCelsius < PoliticaAvisos.TEMPERATURA_CRITICA) {
            criticaAvisada = false
        } else if (!criticaAvisada) {
            criticaAvisada = true
            avisadas.add(SensorVariable.TEMPERATURE) // el aviso normal de temperatura ya no hace falta
            avisos += AlertaSostenida(SensorVariable.TEMPERATURE, lectura.temperatureCelsius, 0L, critica = true)
        }
        for (variable in SensorVariable.entries) {
            if (!lectura.isOutOfRange(variable, limites)) {
                desde.remove(variable)
                if (avisadas.remove(variable)) vueltas += variable
                continue
            }
            val inicio = desde.getOrPut(variable) { lectura.measuredAtMillis }
            val duracion = lectura.measuredAtMillis - inicio
            val requerido = esperas[variable] ?: continue
            if (duracion >= requerido && avisadas.add(variable)) {
                avisos += AlertaSostenida(variable, lectura.valueOf(variable), duracion)
            }
        }
        recuperadas = vueltas
        return avisos
    }
}

// "20 s" o "5 min", para el texto de la notificación.
fun textoDuracion(ms: Long): String =
    if (ms < 60_000L) "${ms / 1_000} s" else "${ms / 60_000} min"

// Texto de cada opción de espera: "Al instante", "30 s", "1 min"...
fun etiquetaEspera(ms: Long): String = if (ms <= 0L) "Al instante" else textoDuracion(ms)

// Avisa una sola vez cuando el nodo sensor lleva un tiempo seguido sin conexión mientras el monitor
// sí tiene internet. Sin este aviso, un sensor caído sería un fallo silencioso: nadie sabría que la
// casa dejó de estar vigilada. Kotlin puro: se prueba con pruebas unitarias.
class SeguimientoNodo(private val espera: () -> Long = { PoliticaAvisos.esperaNodo() }) {
    private var desde: Long? = null
    private var avisado = false

    // Devuelve cuánto lleva sin conexión (ms) la primera vez que supera la espera, o null.
    fun actualizar(nodoSinConexion: Boolean, ahoraMs: Long): Long? {
        if (!nodoSinConexion) {
            desde = null; avisado = false
            return null
        }
        val inicio = desde ?: ahoraMs.also { desde = it }
        val duracion = ahoraMs - inicio
        if (duracion >= espera() && !avisado) {
            avisado = true
            return duracion
        }
        return null
    }
}
