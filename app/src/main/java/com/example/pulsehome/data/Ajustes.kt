package com.example.pulsehome.data

import android.content.Context
import com.example.pulsehome.model.PerfilUsuario
import com.example.pulsehome.model.PoliticaAvisos
import com.example.pulsehome.model.PrefsNotificacion
import com.example.pulsehome.model.SensorVariable

// Guarda las preferencias de este celular en el almacenamiento privado de la app (no se comparte con otras apps).
class Ajustes(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("pulsehome_ajustes", Context.MODE_PRIVATE)

    // ---------- Perfil del usuario (datos locales; con Firebase vendrán de la cuenta) ----------

    val nombreUsuario: String
        get() = prefs.getString(CLAVE_NOMBRE, null) ?: NOMBRE_POR_DEFECTO

    val correoUsuario: String
        get() = prefs.getString(CLAVE_CORREO, null) ?: ""

    fun guardarPerfil(nombre: String, correo: String) {
        prefs.edit().putString(CLAVE_NOMBRE, nombre.trim()).putString(CLAVE_CORREO, correo.trim()).apply()
    }

    // Copia al celular los datos de la cuenta que llegaron desde la nube al iniciar sesión.
    fun aplicarPerfil(perfil: PerfilUsuario) {
        guardarPerfil(perfil.nombre, perfil.correo)
    }

    // Al cerrar sesión se borra todo lo de la cuenta: otra persona que use el celular no ve
    // nombre, correo, dispositivos ni preferencias de la anterior.
    fun limpiarCuenta() {
        prefs.edit().clear().apply()
    }

    // Posición del color elegido para el avatar (ver FotoPerfilActivity).
    var colorAvatar: Int
        get() = prefs.getInt(CLAVE_AVATAR, 0)
        set(valor) = prefs.edit().putInt(CLAVE_AVATAR, valor).apply()

    // ---------- Notificaciones ----------

    var prefsNotificacion: PrefsNotificacion
        get() = PrefsNotificacion(
            temperatura = prefs.getBoolean(CLAVE_NOTIF_TEMP, true),
            humedad = prefs.getBoolean(CLAVE_NOTIF_HUM, true),
            gas = prefs.getBoolean(CLAVE_NOTIF_GAS, true)
        )
        set(valor) = prefs.edit()
            .putBoolean(CLAVE_NOTIF_TEMP, valor.temperatura)
            .putBoolean(CLAVE_NOTIF_HUM, valor.humedad)
            .putBoolean(CLAVE_NOTIF_GAS, valor.gas)
            .apply()

    // Última zona del país que la persona eligió al agregar un dispositivo (clave de Zona).
    var zonaPreferida: String
        get() = prefs.getString("zona_preferida", null) ?: ""
        set(valor) = prefs.edit().putString("zona_preferida", valor).apply()

    // Estación para la que la persona dijo "Ahora no" al aviso de cambio de estación de un dispositivo.
    fun estacionDescartada(idDispositivo: String): String = prefs.getString("estacion_descartada_$idDispositivo", null) ?: ""

    fun descartarEstacion(idDispositivo: String, estacion: String) {
        prefs.edit().putString("estacion_descartada_$idDispositivo", estacion).apply()
    }

    // Pausa temporal de los avisos (hora en milisegundos hasta la que dura). 0 = sin pausa.
    // Sirve, por ejemplo, para cocinar o ventilar sin recibir avisos. El gas y la temperatura crítica
    // nunca se pausan (ver PulseHomeApp).
    var avisosPausadosHasta: Long
        get() = prefs.getLong("avisos_pausados_hasta", 0L)
        set(valor) = prefs.edit().putLong("avisos_pausados_hasta", valor).apply()

    // Duración que eligió la persona (60 o 240 minutos), para marcar el botón elegido.
    var avisosPausadosMinutos: Int
        get() = prefs.getInt("avisos_pausados_minutos", 0)
        set(valor) = prefs.edit().putInt("avisos_pausados_minutos", valor).apply()

    fun avisosPausados(ahoraMs: Long = System.currentTimeMillis()): Boolean = avisosPausadosHasta > ahoraMs

    // Cuánto debe estar una variable fuera de rango antes de notificar al familiar (ms).
    // Si la persona no eligió nada se usa el valor de PoliticaAvisos.
    fun tiempoAviso(variable: SensorVariable): Long =
        prefs.getLong("aviso_ms_${variable.name}", PoliticaAvisos.tiempos()[variable] ?: 0L)

    // Cuánto debe estar el nodo sin conexión antes de avisar (ms).
    fun tiempoAvisoNodo(): Long = prefs.getLong("aviso_ms_NODO", PoliticaAvisos.esperaNodo())

    fun guardarTiempoAvisoNodo(ms: Long) {
        if (ms in PoliticaAvisos.OPCIONES_MS || ms == PoliticaAvisos.esperaNodo()) prefs.edit().putLong("aviso_ms_NODO", ms).apply()
    }

    fun guardarTiempoAviso(variable: SensorVariable, ms: Long) {
        if (ms in PoliticaAvisos.OPCIONES_MS || ms == PoliticaAvisos.tiempos()[variable]) prefs.edit().putLong("aviso_ms_${variable.name}", ms).apply()
    }

    companion object {
        const val NOMBRE_POR_DEFECTO = "Usuario"
        private const val CLAVE_NOMBRE = "nombre"
        private const val CLAVE_CORREO = "correo"
        private const val CLAVE_AVATAR = "color_avatar"
        private const val CLAVE_NOTIF_TEMP = "notif_temperatura"
        private const val CLAVE_NOTIF_HUM = "notif_humedad"
        private const val CLAVE_NOTIF_GAS = "notif_gas"
    }
}
