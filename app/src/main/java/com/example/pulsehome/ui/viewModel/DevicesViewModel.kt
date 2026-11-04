package com.example.pulsehome.ui.viewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pulsehome.data.DevicesRepository
import com.example.pulsehome.model.AlertEvent
import com.example.pulsehome.model.AlertaSostenida
import com.example.pulsehome.model.PoliticaAvisos
import com.example.pulsehome.model.SeguimientoAlertas
import com.example.pulsehome.model.SeguimientoNodo
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.AlertasRepositorio
import com.example.pulsehome.model.LimiteGuardado
import com.example.pulsehome.model.SinAlertasGuardadas
import com.example.pulsehome.model.claveAlerta
import com.example.pulsehome.model.combinarAlertas
import com.example.pulsehome.model.MAX_HISTORIAL
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.newAlerts
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

// Resumen que se muestra arriba en Inicio.
enum class ResumenSistema { HAY_ALERTAS, TODO_EN_ORDEN, SIN_DATOS }

// Estado de la conexión que se muestra en el encabezado de cada pantalla.
enum class ConexionSistema { CONECTADO, NODO_SIN_CONEXION, SIN_CONEXION }

data class DevicesUiState(
    val isLoading: Boolean = true,
    val devices: List<Device> = emptyList(),
    val alerts: List<AlertEvent> = emptyList(), // la más reciente primero
    val previousReading: SensorReading? = null, // lectura anterior del nodo sensor (para la variación)
    val lecturas: List<SensorReading> = emptyList(), // últimas lecturas del nodo, la más antigua primero
    val errorMessage: String? = null
) {
    val connectedCount: Int
        get() = devices.count {
            it.connection == ConnectionStatus.CONNECTED
        }
    val alertCount: Int
        get() = devices.count { it.hasCurrentAlert }

    // El nodo sensor es el dispositivo que entrega temperatura, humedad y gas.
    val sensorNode: Device?
        get() = devices.firstOrNull { it.kind == DeviceKind.SENSOR_NODE }

    // "Todo en orden" solo si hay lecturas vigentes. Sin datos del sensor no se puede decir que todo está bien.
    val resumen: ResumenSistema
        get() = when {
            alertCount > 0 -> ResumenSistema.HAY_ALERTAS
            sensorNode?.connection != ConnectionStatus.CONNECTED || sensorNode?.reading == null ->
                ResumenSistema.SIN_DATOS
            else -> ResumenSistema.TODO_EN_ORDEN
        }

    // Sin conexión: este celular no llega al broker. Nodo sin conexión: el broker responde, el sensor no.
    val conexion: ConexionSistema
        get() = when {
            connectedCount == 0 -> ConexionSistema.SIN_CONEXION
            sensorNode?.connection == ConnectionStatus.CONNECTED -> ConexionSistema.CONECTADO
            else -> ConexionSistema.NODO_SIN_CONEXION
        }

    companion object {
        const val MAX_ALERTS = 20
        const val MAX_LECTURAS = 20 // cuántas lecturas recientes se conservan para las estadísticas
    }
}

// Entrega el estado nuevo a partir del anterior y de la última foto de dispositivos.
// Guarda en el historial solo las alertas que recién empiezan.
fun DevicesUiState.withDevices(newDevices: List<Device>): DevicesUiState {
    val previousReading = sensorNode?.reading
    val currentReading = newDevices
        .firstOrNull { it.kind == DeviceKind.SENSOR_NODE }
        ?.takeIf { it.connection == ConnectionStatus.CONNECTED }
        ?.reading
    val fresh = if (currentReading != null) newAlerts(previousReading, currentReading) else emptyList()
    // La lectura anterior solo cambia cuando llega una lectura nueva (no al repetirse la misma).
    val esLecturaNueva = currentReading != null && currentReading.measuredAtMillis != previousReading?.measuredAtMillis
    val anterior = if (esLecturaNueva && sensorNode?.reading != null &&
        sensorNode?.reading?.measuredAtMillis != currentReading?.measuredAtMillis
    ) sensorNode?.reading else this.previousReading
    return DevicesUiState(
        isLoading = false,
        devices = newDevices,
        alerts = (fresh + alerts).take(DevicesUiState.MAX_ALERTS),
        previousReading = anterior,
        // Se conservan solo las lecturas nuevas del nodo conectado; la lista vive en memoria.
        lecturas = if (esLecturaNueva)
            (lecturas + currentReading).takeLast(DevicesUiState.MAX_LECTURAS) else lecturas
    )
}

class DevicesViewModel(
    repository: DevicesRepository,
    private val alertas: AlertasRepositorio = SinAlertasGuardadas,
    // Solo el monitor guarda las alertas en la nube: si el nodo y el monitor usan la misma cuenta,
    // cada alerta queda guardada una sola vez (con la hora en que la vio el monitor).
    private val debeGuardar: () -> Boolean = { true },
    // Se llama cuando una variable lleva fuera de rango el tiempo definido en PoliticaAvisos
    // (la app lo usa para notificar al monitor). Una vez por episodio.
    private val alAlertaSostenida: (AlertaSostenida) -> Unit = {},
    // Cuánto debe durar cada variable fuera de rango antes de avisar (lo elige el usuario).
    private val tiemposAviso: () -> Map<SensorVariable, Long> = { PoliticaAvisos.tiempos() },
    // Aviso de nodo sensor sin conexión: cuánto esperar y qué hacer al cumplirse (recibe cuánto lleva).
    private val esperaNodo: () -> Long = { PoliticaAvisos.esperaNodo() },
    private val alNodoSinConexion: (Long) -> Unit = {},
    // En la app se usa viewModelScope (hilo principal). Las pruebas unitarias no tienen hilo principal
    // de Android, así que le pasan su propio ámbito de corrutinas.
    ambito: CoroutineScope? = null
) : ViewModel() {

    // Solo se toca viewModelScope si nadie entregó otro ámbito.
    private val scope: CoroutineScope = ambito ?: viewModelScope

    // Alertas de sesiones anteriores, leídas desde la nube al abrir la app.
    private val guardadas = MutableStateFlow<List<AlertEvent>>(emptyList())

    // Estado que se arma solo con los datos de esta sesión.
    private val base: StateFlow<DevicesUiState> = repository
        .observeDevices()
        .scan(DevicesUiState()) { state, devices ->
            state.withDevices(devices)
        }
        .catch {
            emit(
                DevicesUiState(
                    isLoading = false,
                    errorMessage = "No se pudieron cargar los datos."
                )
            )
        }
        .stateIn(
            scope = scope,
            // Eagerly: el historial de alertas no se borra aunque ninguna pantalla esté abierta
            // (la fuente de datos ya vive todo el tiempo que la aplicación).
            started = SharingStarted.Eagerly,
            initialValue = DevicesUiState()
        )

    // Lo que ven las pantallas: la sesión actual más el historial guardado en la nube.
    val uiState: StateFlow<DevicesUiState> = combine(base, guardadas) { estado, anteriores ->
        if (anteriores.isEmpty()) estado
        else estado.copy(alerts = combinarAlertas(estado.alerts, anteriores, MAX_HISTORIAL))
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = DevicesUiState()
    )

    init {
        // Cada segundo se revisa cuánto lleva el nodo sin conexión (mientras este celular sí tiene red).
        scope.launch {
            val seguimientoNodo = SeguimientoNodo(esperaNodo)
            while (true) {
                delay(1_000)
                val estado = base.value
                val caido = !estado.isLoading && estado.conexion == ConexionSistema.NODO_SIN_CONEXION
                seguimientoNodo.actualizar(caido, System.currentTimeMillis())?.let(alNodoSinConexion)
            }
        }
        scope.launch { guardadas.value = alertas.cargar(MAX_HISTORIAL) }
        // Cada alerta nueva se guarda una sola vez en la nube, y como máximo una por tipo
        // cada 5 minutos para no gastar las escrituras gratuitas de Firebase.
        scope.launch {
            val vistas = HashSet<String>()
            val limite = LimiteGuardado()
            val seguimiento = SeguimientoAlertas(tiemposAviso)
            base.collect { estado ->
                for (alerta in estado.alerts) {
                    if (vistas.add(claveAlerta(alerta)) && debeGuardar() && limite.permite(alerta)) {
                        alertas.guardar(alerta)
                    }
                }
                // Lectura vigente del nodo (null si está desconectado) para medir cuánto lleva en alerta.
                val sensor = estado.sensorNode
                val vigente = sensor?.reading?.takeIf { sensor.connection == ConnectionStatus.CONNECTED }
                seguimiento.actualizar(vigente).forEach(alAlertaSostenida)
            }
        }
    }
}
