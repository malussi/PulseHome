package com.example.pulsehome.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.pulsehome.AccionAvisoReceiver
import com.example.pulsehome.DetalleGasActivity
import com.example.pulsehome.DetalleHumedadActivity
import com.example.pulsehome.DetalleTemperaturaActivity
import com.example.pulsehome.MainActivity
import com.example.pulsehome.pantallaInicioActivity
import com.example.pulsehome.model.AlertEvent
import com.example.pulsehome.model.AlertaSostenida
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.textoDuracion
import com.example.pulsehome.ui.viewModel.formatNumber

// Notificación en el celular cuando una variable lleva un tiempo seguido fuera de rango. Funciona mientras el
// proceso de la app siga vivo (la lectura de la Realtime Database vive en la aplicación). Con la app totalmente
// cerrada haría falta Firebase Cloud Messaging, que queda para una etapa posterior.
class AvisosLocales(private val contexto: Context) {

    private val canal = "alertas_hogar"

    // Canal aparte para el gas y la temperatura crítica: suena como alarma y se repite hasta que la persona
    // toca o descarta la notificación (o hasta que el valor vuelve a la normalidad).
    private val canalUrgente = "alertas_urgentes"

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canalAlertas = NotificationChannel(
                canal, "Alertas del hogar", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Avisos cuando temperatura, humedad o gas salen de rango" }
            val gestor = contexto.getSystemService(NotificationManager::class.java)
            gestor.createNotificationChannel(canalAlertas)

            // Sonido de alarma y vibración larga. Un canal no se puede modificar después de creado,
            // por eso es un canal nuevo con su propio identificador.
            val sonidoAlarma = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val atributos = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val canalGas = NotificationChannel(
                canalUrgente, "Alertas urgentes (gas y temperatura crítica)", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Suenan como alarma hasta que las abres o las descartas"
                setSound(sonidoAlarma, atributos)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            gestor.createNotificationChannel(canalGas)
        }
    }

    // true mientras el aviso de "sin conexión" está en la bandeja: así se avisa la recuperación solo si hubo caída.
    private var avisoNodoPublicado = false

    // Pantalla de detalle que abre cada variable al tocar su aviso.
    private fun detalleDe(variable: SensorVariable): Class<*> = when (variable) {
        SensorVariable.TEMPERATURE -> DetalleTemperaturaActivity::class.java
        SensorVariable.HUMIDITY -> DetalleHumedadActivity::class.java
        SensorVariable.GAS -> DetalleGasActivity::class.java
    }

    // Un dispositivo lleva un rato sin conexión: esa habitación dejó de estar vigilada.
    fun mostrarNodoSinConexion(duracionMs: Long) {
        avisoNodoPublicado = true
        publicar(
            titulo = "Dispositivo sin conexión",
            texto = "Un dispositivo de la casa lleva ${textoDuracion(duracionMs)} sin conexión. " +
                "Llama a la casa para revisar.",
            id = 200
        )
    }

    // Cuando el dispositivo vuelve, el aviso de "sin conexión" ya no es cierto: se quita de la bandeja.
    // Si hubo un aviso de caída, además informa que el sensor volvió a estar en línea.
    fun quitarNodoSinConexion() {
        contexto.getSystemService(NotificationManager::class.java).cancel(200)
        if (avisoNodoPublicado) {
            avisoNodoPublicado = false
            publicar(
                titulo = "El sensor volvió a estar en línea",
                texto = "Tu dispositivo ya envía lecturas de nuevo. La habitación vuelve a estar vigilada.",
                id = 201
            )
        }
    }

    // Una variable lleva un tiempo seguido fuera de rango (o llegó a temperatura crítica).
    // Cada texto dice qué pasó, el valor y qué hacer.
    fun mostrar(aviso: AlertaSostenida) {
        val titulo = if (aviso.critica) "¡Temperatura crítica en Casa monitoreada!" else "Alerta en Casa monitoreada"
        val valor = formatNumber(aviso.variable, aviso.valor)
        val texto = if (aviso.critica) {
            "$valor. Podría haber un incendio. Llama a Bomberos (132) y a la casa."
        } else {
            val duracion = textoDuracion(aviso.duracionMs)
            when (aviso.variable) {
                SensorVariable.GAS ->
                    "Gas lleva $duracion sobre el umbral ($valor). No enciendas fuego ni interruptores, " +
                        "ventila y llama a la casa. Si hay olor a gas, llama a Bomberos (132)."
                SensorVariable.TEMPERATURE ->
                    "Temperatura lleva $duracion fuera de rango ($valor). Revisa la calefacción o la ventilación y llama a la casa."
                SensorVariable.HUMIDITY ->
                    "Humedad lleva $duracion fuera de rango ($valor). Ventila unos 10 minutos y revisa si hay condensación."
            }
        }
        // Un identificador por variable: un aviso nuevo reemplaza al anterior y no se acumulan.
        publicar(
            titulo, texto, aviso.variable.ordinal + 100,
            urgente = aviso.critica || aviso.variable == SensorVariable.GAS,
            destino = detalleDe(aviso.variable)
        )
    }

    // Un cambio imposible de temperatura o humedad: casi siempre es una falla del sensor, no del ambiente.
    fun mostrarCambioBrusco(alerta: AlertEvent) {
        val texto = if (alerta.variable == SensorVariable.GAS) {
            "El gas subió de golpe a ${formatNumber(alerta.variable, alerta.value)}. " +
                "Ventila y revisa la casa. Si hay olor a gas, llama a Bomberos (132)."
        } else {
            "${alerta.variable.label} saltó a ${formatNumber(alerta.variable, alerta.value)} en pocos segundos. " +
                "Es muy raro: revisa que el sensor esté bien conectado."
        }
        publicar(
            alerta.title, texto, alerta.variable.ordinal + 300,
            urgente = alerta.variable == SensorVariable.GAS,
            destino = detalleDe(alerta.variable)
        )
    }

    // Una variable que había avisado volvió a la normalidad: se quita el aviso viejo y se informa.
    fun mostrarNormalidad(variable: SensorVariable) {
        contexto.getSystemService(NotificationManager::class.java).cancel(variable.ordinal + 100)
        publicar("Todo volvió a la normalidad", "${variable.label} volvió a un nivel normal.", variable.ordinal + 400)
    }

    // urgente = true: canal de alarma, y el sonido se repite hasta que la persona abre o descarta la notificación.
    // destino: pantalla que se abre al tocar el aviso (por defecto, el inicio de la app). Con "atrás" se vuelve a Inicio.
    private fun publicar(titulo: String, texto: String, id: Int, urgente: Boolean = false, destino: Class<*>? = null) {
        // Desde Android 13 hace falta el permiso; si no se concedió, la alerta solo se ve en la app.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val marcas = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val abrir = if (destino == null) {
            PendingIntent.getActivity(contexto, id, Intent(contexto, MainActivity::class.java), marcas)
        } else {
            androidx.core.app.TaskStackBuilder.create(contexto)
                .addNextIntent(Intent(contexto, pantallaInicioActivity::class.java))
                .addNextIntent(Intent(contexto, destino))
                .getPendingIntent(id, marcas)
        }
        val builder = NotificationCompat.Builder(contexto, if (urgente) canalUrgente else canal)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(abrir)
        if (urgente) {
            builder.setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Botón para silenciar la alarma del sensor sin abrir la app.
            val silenciar = PendingIntent.getBroadcast(
                contexto, id + 1000,
                Intent(contexto, AccionAvisoReceiver::class.java).putExtra(AccionAvisoReceiver.EXTRA_ID_AVISO, id),
                marcas
            )
            builder.addAction(0, "Silenciar alarma", silenciar)
        }
        val notificacion = builder.build()
        // FLAG_INSISTENT repite el sonido hasta que la persona toca o descarta la notificación.
        if (urgente) notificacion.flags = notificacion.flags or Notification.FLAG_INSISTENT
        contexto.getSystemService(NotificationManager::class.java).notify(id, notificacion)
    }
}
