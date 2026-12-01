package com.example.pulsehome.data

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay

// Indica en tiempo real si este celular está conectado a la Realtime Database.
// Usa la ruta especial .info/connected, que Firebase mantiene sola.
// Emite true al conectarse y false al perder la conexión.
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
fun conexionBase(base: FirebaseDatabase): Flow<Boolean> = callbackFlow {
    val referencia = base.getReference(".info/connected")
    val oyente = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            trySend(snapshot.getValue(Boolean::class.java) == true)
        }

        override fun onCancelled(error: DatabaseError) {
            close(error.toException())
        }
    }
    referencia.addValueEventListener(oyente)
    awaitClose { referencia.removeEventListener(oyente) }
}
    // Al abrir la app, Firebase informa "false" unos segundos antes de conectarse. Un false solo cuenta
    // si se mantiene 6 segundos, así no aparece "Revisa tu conexión a internet" sin motivo.
    .flatMapLatest { conectado ->
        flow {
            if (!conectado) delay(6000)
            emit(conectado)
        }
    }
    .distinctUntilChanged()
