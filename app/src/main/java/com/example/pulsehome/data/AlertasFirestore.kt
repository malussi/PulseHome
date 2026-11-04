package com.example.pulsehome.data

import com.example.pulsehome.model.AlertEvent
import com.example.pulsehome.model.AlertasRepositorio
import com.example.pulsehome.model.alertaAMapa
import com.example.pulsehome.model.alertaDesdeMapa
import com.example.pulsehome.model.claveAlerta
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException

// Guarda y consulta las alertas del usuario en Cloud Firestore: users/{uid}/alertas/{id}.
// Cada usuario solo ve las suyas (lo exigen las reglas de seguridad de Firestore).
class AlertasFirestore(private val cuenta: CuentaRepositorio) : AlertasRepositorio {

    private val db = FirebaseFirestore.getInstance()

    private fun coleccion(): CollectionReference? {
        val uid = cuenta.uidActual ?: return null
        return db.collection("users").document(uid).collection("alertas")
    }

    override suspend fun cargar(max: Int): List<AlertEvent> {
        val coleccion = coleccion() ?: return emptyList()
        return try {
            coleccion.orderBy("ts", Query.Direction.DESCENDING).limit(max.toLong())
                .get().esperar()
                .documents.mapNotNull { alertaDesdeMapa(it.data) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList() // sin red: la app muestra solo las alertas de esta sesión
        }
    }

    override fun guardar(alerta: AlertEvent) {
        coleccion()?.document(claveAlerta(alerta))?.set(alertaAMapa(alerta))
    }
}
