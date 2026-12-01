package com.example.pulsehome.data

import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.Zona
import com.example.pulsehome.model.validarLimites
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Convierte zona y límites a las claves de la Realtime Database (users/{uid}/devices/{id}/config).
// El Arduino lee estas mismas claves, así que sus nombres son parte del contrato (ver Contrato_Arduino.md).
fun configAMapa(zona: Zona?, limites: LimitesAlerta): Map<String, Any> {
    val mapa = linkedMapOf<String, Any>(
        "config/gasThresholdPercent" to limites.gasAlertaPorcentaje,
        "config/limits/tempWarnMin" to limites.tempAvisoMin,
        "config/limits/tempWarnMax" to limites.tempAvisoMax,
        "config/limits/tempAlertMin" to limites.tempAlertaMin,
        "config/limits/tempAlertMax" to limites.tempAlertaMax,
        "config/limits/humWarnMin" to limites.humAvisoMin,
        "config/limits/humWarnMax" to limites.humAvisoMax,
        "config/limits/humAlertMin" to limites.humAlertaMin,
        "config/limits/humAlertMax" to limites.humAlertaMax
    )
    if (zona != null) mapa["config/zone"] = zona.clave
    return mapa
}

// Guarda la zona y los límites de un dispositivo. Son ajustes de la persona: la app los escribe
// directo y no espera confirmación del Arduino. Sin conexión quedan en el celular y se envían solos.
class ConfiguracionRtdb(private val base: FirebaseDatabase, private val uidActual: () -> String?) {

    // Con conexión espera la confirmación del servidor y devuelve true. Sin conexión no espera y devuelve false.
    suspend fun guardar(deviceId: String, zona: Zona?, limites: LimitesAlerta, enLinea: Boolean): Boolean {
        val uid = requireNotNull(uidActual()) { "Inicia sesión primero." }
        val revision = validarLimites(limites)
        require(revision.valido) { revision.errores.first() }
        require(deviceId.isNotBlank() && deviceId.none { it in ".#$[]/" || it.isISOControl() }) {
            "Identificador de dispositivo no válido."
        }
        val ref = base.getReference("users").child(uid).child("devices").child(deviceId)
        val cambios = configAMapa(zona, limites)
        if (!enLinea) {
            EscriturasPendientes.sumar()
            ref.updateChildren(cambios) { _, _ -> EscriturasPendientes.restar() }
            return false
        }
        suspendCancellableCoroutine<Unit> { continuacion ->
            ref.updateChildren(cambios) { error, _ ->
                if (continuacion.isActive) {
                    when {
                        error == null -> continuacion.resume(Unit)
                        error.code == DatabaseError.PERMISSION_DENIED ->
                            continuacion.resumeWithException(DevicePermissionException())
                        else -> continuacion.resumeWithException(error.toException())
                    }
                }
            }
        }
        return true
    }
}
