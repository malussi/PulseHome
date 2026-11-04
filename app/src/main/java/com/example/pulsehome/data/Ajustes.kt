package com.example.pulsehome.data

import android.content.Context
import com.example.pulsehome.model.DispositivoPropio
import com.example.pulsehome.model.PerfilUsuario
import com.example.pulsehome.model.PoliticaAvisos
import com.example.pulsehome.model.PrefsNotificacion
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.codificarDispositivos
import com.example.pulsehome.model.decodificarDispositivos
import com.example.pulsehome.model.esCodigoHogarValido
import com.example.pulsehome.model.generarCodigoHogar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// Configuración de este celular para la demostración: qué papel cumple y a qué hogar pertenece.
data class ConfigHogar(val rol: Rol, val codigoHogar: String)

// Guarda la configuración en el almacenamiento privado de la app (no se comparte con otras apps).
// Más adelante el rol vendrá de la cuenta del usuario (Firebase).
class Ajustes(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("pulsehome_ajustes", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(leer())
    val config: StateFlow<ConfigHogar> = _config

    private fun leer(): ConfigHogar {
        var codigo = prefs.getString(CLAVE_CODIGO, null)
        if (codigo == null || !esCodigoHogarValido(codigo)) {
            codigo = generarCodigoHogar()
            prefs.edit().putString(CLAVE_CODIGO, codigo).apply()
        }
        return ConfigHogar(Rol.desdeClave(prefs.getString(CLAVE_ROL, null)), codigo)
    }

    fun guardarRol(rol: Rol) {
        prefs.edit().putString(CLAVE_ROL, rol.clave).apply()
        _config.value = _config.value.copy(rol = rol)
    }

    // Devuelve false si el código no cumple el formato (así nunca llega a un tema MQTT).
    fun guardarCodigo(codigo: String): Boolean {
        if (!esCodigoHogarValido(codigo)) return false
        prefs.edit().putString(CLAVE_CODIGO, codigo).apply()
        _config.value = _config.value.copy(codigoHogar = codigo)
        return true
    }

    // ---------- Perfil del usuario (datos locales; con Firebase vendrán de la cuenta) ----------

    val nombreUsuario: String
        get() = prefs.getString(CLAVE_NOMBRE, null) ?: NOMBRE_POR_DEFECTO

    val correoUsuario: String
        get() = prefs.getString(CLAVE_CORREO, null) ?: ""

    fun guardarPerfil(nombre: String, correo: String) {
        prefs.edit().putString(CLAVE_NOMBRE, nombre.trim()).putString(CLAVE_CORREO, correo.trim()).apply()
    }

    // Copia al celular los datos de la cuenta que llegaron desde la nube al iniciar sesión.
    // El rol y el código de hogar solo se aplican si el perfil los trae.
    fun aplicarPerfil(perfil: PerfilUsuario) {
        guardarPerfil(perfil.nombre, perfil.correo)
        if (perfil.hogarConfigurado) {
            // Rol y código en una sola escritura: así la conexión MQTT se reinicia una vez.
            prefs.edit()
                .putString(CLAVE_ROL, perfil.rol!!.clave)
                .putString(CLAVE_CODIGO, perfil.codigoHogar!!)
                .apply()
            _config.value = ConfigHogar(perfil.rol, perfil.codigoHogar)
        }
    }

    // Al cerrar sesión se borra todo lo de la cuenta: otra persona que use el celular no ve
    // nombre, correo, dispositivos ni preferencias de la anterior.
    fun limpiarCuenta() {
        prefs.edit().clear().apply()
        _config.value = leer()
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

    // Cuánto debe estar una variable fuera de rango antes de notificar al monitor (ms).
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

    // ---------- Dispositivos agregados por el usuario ----------

    fun dispositivosPropios(): List<DispositivoPropio> =
        decodificarDispositivos(prefs.getString(CLAVE_DISPOSITIVOS, null))

    fun agregarDispositivo(dispositivo: DispositivoPropio) {
        guardarDispositivos(dispositivosPropios() + dispositivo)
    }

    fun eliminarDispositivo(id: String) {
        guardarDispositivos(dispositivosPropios().filterNot { it.id == id })
    }

    private fun guardarDispositivos(lista: List<DispositivoPropio>) {
        prefs.edit().putString(CLAVE_DISPOSITIVOS, codificarDispositivos(lista)).apply()
    }

    companion object {
        const val NOMBRE_POR_DEFECTO = "Usuario"
        private const val CLAVE_ROL = "rol"
        private const val CLAVE_CODIGO = "codigo_hogar"
        private const val CLAVE_NOMBRE = "nombre"
        private const val CLAVE_CORREO = "correo"
        private const val CLAVE_AVATAR = "color_avatar"
        private const val CLAVE_NOTIF_TEMP = "notif_temperatura"
        private const val CLAVE_NOTIF_HUM = "notif_humedad"
        private const val CLAVE_NOTIF_GAS = "notif_gas"
        private const val CLAVE_DISPOSITIVOS = "dispositivos_propios"
    }
}
