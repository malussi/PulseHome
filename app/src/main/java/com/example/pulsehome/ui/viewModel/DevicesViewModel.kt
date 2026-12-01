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
import com.example.pulsehome.model.ConfigDispositivo
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.TipoAlerta
import com.example.pulsehome.model.newAlerts
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

// Resumen que se muestra arriba en Inicio.
enum class ResumenSistema { HAY_ALERTAS, HAY_AVISOS, TODO_EN_ORDEN, SIN_DATOS }

// Estado de la conexión que se muestra en el encabezado de cada pantalla.
//  - SIN_CONEXION: este celular no llega a internet (la Realtime Database).
//  - SIN_DISPOSITIVOS: la cuenta todavía no tiene ningún dispositivo agregado.
//  - NODO_SIN_CONEXION: hay internet, pero el dispositivo elegido no está enviando datos.
enum class ConexionSistema { CONECTADO, NODO_SIN_CONEXION, SIN_CONEXION, SIN_DISPOSITIVOS }

data class DevicesUiState(
    val isLoading: Boolean = true,
    val devices: List<Device> = emptyList(),
    val alerts: List<AlertEvent> = emptyList(), // la más reciente primero
    // Últimas lecturas de cada dispositivo (clave: id), la más antigua primero. Viven en memoria.
    val historialLecturas: Map<String, List<SensorReading>> = emptyMap(),
    val selectedDeviceId: String? = null, // dispositivo que muestran Inicio y los detalles
    val redDisponible: Boolean = true, // si este celular está conectado a la Realtime Database
    val errorMessage: String? = null
) {
    val connectedCount: Int
        get() = devices.count {
            it.connection == ConnectionStatus.CONNECTED
        }
    val alertCount: Int
        get() = devices.count { it.hasCurrentAlert }

    // Dispositivo que se está mostrando: el elegido, o el primero si no se eligió ninguno.
    val sensorNode: Device?
        get() = devices.firstOrNull { it.id == selectedDeviceId } ?: devices.firstOrNull()

    // Últimas lecturas del dispositivo mostrado, la más antigua primero.
    val lecturas: List<SensorReading>
        get() = historialLecturas[sensorNode?.id].orEmpty()

    // Lectura anterior a la actual del dispositivo mostrado (para la variación).
    val previousReading: SensorReading?
        get() = lecturas.getOrNull(lecturas.size - 2)

    // "Todo en orden" solo si hay lecturas vigentes. Sin datos del sensor no se puede decir que todo está bien.
    // Una alerta en cualquier habitación cuenta, aunque se esté mirando otra.
    val resumen: ResumenSistema
        get() = when {
            alertCount > 0 -> ResumenSistema.HAY_ALERTAS
            devices.any { it.hasCurrentWarning } -> ResumenSistema.HAY_AVISOS
            sensorNode?.connection != ConnectionStatus.CONNECTED || sensorNode?.reading == null ->
                ResumenSistema.SIN_DATOS
            else -> ResumenSistema.TODO_EN_ORDEN
        }

    val conexion: ConexionSistema
        get() = when {
            !redDisponible -> ConexionSistema.SIN_CONEXION
            devices.isEmpty() -> ConexionSistema.SIN_DISPOSITIVOS
            sensorNode?.connection == ConnectionStatus.CONNECTED -> ConexionSistema.CONECTADO
            else -> ConexionSistema.NODO_SIN_CONEXION
        }

    companion object {
        const val MAX_ALERTS = 20
        const val MAX_LECTURAS = 20 // cuántas lecturas recientes se conservan por dispositivo
    }
}

// Entrega el estado nuevo a partir del anterior y de la última foto de dispositivos.
// Guarda en el historial solo las alertas que recién empiezan, de cualquier dispositivo.
fun DevicesUiState.withDevices(newDevices: List<Device>): DevicesUiState {
    val nuevoHistorial = HashMap<String, List<SensorReading>>()
    val frescas = mutableListOf<AlertEvent>()
    for (d in newDevices) {
        val anteriores = historialLecturas[d.id].orEmpty()
        val actual = d.reading?.takeIf { d.connection == ConnectionStatus.CONNECTED }
        // Solo cuenta como lectura nueva si es distinta de la última guardada.
        val esNueva = actual != null && actual.measuredAtMillis != anteriores.lastOrNull()?.measuredAtMillis
        if (actual != null && esNueva) {
            frescas += newAlerts(anteriores.lastOrNull(), actual, d.limites)
            nuevoHistorial[d.id] = (anteriores + actual).takeLast(DevicesUiState.MAX_LECTURAS)
        } else {
            nuevoHistorial[d.id] = anteriores
        }
    }
    return copy(
        isLoading = false,
        devices = newDevices,
        alerts = (frescas.sortedByDescending { it.measuredAtMillis } + alerts).take(DevicesUiState.MAX_ALERTS),
        historialLecturas = nuevoHistorial
    )
}

class DevicesViewModel(
    repository: DevicesRepository,
    private val alertas: AlertasRepositorio = SinAlertasGuardadas,
    // Se llama cuando una variable lleva fuera de rango el tiempo definido en PoliticaAvisos
    // (la app lo usa para notificar al familiar). Una vez por episodio.
    private val alAlertaSostenida: (AlertaSostenida) -> Unit = {},
    // Se llama cuando una lectura cambia de forma imposible (probable falla del sensor, o salto de gas).
    private val alCambioBrusco: (AlertEvent) -> Unit = {},
    // Se llama cuando una variable que había avisado vuelve a la normalidad.
    private val alVolverANormal: (SensorVariable) -> Unit = {},
    // Cuánto debe durar cada variable fuera de rango antes de avisar (lo elige el usuario).
    private val tiemposAviso: () -> Map<SensorVariable, Long> = { PoliticaAvisos.tiempos() },
    // Aviso de dispositivo sin conexión: cuánto esperar y qué hacer al cumplirse (recibe cuánto lleva).
    private val esperaNodo: () -> Long = { PoliticaAvisos.esperaNodo() },
    private val alNodoSinConexion: (Long) -> Unit = {},
    // true mientras este celular está conectado a la Realtime Database (ver conexionBase).
    red: Flow<Boolean> = flowOf(true),
    // En la app se usa viewModelScope (hilo principal). Las pruebas unitarias no tienen hilo principal
    // de Android, así que le pasan su propio ámbito de corrutinas.
    ambito: CoroutineScope? = null
) : ViewModel() {

    // Solo se toca viewModelScope si nadie entregó otro ámbito.
    private val scope: CoroutineScope = ambito ?: viewModelScope

    // Alertas de sesiones anteriores, leídas desde la nube al abrir la app.
    private val guardadas = MutableStateFlow<List<AlertEvent>>(emptyList())

    // Dispositivo que el usuario eligió en Inicio (null = el primero de la lista).
    private val seleccion = MutableStateFlow<String?>(null)

    fun seleccionar(idDispositivo: String?) {
        seleccion.value = idDispositivo
    }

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

    // Lo que ven las pantallas: la sesión actual, el historial guardado en la nube, el dispositivo
    // elegido y si este celular tiene conexión.
    val uiState: StateFlow<DevicesUiState> = combine(base, guardadas, seleccion, red) { estado, anteriores, elegido, redOk ->
        val conAlertas =
            if (anteriores.isEmpty()) estado.alerts else combinarAlertas(estado.alerts, anteriores, MAX_HISTORIAL)
        estado.copy(alerts = conAlertas, selectedDeviceId = elegido, redDisponible = redOk)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = DevicesUiState()
    )

    init {
        // Cada segundo se revisa cuánto lleva el dispositivo sin conexión (mientras este celular sí tiene red).
        scope.launch {
            val seguimientoNodo = SeguimientoNodo(esperaNodo)
            while (true) {
                delay(1_000)
                val estado = uiState.value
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
            val seguimientos = HashMap<String, SeguimientoAlertas>()
            base.collect { estado ->
                for (alerta in estado.alerts) {
                    if (vistas.add(claveAlerta(alerta))) {
                        if (alerta.tipo == TipoAlerta.CAMBIO_BRUSCO) alCambioBrusco(alerta)
                        if (limite.permite(alerta)) alertas.guardar(alerta)
                    }
                }
                // Lectura vigente de cada dispositivo (null si está desconectado) para medir cuánto lleva en alerta.
                for (d in estado.devices) {
                    val vigente = d.reading?.takeIf { d.connection == ConnectionStatus.CONNECTED }
                    val seguimiento = seguimientos.getOrPut(d.id) { SeguimientoAlertas(tiemposAviso) }
                    seguimiento.actualizar(vigente, d.limites).forEach(alAlertaSostenida)
                    seguimiento.recuperadas.forEach(alVolverANormal)
                }
            }
        }
    }
}
