package com.example.pulsehome.data

import com.example.pulsehome.model.ConfigDispositivo
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.UMBRAL_GAS_MAX
import com.example.pulsehome.model.UMBRAL_GAS_MIN
import com.example.pulsehome.model.Zona
import com.example.pulsehome.model.esUmbralGasValido
import com.example.pulsehome.model.validarLimites

// Los datos de un dispositivo viven en dos bases, según su tipo:
//  - Cloud Firestore (datos estáticos): users/{uid}/devices/{id} con name y location.
//  - Realtime Database (datos dinámicos): users/{uid}/devices/{id} con connected, reading y, opcional, config.
// Estas funciones son puras (no usan Firebase), por eso se pueden probar con pruebas unitarias.

// Parte estática de un dispositivo, leída de Firestore.
internal data class DispositivoEstatico(val id: String, val name: String, val location: String)

// Parte dinámica de un dispositivo, leída de la Realtime Database.
internal data class DatoDinamico(
    val connected: Boolean,
    val reading: SensorReading?,
    val config: ConfigDispositivo? = null
)

// Documento de Firestore: name y location (texto). El id es el id del documento.
internal fun parseEstatico(id: String?, datos: Map<String, Any?>?): DispositivoEstatico {
    require(!id.isNullOrBlank()) { "Falta el ID del dispositivo" }
    val campos = requireNotNull(datos) { "El dispositivo $id no tiene datos" }
    return DispositivoEstatico(
        id = id,
        name = campos.textoObligatorio("name"),
        location = campos.textoObligatorio("location")
    )
}

// Nodo de la Realtime Database: connected (true o false) y, si ya hay medición, reading con
// temperatureCelsius, relativeHumidity, measuredAtMillis y, de forma opcional, gasPercent.
internal fun parseDinamico(value: Any?): DatoDinamico {
    val campos = requireNotNull(value as? Map<*, *>) { "El dato dinámico debe ser un objeto" }
    val conectado = requireNotNull(campos["connected"] as? Boolean) { "connected debe ser booleano" }

    // Si reading no existe, el dispositivo todavía no tiene medición. No se inventa un cero.
    val lecturaCruda = campos["reading"]
    val lectura = if (lecturaCruda == null) null else {
        val origen = requireNotNull(lecturaCruda as? Map<*, *>) { "reading debe ser un objeto" }
        val temperatura = origen.numeroObligatorio("temperatureCelsius")
        val humedad = origen.numeroObligatorio("relativeHumidity")
        val milis = origen.numeroObligatorio("measuredAtMillis")
        // El gas es opcional: un dispositivo sin sensor de gas informa 0 y no genera alerta.
        val gas = if (origen["gasPercent"] == null) 0.0 else origen.numeroObligatorio("gasPercent")

        require(temperatura.isFinite()) { "Temperatura no válida" }
        require(humedad.isFinite() && humedad in 0.0..100.0) { "La humedad debe estar entre 0 y 100" }
        require(gas.isFinite() && gas in 0.0..100.0) { "El gas debe estar entre 0 y 100" }
        require(
            milis.isFinite() && milis > 0.0 &&
                milis < Long.MAX_VALUE.toDouble() && milis % 1.0 == 0.0
        ) { "La fecha debe ser un entero positivo en milisegundos" }

        // La señal Wi-Fi es opcional. Si viene fuera del rango posible de un Wi-Fi, se ignora.
        val senal = (origen["wifiRssiDbm"] as? Number)?.toDouble()?.takeIf { it.isFinite() && it in -127.0..0.0 }

        // gasSensorOk es opcional: si el sensor no lo manda, se asume que el gas funciona.
        val gasOk = (origen["gasSensorOk"] as? Boolean) ?: true

        SensorReading(temperatura, humedad, gas, milis.toLong(), senal?.toInt(), gasOk)
    }

    // config es opcional. alarmActive lo escribe el Arduino al ejecutar una orden. zone, limits y
    // gasThresholdPercent son ajustes de la persona (los escribe la app y el Arduino los lee).
    // Lo que falte toma el valor por defecto de LimitesAlerta.POR_DEFECTO.
    val configCruda = campos["config"]
    val config = if (configCruda == null) null else {
        val origen = requireNotNull(configCruda as? Map<*, *>) { "config debe ser un objeto" }
        val alarma = origen["alarmActive"]
        require(alarma == null || alarma is Boolean) { "alarmActive debe ser booleano" }
        val zonaCruda = origen["zone"]
        val zona = if (zonaCruda == null) null else {
            requireNotNull(Zona.deClave(zonaCruda as? String)) { "zone debe ser norte, centro, sur o austral" }
        }
        val base = LimitesAlerta.POR_DEFECTO
        val gas = if (origen["gasThresholdPercent"] == null) base.gasAlertaPorcentaje else {
            val n = origen.numeroObligatorio("gasThresholdPercent")
            require(n.isFinite() && n % 1.0 == 0.0 && esUmbralGasValido(n.toInt())) {
                "El umbral de gas debe ser un entero entre $UMBRAL_GAS_MIN y $UMBRAL_GAS_MAX"
            }
            n.toInt()
        }
        val lim = origen["limits"]
        val limites = if (lim == null) base.copy(gasAlertaPorcentaje = gas) else {
            val m = requireNotNull(lim as? Map<*, *>) { "limits debe ser un objeto" }
            LimitesAlerta(
                tempAvisoMin = m.numeroOpcional("tempWarnMin", base.tempAvisoMin),
                tempAvisoMax = m.numeroOpcional("tempWarnMax", base.tempAvisoMax),
                tempAlertaMin = m.numeroOpcional("tempAlertMin", base.tempAlertaMin),
                tempAlertaMax = m.numeroOpcional("tempAlertMax", base.tempAlertaMax),
                humAvisoMin = m.numeroOpcional("humWarnMin", base.humAvisoMin),
                humAvisoMax = m.numeroOpcional("humWarnMax", base.humAvisoMax),
                humAlertaMin = m.numeroOpcional("humAlertMin", base.humAlertaMin),
                humAlertaMax = m.numeroOpcional("humAlertMax", base.humAlertaMax),
                gasAlertaPorcentaje = gas
            )
        }
        val revision = validarLimites(limites)
        require(revision.valido) { "Límites no válidos: ${revision.errores.first()}" }
        ConfigDispositivo(alarma as? Boolean ?: false, zona, limites)
    }
    return DatoDinamico(conectado, lectura, config)
}

// Si la última lectura tiene más de este tiempo, el dispositivo se considera sin conexión aunque
// connected siga en true. Así la app se entera cuando el Arduino o el ESP32 se apaga de golpe y no
// alcanza a dejar connected en false. El ESP32 envía una lectura cada 5 segundos.
internal const val MAX_SIN_LECTURA_MS = 30_000L

// Une las dos partes. Un dispositivo que existe en Firestore pero aún no tiene nodo en la
// Realtime Database figura "sin conexión" y sin lectura.
// ahoraMillis es la hora actual. Si es null no se revisa la antigüedad de la lectura (pruebas unitarias).
internal fun combinarDispositivo(
    estatico: DispositivoEstatico,
    dinamico: DatoDinamico?,
    ahoraMillis: Long? = null
): Device {
    val lecturaVencida = ahoraMillis != null && dinamico?.reading != null &&
        ahoraMillis - dinamico.reading.measuredAtMillis > MAX_SIN_LECTURA_MS
    val conectado = dinamico?.connected == true && !lecturaVencida
    return Device(
        id = estatico.id,
        name = estatico.name,
        location = estatico.location,
        connection = if (conectado) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED,
        reading = dinamico?.reading,
        config = dinamico?.config ?: ConfigDispositivo()
    )
}

private fun Map<*, *>.textoObligatorio(campo: String): String {
    val texto = this[campo] as? String
    require(!texto.isNullOrBlank()) { "Falta el texto $campo" }
    return texto
}

private fun Map<*, *>.numeroOpcional(campo: String, porDefecto: Double): Double =
    if (this[campo] == null) porDefecto else numeroObligatorio(campo)

private fun Map<*, *>.numeroObligatorio(campo: String): Double {
    val numero = this[campo] as? Number
    requireNotNull(numero) { "Falta el número $campo" }
    return numero.toDouble()
}
