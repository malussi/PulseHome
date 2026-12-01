package com.example.pulsehome.data

import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

// Borra datos de la cuenta desde la app: un dispositivo con todo lo suyo, o todos los datos
// (dispositivos, lecturas, historial y alertas) dejando la cuenta y el perfil.
// Siempre exige conexión: así no queda un borrado a medias guardado en el celular.
//
// Qué se borra por dispositivo:
//  - Realtime Database: users/{uid}/devices/{id}, users/{uid}/history/{id} y users/{uid}/commands/{id}
//  - Firestore: users/{uid}/devices/{id} (nombre y ubicación)
class BorradoDatos(
    private val firestore: FirebaseFirestore,
    private val base: FirebaseDatabase,
    private val uidActual: () -> String?
) {

    // Borra un dispositivo. Las alertas ya guardadas en el historial de la cuenta se conservan.
    suspend fun eliminarDispositivo(id: String): ResultadoOp = operar {
        val uid = exigirSesionYConexion()
        borrarDispositivo(uid, id)
    }

    // Borra todos los dispositivos y el historial de alertas. La cuenta y el perfil siguen.
    suspend fun borrarTodo(): ResultadoOp = operar { borrarTodoOFallar() }

    // Igual que borrarTodo, pero lanza una excepción si algo falla. Lo usa "Eliminar cuenta".
    suspend fun borrarTodoOFallar() {
        val uid = exigirSesionYConexion()
        val usuario = firestore.collection(USUARIOS).document(uid)
        // Los ids salen de Firestore y de la Realtime Database, por si quedó uno solo en una de las dos.
        val ids = HashSet<String>()
        usuario.collection(DISPOSITIVOS).get().esperar().documents.forEach { ids.add(it.id) }
        base.getReference("$USUARIOS/$uid/$DISPOSITIVOS").get().esperar().children
            .forEach { hijo -> hijo.key?.let { ids.add(it) } }
        ids.forEach { borrarDispositivo(uid, it) }
        // Las alertas se borran en tandas (Firestore permite hasta 500 operaciones por lote).
        while (true) {
            val tanda = usuario.collection("alertas").limit(400).get().esperar()
            if (tanda.isEmpty) break
            val lote = firestore.batch()
            tanda.documents.forEach { lote.delete(it.reference) }
            lote.commit().esperar()
        }
    }

    private suspend fun borrarDispositivo(uid: String, id: String) {
        // Primero los datos de la Realtime Database y al final el registro de Firestore:
        // si algo falla en el medio, el dispositivo sigue en la lista y se puede reintentar.
        base.getReference("$USUARIOS/$uid/$DISPOSITIVOS/$id").removeValue().esperar()
        base.getReference("$USUARIOS/$uid/history/$id").removeValue().esperar()
        base.getReference("$USUARIOS/$uid/commands/$id").removeValue().esperar()
        firestore.collection(USUARIOS).document(uid).collection(DISPOSITIVOS).document(id).delete().esperar()
    }

    private suspend fun exigirSesionYConexion(): String {
        val uid = uidActual() ?: throw IllegalStateException("Sin sesión")
        val conectado = withTimeoutOrNull(4_000L) { conexionBase(base).first { it } } != null
        if (!conectado) throw SinConexionException()
        return uid
    }

    private suspend fun operar(bloque: suspend () -> Unit): ResultadoOp = try {
        bloque()
        ResultadoOp.Ok
    } catch (e: CancellationException) {
        throw e
    } catch (e: SinConexionException) {
        ResultadoOp.Error("Necesitas conexión a internet para borrar. Revisa tu red e inténtalo de nuevo")
    } catch (e: Exception) {
        ResultadoOp.Error("No se pudo borrar. Inténtalo de nuevo")
    }

    private class SinConexionException : Exception()

    companion object {
        private const val USUARIOS = "users"
        private const val DISPOSITIVOS = "devices"
    }
}
