package com.example.pulsehome

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.pulsehome.data.Ajustes
import com.example.pulsehome.data.AlarmaSonora
import com.example.pulsehome.data.AvisosLocales
import com.example.pulsehome.data.AlertasFirestore
import com.example.pulsehome.data.CuentaRepositorio
import com.example.pulsehome.data.FakeDeviceRepository
import com.example.pulsehome.data.SesionHogar
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.ui.viewModel.DevicesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine

// La aplicación guarda UN solo DevicesViewModel para que todas las pantallas
// (Inicio, detalles, historial...) vean los mismos datos y el mismo historial de alertas.
// También guarda la SesionHogar, que mantiene la conexión MQTT mientras la app esté abierta.
class PulseHomeApp : Application(), ViewModelStoreOwner {

    override val viewModelStore = ViewModelStore()

    private val scopeApp = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val ajustes: Ajustes by lazy { Ajustes(this) }

    private val avisos: AvisosLocales by lazy { AvisosLocales(this) }

    // Lo llaman las pantallas cuando el sensor está conectado, para borrar el aviso viejo de "sin conexión".
    fun quitarAvisoNodoSinConexion() = avisos.quitarNodoSinConexion()

    // Fuente de los datos simulados del nodo sensor (no usa hardware).
    private val simulador = FakeDeviceRepository()

    // Inicio de sesión y perfil en Firebase.
    val cuenta: CuentaRepositorio by lazy { CuentaRepositorio() }

    val sesion: SesionHogar by lazy {
        SesionHogar(scopeApp, ajustes, simulador, autenticado = cuenta.sesionLista)
    }

    val devicesViewModel: DevicesViewModel
        get() = ViewModelProvider(this, fabrica)[DevicesViewModel::class.java]

    private val fabrica = viewModelFactory {
        initializer {
            DevicesViewModel(
                sesion, AlertasFirestore(cuenta),
                debeGuardar = { ajustes.config.value.rol == Rol.MONITOR },
                // Solo el monitor recibe la notificación, y solo de las variables que no silenció.
                alAlertaSostenida = { aviso ->
                    // Un aviso crítico (posible incendio) llega aunque se hayan silenciado las alertas.
                    if (ajustes.config.value.rol == Rol.MONITOR &&
                        (aviso.critica || ajustes.prefsNotificacion.permite(aviso.variable))
                    ) avisos.mostrar(aviso)
                },
                tiemposAviso = { SensorVariable.entries.associateWith { ajustes.tiempoAviso(it) } },
                esperaNodo = { ajustes.tiempoAvisoNodo() },
                alNodoSinConexion = { duracion ->
                    if (ajustes.config.value.rol == Rol.MONITOR) avisos.mostrarNodoSinConexion(duracion)
                }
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

    override fun onCreate() {
        super.onCreate()
        sesion.iniciar()
        // El celular con rol nodo hace sonar la alarma mientras esté activa.
        AlarmaSonora.iniciar(
            scopeApp,
            combine(sesion.actuadores, ajustes.config) { a, c -> a.alarmaActiva && c.rol == Rol.NODO_SENSOR }
        )
    }
}
