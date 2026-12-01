package com.example.pulsehome.data

import com.example.pulsehome.model.Device
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen

// Entrega a la app los dispositivos de la cuenta que tiene la sesión iniciada, leídos en tiempo
// real: nombre y ubicación desde Firestore y la última lectura desde la Realtime Database.
// Es lo que alimenta todas las pantallas.
//
//  - Sin sesión: lista vacía.
//  - Al iniciar sesión se empieza a leer el nodo de ese usuario. Al cerrarla, se deja de leer.
//  - Si la lectura falla (por ejemplo, las reglas rechazan o no hay red), reintenta cada 5 segundos
//    y mientras tanto la app conserva lo último que mostró.
@OptIn(ExperimentalCoroutinesApi::class)
class DispositivosRtdb(
    private val firestore: FirebaseFirestore,
    private val base: FirebaseDatabase,
    private val sesionLista: Flow<Boolean>,
    private val uidActual: () -> String?
) : DevicesRepository {

    override fun observeDevices(): Flow<List<Device>> =
        sesionLista.flatMapLatest { activa ->
            val uid = uidActual()
            if (!activa || uid == null) {
                flowOf(emptyList())
            } else {
                FirebaseDeviceRepository(firestore, base, uid).observeDevices()
                    .retryWhen { _, _ ->
                        delay(REINTENTO_MS)
                        true
                    }
            }
        }

    companion object {
        const val REINTENTO_MS = 5_000L
    }
}
