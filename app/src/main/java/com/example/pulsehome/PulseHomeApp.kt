package com.example.pulsehome

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.pulsehome.data.Ajustes
import com.example.pulsehome.data.AlertasFirestore
import com.example.pulsehome.data.AvisosLocales
import com.example.pulsehome.data.BorradoDatos
import com.example.pulsehome.data.ComandosRtdb
import com.example.pulsehome.data.ConfiguracionRtdb
import com.example.pulsehome.data.CuentaRepositorio
import com.example.pulsehome.data.DevicesRepository
import com.example.pulsehome.data.DispositivosRtdb
import com.example.pulsehome.data.HistorialRtdb
import com.example.pulsehome.data.conexionBase
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.ui.viewModel.DevicesViewModel
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore

// La aplicación guarda UN solo DevicesViewModel para que todas las pantallas
// (Inicio, detalles, historial...) vean los mismos datos y el mismo historial de alertas.
// Todos los datos vienen de Firebase: Firestore (datos estáticos), Realtime Database (datos dinámicos
// que escribe el Arduino) y Authentication (sesión). La app no genera lecturas.
class PulseHomeApp : Application(), ViewModelStoreOwner {

    override val viewModelStore = ViewModelStore()

    val ajustes: Ajustes by lazy { Ajustes(this) }

    private val avisos: AvisosLocales by lazy { AvisosLocales(this) }

    // Lo llaman las pantallas cuando el dispositivo está conectado, para borrar el aviso viejo de "sin conexión".
    fun quitarAvisoNodoSinConexion() = avisos.quitarNodoSinConexion()

    // Inicio de sesión y perfil en Firebase.
    val cuenta: CuentaRepositorio by lazy { CuentaRepositorio() }

    // Realtime Database. Usa la URL de firebase_config.xml y, si está vacía, la de google-services.json.
    // Se activa la persistencia en disco: es el almacenamiento temporal local. Lo que se escribe sin
    // conexión queda guardado en el celular y se envía solo al volver internet. Debe activarse antes
    // de cualquier otro uso de la base, por eso va aquí, justo después de obtener la instancia.
    val baseDeDatos: FirebaseDatabase by lazy {
        val url = getString(R.string.firebase_database_url).trim()
        val base = if (url.startsWith("https://")) FirebaseDatabase.getInstance(url) else FirebaseDatabase.getInstance()
        try {
            base.setPersistenceEnabled(true)
        } catch (e: Exception) {
            // Ya se había usado la base en este proceso: sigue funcionando, sin la caché en disco.
        }
        base
    }

    // Órdenes hacia los dispositivos (alarma, umbral de gas) por la Realtime Database.
    val comandos: ComandosRtdb by lazy { ComandosRtdb(baseDeDatos) { cuenta.uidActual } }

    // Borrado de dispositivos y de todos los datos de la cuenta, desde la app.
    val borrado: BorradoDatos by lazy {
        BorradoDatos(FirebaseFirestore.getInstance(), baseDeDatos) { cuenta.uidActual }
    }

    // Últimas lecturas guardadas en el historial, para el gráfico de las pantallas de detalle.
    val historial: HistorialRtdb by lazy { HistorialRtdb(baseDeDatos) { cuenta.uidActual } }

    // Zona y límites de alerta de cada dispositivo (los escribe la persona, el Arduino los lee).
    val configuracion: ConfiguracionRtdb by lazy { ConfiguracionRtdb(baseDeDatos) { cuenta.uidActual } }

    private val dispositivos: DevicesRepository by lazy {
        DispositivosRtdb(FirebaseFirestore.getInstance(), baseDeDatos, cuenta.sesionLista) { cuenta.uidActual }
    }

    val devicesViewModel: DevicesViewModel
        get() = ViewModelProvider(this, fabrica)[DevicesViewModel::class.java]

    private val fabrica = viewModelFactory {
        initializer {
            DevicesViewModel(
                dispositivos, AlertasFirestore(cuenta),
                // El aviso llega solo de las variables que el usuario no silenció.
                alAlertaSostenida = { aviso ->
                    // Un aviso crítico (posible incendio) y el gas llegan aunque se hayan silenciado o pausado las alertas.
                    val esSeguridad = aviso.critica || aviso.variable == SensorVariable.GAS
                    val pausado = ajustes.avisosPausados() && !esSeguridad
                    if (!pausado && (aviso.critica || ajustes.prefsNotificacion.permite(aviso.variable))) avisos.mostrar(aviso)
                },
                // Un salto imposible casi siempre es falla del sensor. El de gas es seguridad y no se pausa.
                alCambioBrusco = { alerta ->
                    val esSeguridad = alerta.variable == SensorVariable.GAS
                    if (esSeguridad || (!ajustes.avisosPausados() && ajustes.prefsNotificacion.permite(alerta.variable))) {
                        avisos.mostrarCambioBrusco(alerta)
                    }
                },
                alVolverANormal = { variable ->
                    if (!ajustes.avisosPausados() && ajustes.prefsNotificacion.permite(variable)) avisos.mostrarNormalidad(variable)
                },
                tiemposAviso = { SensorVariable.entries.associateWith { ajustes.tiempoAviso(it) } },
                esperaNodo = { ajustes.tiempoAvisoNodo() },
                alNodoSinConexion = { duracion -> avisos.mostrarNodoSinConexion(duracion) },
                red = conexionBase(baseDeDatos)
            )
        }
    }

    // Al cerrar sesión se descarta el ViewModel: así el historial en memoria de un usuario
    // no se le muestra al siguiente. La próxima pantalla crea uno nuevo.
    fun reiniciarViewModel() = viewModelStore.clear()

    // Cierra la sesión y borra los datos de la cuenta guardados en el celular.
    fun cerrarSesion() {
        cuenta.cerrarSesion()
        ajustes.limpiarCuenta()
        reiniciarViewModel()
    }
}
