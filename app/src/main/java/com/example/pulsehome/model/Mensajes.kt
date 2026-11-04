package com.example.pulsehome.model

// Mensajes que viajan por MQTT entre el nodo sensor simulado y el monitor.
// Todo este archivo es Kotlin puro (sin Android) para poder probarlo con pruebas unitarias.
// Los mensajes son JSON planos; todo lo que llega de la red se valida antes de usarse.

// Rol que cumple cada celular en la demostración.
enum class Rol(val clave: String, val etiqueta: String) {
    NODO_SENSOR("nodo", "Sensor de la casa (simulado)"),
    MONITOR("monitor", "Monitor");

    companion object {
        fun desdeClave(clave: String?): Rol = entries.firstOrNull { it.clave == clave } ?: MONITOR
    }
}

// Temas MQTT de un hogar. El código de hogar separa una casa de otra en el broker.
object Temas {
    const val RAIZ = "pulsehome"
    fun lecturas(codigo: String) = "$RAIZ/$codigo/lecturas"
    fun comandos(codigo: String) = "$RAIZ/$codigo/comandos"
    fun estado(codigo: String) = "$RAIZ/$codigo/estado"
    fun config(codigo: String) = "$RAIZ/$codigo/config"
}

// ---------- JSON plano mínimo ----------

// Convierte {"a":"x","b":1.5} en un mapa de texto. Devuelve null si el formato no es válido.
// Solo acepta claves y valores simples (texto sin comillas internas o números).
// Rechaza anidados, listas y mensajes demasiado largos.
fun leerJsonPlano(texto: String): Map<String, String>? {
    if (texto.length > MAX_LARGO_MENSAJE) return null
    val limpio = texto.trim()
    if (!limpio.startsWith("{") || !limpio.endsWith("}")) return null
    val cuerpo = limpio.substring(1, limpio.length - 1).trim()
    if (cuerpo.isEmpty()) return emptyMap()
    val resultado = LinkedHashMap<String, String>()

    val coincidencias = PAR_JSON.findAll(cuerpo).toList()
    // La suma de lo reconocido debe cubrir todo el cuerpo: si sobra algo, el mensaje es inválido.
    val reconstruido = coincidencias.joinToString(",") { it.value.trim() }
    if (reconstruido.replace(" ", "") != cuerpo.replace(" ", "")) return null
    for (m in coincidencias) {
        val clave = m.groupValues[1]
        val valor = if (m.groupValues[2].isNotEmpty()) m.groupValues[2] else m.groupValues[3]
        if (resultado.containsKey(clave)) return null
        resultado[clave] = valor
    }
    return resultado
}

private const val MAX_LARGO_MENSAJE = 512
private val PAR_JSON = Regex("\"([A-Za-z0-9_]{1,24})\"\\s*:\\s*(?:\"([A-Za-z0-9_\\-.: ]{0,64})\"|(-?[0-9]{1,15}(?:\\.[0-9]{1,6})?))")

private fun texto(v: String) = "\"$v\""

// ---------- Lecturas del nodo sensor ----------

// Rangos físicos posibles de los sensores. Fuera de ellos el mensaje se descarta.
private val RANGO_TEMPERATURA = -40.0..85.0
private val RANGO_HUMEDAD = 0.0..100.0
private val RANGO_GAS = 0.0..100.0

fun codificarLectura(lectura: SensorReading): String =
    "{\"t\":${lectura.temperatureCelsius},\"h\":${lectura.relativeHumidity}," +
        "\"g\":${lectura.gasPercent},\"ts\":${lectura.measuredAtMillis}}"

fun decodificarLectura(json: String): SensorReading? {
    val campos = leerJsonPlano(json) ?: return null
    val t = campos["t"]?.toDoubleOrNull() ?: return null
    val h = campos["h"]?.toDoubleOrNull() ?: return null
    val g = campos["g"]?.toDoubleOrNull() ?: return null
    val ts = campos["ts"]?.toLongOrNull() ?: return null
    if (t !in RANGO_TEMPERATURA || h !in RANGO_HUMEDAD || g !in RANGO_GAS || ts <= 0L) return null
    return SensorReading(t, h, g, ts)
}

// ---------- Estado del nodo ----------

enum class EstadoNodo(val clave: String) {
    CONECTADO("conectado"), DESCONECTADO("desconectado");

    companion object {
        fun desdeClave(clave: String?): EstadoNodo? = entries.firstOrNull { it.clave == clave }
    }
}

// Mensaje retenido en "estado": también es el testamento (last will) del nodo.
fun codificarEstadoNodo(estado: EstadoNodo): String = "{\"nodo\":${texto(estado.clave)}}"

fun decodificarEstadoNodo(json: String): EstadoNodo? =
    EstadoNodo.desdeClave(leerJsonPlano(json)?.get("nodo"))

// ---------- Comandos del monitor hacia el nodo ----------

enum class TipoComando(val clave: String) {
    ALARMA("alarma"),
    UMBRAL_GAS("umbral_gas"),
    ESCENARIO("escenario");

    companion object {
        fun desdeClave(clave: String?): TipoComando? = entries.firstOrNull { it.clave == clave }
    }
}

// Escenarios que el nodo simulado sabe reproducir.
enum class Escenario(val clave: String, val etiqueta: String) {
    NORMAL("normal", "Normal"),
    TEMPERATURA_ALTA("temperatura_alta", "Temperatura alta"),
    HUMEDAD_BAJA("humedad_baja", "Humedad baja"),
    FUGA_GAS("fuga_gas", "Fuga de gas"),
    INCENDIO("incendio", "Posible incendio");

    companion object {
        fun desdeClave(clave: String?): Escenario? = entries.firstOrNull { it.clave == clave }
    }
}

// Cada comando lleva un id único: si llega repetido (QoS 1 puede duplicar), el nodo lo ignora.
data class Comando(val id: String, val tipo: TipoComando, val valor: String, val ts: Long)

private val ID_COMANDO = Regex("^[A-Za-z0-9-]{1,36}$")

fun valorDeComandoValido(tipo: TipoComando, valor: String): Boolean = when (tipo) {
    TipoComando.ALARMA -> valor == "activar" || valor == "silenciar"
    TipoComando.UMBRAL_GAS -> valor.toIntOrNull()?.let(::esUmbralGasValido) == true
    // "auto" devuelve el simulador a su ciclo automático.
    TipoComando.ESCENARIO -> valor == "auto" || Escenario.desdeClave(valor) != null
}

fun codificarComando(c: Comando): String =
    "{\"id\":${texto(c.id)},\"cmd\":${texto(c.tipo.clave)},\"valor\":${texto(c.valor)},\"ts\":${c.ts}}"

fun decodificarComando(json: String): Comando? {
    val campos = leerJsonPlano(json) ?: return null
    val id = campos["id"]?.takeIf { ID_COMANDO.matches(it) } ?: return null
    val tipo = TipoComando.desdeClave(campos["cmd"]) ?: return null
    val valor = campos["valor"] ?: return null
    val ts = campos["ts"]?.toLongOrNull()?.takeIf { it > 0L } ?: return null
    if (!valorDeComandoValido(tipo, valor)) return null
    return Comando(id, tipo, valor, ts)
}

// ---------- Confirmación del nodo ----------

data class Confirmacion(val idComando: String, val aceptado: Boolean)

fun codificarConfirmacion(c: Confirmacion): String =
    "{\"conf\":${texto(c.idComando)},\"res\":${texto(if (c.aceptado) "ok" else "rechazado")}}"

fun decodificarConfirmacion(json: String): Confirmacion? {
    val campos = leerJsonPlano(json) ?: return null
    val id = campos["conf"]?.takeIf { ID_COMANDO.matches(it) } ?: return null
    return when (campos["res"]) {
        "ok" -> Confirmacion(id, true)
        "rechazado" -> Confirmacion(id, false)
        else -> null
    }
}

// ---------- Configuración vigente del nodo ----------
// El nodo la publica (retenida) cada vez que cambia. Así un monitor que se conecta o se reinicia
// sabe en qué estado están la alarma, el umbral y el escenario.

fun codificarConfig(a: ActuadoresNodo): String =
    "{\"alarma\":${texto(if (a.alarmaActiva) "activar" else "silenciar")}," +
        "\"umbral\":${texto(a.umbralGasPorcentaje.toString())}," +
        "\"escenario\":${texto(a.escenario?.clave ?: "auto")}}"

fun decodificarConfig(json: String): ActuadoresNodo? {
    val c = leerJsonPlano(json) ?: return null
    val alarma = c["alarma"]?.takeIf { it == "activar" || it == "silenciar" } ?: return null
    val umbral = c["umbral"]?.toIntOrNull()?.takeIf { esUmbralGasValido(it) } ?: return null
    val claveEscenario = c["escenario"] ?: return null
    val escenario = if (claveEscenario == "auto") null else Escenario.desdeClave(claveEscenario) ?: return null
    return ActuadoresNodo(alarma == "activar", umbral, escenario)
}
