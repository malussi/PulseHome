package com.example.pulsehome.data

import com.example.pulsehome.model.Device
import com.example.pulsehome.model.DeviceDraft
import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.Zona
import com.example.pulsehome.model.validarLimites
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

// Se lanza cuando las reglas de la base rechazan guardar. Permite mostrar un mensaje específico.
class DevicePermissionException : Exception()

// Se lanza al agregar un dispositivo con un ID que ya existe.
class DeviceAlreadyExistsException : Exception()

// Dispositivos de UNA cuenta, repartidos en dos bases:
//  - Firestore, users/{uid}/devices/{id}: datos estáticos (name, location).
//  - Realtime Database, users/{uid}/devices/{id}: datos dinámicos (connected y la última lectura).
//    La app solo LEE estos datos: los escribe el Arduino (o, mientras tanto, se cargan a mano en la consola).
// El id del dispositivo es el mismo en las dos bases y es lo que las une.
class FirebaseDeviceRepository(
    firestore: FirebaseFirestore,
    database: FirebaseDatabase,
    private val uid: String
) : DevicesRepository {

    private val coleccion = firestore.collection("users").document(uid).collection("devices")
    private val raizUsuario = database.getReference("users").child(uid)
    private val nodoDispositivos = raizUsuario.child("devices")

    // Emite la lista completa al conectarse y cada vez que cambia algo en cualquiera de las dos bases.
    // Un reloj interno revisa cada 5 segundos si alguna lectura se volvió demasiado antigua, para marcar
    // Sin conexión a un dispositivo que se apagó. distinctUntilChanged evita avisar si nada cambió.
    override fun observeDevices(): Flow<List<Device>> =
        combine(observarEstaticos(), observarDinamicos(), observarReloj()) { estaticos, dinamicos, ahora ->
            estaticos.map { combinarDispositivo(it, dinamicos[it.id], ahora) }.sortedBy { it.name.lowercase() }
        }.distinctUntilChanged()
            .conflate() // si la pantalla va lenta, se queda con el estado más reciente

    // Emite la hora actual (en milisegundos) cada 5 segundos.
    private fun observarReloj(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(5_000)
        }
    }

    private fun observarEstaticos(): Flow<List<DispositivoEstatico>> = callbackFlow {
        val registro = coleccion.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            try {
                trySend(snapshot!!.documents.map { parseEstatico(it.id, it.data) })
            } catch (e: Exception) {
                // Un documento mal formado cierra el flujo con error. Se corrige en la consola.
                close(e)
            }
        }
        awaitClose { registro.remove() }
    }

    private fun observarDinamicos(): Flow<Map<String, DatoDinamico>> = callbackFlow {
        val oyente = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                try {
                    val mapa = snapshot.children.associate { hijo ->
                        requireNotNull(hijo.key) to parseDinamico(hijo.value)
                    }
                    trySend(mapa)
                } catch (e: Exception) {
                    close(e)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        // keepSynced mantiene en el celular una copia al día: sin conexión se siguen viendo los últimos datos.
        nodoDispositivos.keepSynced(true)
        nodoDispositivos.addValueEventListener(oyente)
        awaitClose {
            nodoDispositivos.removeEventListener(oyente)
            nodoDispositivos.keepSynced(false)
        }
    }

    // Crea un dispositivo nuevo: Firestore (id, nombre y ubicación) y, con conexión, el esqueleto en la
    // Realtime Database (connected = false y la configuración por defecto). No crea lecturas: el
    // dispositivo figura "sin conexión" hasta que el Arduino escriba su primer dato.
    // Con conexión espera la confirmación del servidor y devuelve true. Sin conexión no espera:
    // Firestore lo guarda en el celular y lo envía solo al volver internet, y devuelve false.
    suspend fun addDevice(
        id: String,
        name: String,
        location: String,
        enLinea: Boolean = true,
        zona: Zona? = null,
        limites: LimitesAlerta = LimitesAlerta.POR_DEFECTO
    ): Boolean {
        val revision = validarLimites(limites)
        require(revision.valido) { revision.errores.first() }
        val borrador = DeviceDraft.create(id, name, location)
        val documento = coleccion.document(borrador.id)
        val valores = mapOf("name" to borrador.name, "location" to borrador.location)
        try {
            // Con conexión se comprueba que el ID no exista, para no pisar un dispositivo ajeno.
            if (enLinea && documento.get().esperar().exists()) throw DeviceAlreadyExistsException()
            val tarea = documento.set(valores)
            if (!enLinea) return false
            tarea.esperar()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) throw DevicePermissionException()
            throw e
        }
        crearEsqueletoEnTiempoReal(borrador.id, zona, limites)
        return true
    }

    // Deja listo users/{uid}/devices/{id} en la Realtime Database para que el Arduino solo actualice
    // valores. Si el nodo ya existe (el Arduino llegó primero) no se toca. Si falla, el dispositivo
    // igual quedó creado en Firestore, así que el error no se propaga.
    private suspend fun crearEsqueletoEnTiempoReal(id: String, zona: Zona?, limites: LimitesAlerta) {
        try {
            val nodo = nodoDispositivos.child(id)
            if (nodo.get().esperar().exists()) return
            val esqueleto = mutableMapOf<String, Any>("connected" to false, "config/alarmActive" to false)
            esqueleto.putAll(configAMapa(zona, limites))
            nodo.updateChildren(esqueleto).esperar()
        } catch (e: Exception) {
            // Sin permiso o sin red: se omite. La app usa los valores por defecto mientras tanto.
        }
    }
}
