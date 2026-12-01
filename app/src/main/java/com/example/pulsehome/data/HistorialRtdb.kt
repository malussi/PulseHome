package com.example.pulsehome.data

import com.example.pulsehome.model.SensorReading
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// Lee las últimas lecturas que el sensor guardó en el historial: users/{uid}/history/{id}/{clave}.
// El sensor agrega una entrada por minuto, así que 60 entradas son cerca de una hora.
// Es una lectura de una sola vez: la pantalla de detalle la repite cada minuto mientras está abierta.
class HistorialRtdb(private val base: FirebaseDatabase, private val uidActual: () -> String?) {

    // Devuelve las lecturas de la más antigua a la más reciente. Si algo falla, devuelve una lista vacía
    // y la pantalla usa las lecturas de la sesión actual.
    suspend fun ultimas(idDispositivo: String, maximo: Int = 60): List<SensorReading> {
        val uid = uidActual() ?: return emptyList()
        if (idDispositivo.isBlank() || idDispositivo.any { it in ".#$[]/" }) return emptyList()
        return suspendCancellableCoroutine { continuacion ->
            val consulta = base.getReference("users").child(uid).child("history").child(idDispositivo)
                .orderByKey().limitToLast(maximo)
            consulta.addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(datos: DataSnapshot) {
                    val lista = datos.children.mapNotNull { leer(it) }.sortedBy { it.measuredAtMillis }
                    if (continuacion.isActive) continuacion.resume(lista)
                }

                override fun onCancelled(error: DatabaseError) {
                    if (continuacion.isActive) continuacion.resume(emptyList())
                }
            })
        }
    }

    // Una entrada del historial: temperatureCelsius, relativeHumidity, gasPercent y measuredAtMillis.
    private fun leer(dato: DataSnapshot): SensorReading? {
        fun numero(clave: String): Double? = (dato.child(clave).value as? Number)?.toDouble()
        val temperatura = numero("temperatureCelsius") ?: return null
        val humedad = numero("relativeHumidity") ?: return null
        val gas = numero("gasPercent") ?: 0.0
        val hora = (dato.child("measuredAtMillis").value as? Number)?.toLong() ?: return null
        return SensorReading(temperatura, humedad, gas, hora)
    }
}
