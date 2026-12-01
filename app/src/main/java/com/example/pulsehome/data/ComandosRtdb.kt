package com.example.pulsehome.data

import com.example.pulsehome.model.TipoComando
import com.example.pulsehome.model.valorDeComandoValido
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Envía órdenes a un dispositivo (activar o silenciar la alarma) por la Realtime Database.
// Cada orden es un nodo nuevo en users/{uid}/commands/{deviceId}/{clave} con:
//   type (alarm), value (texto) y requestedAtMillis (hora del servidor).
// El Arduino escucha esa ruta, ejecuta la orden y deja el resultado en users/{uid}/devices/{deviceId}/config.
// La app no da por hecha la orden hasta ver ese resultado (ver ActivadorActivity).
class ComandosRtdb(private val base: FirebaseDatabase, private val uidActual: () -> String?) {

    // Con conexión espera la confirmación del servidor y devuelve true. Sin conexión la orden queda en
    // la cola local del celular (almacenamiento temporal), se envía sola al volver internet y devuelve false.
    suspend fun enviar(deviceId: String, tipo: TipoComando, valor: String, enLinea: Boolean): Boolean {
        val uid = requireNotNull(uidActual()) { "Inicia sesión primero." }
        require(valorDeComandoValido(tipo, valor)) { "Valor de orden no válido." }
        require(deviceId.isNotBlank() && deviceId.none { it in ".#$[]/" || it.isISOControl() }) {
            "Identificador de dispositivo no válido."
        }
        val ref = base.getReference("users").child(uid).child("commands").child(deviceId).push()
        val datos = mapOf(
            "type" to tipo.clave,
            "value" to valor,
            "requestedAtMillis" to ServerValue.TIMESTAMP
        )
        if (!enLinea) {
            EscriturasPendientes.sumar()
            ref.setValue(datos) { _, _ -> EscriturasPendientes.restar() }
            return false
        }
        suspendCancellableCoroutine<Unit> { continuacion ->
            ref.setValue(datos) { error, _ ->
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
