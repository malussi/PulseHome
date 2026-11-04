package com.example.pulsehome.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.pulsehome.MainActivity
import com.example.pulsehome.model.AlertaSostenida
import com.example.pulsehome.model.textoDuracion
import com.example.pulsehome.ui.viewModel.formatNumber

// Notificación en el celular del monitor cuando una variable lleva un tiempo seguido fuera de rango. Funciona mientras el
// proceso de la app siga vivo (la conexión MQTT vive en la aplicación). Con la app totalmente
// cerrada haría falta Firebase Cloud Messaging, que queda para una etapa posterior.
class AvisosLocales(private val contexto: Context) {

    private val canal = "alertas_hogar"

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canalAlertas = NotificationChannel(
                canal, "Alertas del hogar", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Avisos cuando temperatura, humedad o gas salen de rango" }
            contexto.getSystemService(NotificationManager::class.java).createNotificationChannel(canalAlertas)
        }
    }

    // El nodo sensor lleva un rato sin conexión: la casa dejó de estar vigilada.
    fun mostrarNodoSinConexion(duracionMs: Long) {
        publicar(
            titulo = "Sensor de la casa sin conexión",
            texto = "El sensor de la casa monitoreada lleva ${textoDuracion(duracionMs)} sin conexión. " +
                "Llama a la casa para revisar.",
            id = 200
        )
    }

    // Cuando el sensor vuelve, el aviso de "sin conexión" ya no es cierto: se quita de la bandeja.
    fun quitarNodoSinConexion() {
        contexto.getSystemService(NotificationManager::class.java).cancel(200)
    }

    // Una variable lleva un tiempo seguido fuera de rango (o llegó a temperatura crítica).
    fun mostrar(aviso: AlertaSostenida) {
        val titulo = if (aviso.critica) "¡Temperatura crítica en Casa monitoreada!" else "Alerta en Casa monitoreada"
        val texto = if (aviso.critica) {
            "${formatNumber(aviso.variable, aviso.valor)}. Podría haber un incendio. " +
                "Llama a Bomberos (132) y a la casa."
        } else {
            "${aviso.variable.label} lleva ${textoDuracion(aviso.duracionMs)} fuera de rango " +
                "(${formatNumber(aviso.variable, aviso.valor)}). Si no cambia, llama a la casa."
        }
        // Un identificador por variable: un aviso nuevo reemplaza al anterior y no se acumulan.
        publicar(titulo, texto, aviso.variable.ordinal + 100)
    }

    private fun publicar(titulo: String, texto: String, id: Int) {
        // Desde Android 13 hace falta el permiso; si no se concedió, la alerta solo se ve en la app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val abrir = PendingIntent.getActivity(
            contexto, 0, Intent(contexto, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notificacion = NotificationCompat.Builder(contexto, canal)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(abrir)
            .build()
        contexto.getSystemService(NotificationManager::class.java).notify(id, notificacion)
    }
}
