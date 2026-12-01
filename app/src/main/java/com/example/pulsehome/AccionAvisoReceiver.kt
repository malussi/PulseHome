package com.example.pulsehome

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.pulsehome.model.TipoComando
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Botón "Silenciar alarma" de las notificaciones urgentes. Manda la orden de silenciar al sensor
// por la Realtime Database (igual que el botón de Inicio, pero sin abrir la app) y quita la notificación.
class AccionAvisoReceiver : BroadcastReceiver() {

    override fun onReceive(contexto: Context, intento: Intent) {
        val aplicacion = contexto.applicationContext as PulseHomeApp
        val idAviso = intento.getIntExtra(EXTRA_ID_AVISO, -1)
        contexto.getSystemService(NotificationManager::class.java).cancel(idAviso)

        // El estado se lee aquí, en el hilo principal. El envío corre en segundo plano.
        val estado = aplicacion.devicesViewModel.uiState.value
        val nodo = estado.sensorNode
        val enLinea = estado.redDisponible
        val pendiente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val mensaje = if (nodo == null) {
                "No hay un dispositivo para silenciar."
            } else {
                try {
                    aplicacion.comandos.enviar(nodo.id, TipoComando.ALARMA, "silence", enLinea)
                    if (enLinea) "Orden enviada: silenciando la alarma de ${nodo.location}."
                    else "Sin internet: la orden se enviará cuando vuelva la conexión."
                } catch (e: Exception) {
                    "No se pudo enviar la orden. Abre la app para silenciar la alarma."
                }
            }
            withContext(Dispatchers.Main) {
                Toast.makeText(aplicacion, mensaje, Toast.LENGTH_LONG).show()
            }
            pendiente.finish()
        }
    }

    companion object {
        const val EXTRA_ID_AVISO = "id_aviso"
    }
}
