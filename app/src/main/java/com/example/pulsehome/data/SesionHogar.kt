package com.example.pulsehome.data

import com.example.pulsehome.model.ActuadoresNodo
import com.example.pulsehome.model.Comando
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Confirmacion
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.EstadoComando
import com.example.pulsehome.model.EstadoNodo
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.Temas
import com.example.pulsehome.model.TipoComando
import com.example.pulsehome.model.aplicar
import com.example.pulsehome.model.codificarComando
import com.example.pulsehome.model.codificarConfig
import com.example.pulsehome.model.decodificarConfig
import com.example.pulsehome.model.codificarConfirmacion
import com.example.pulsehome.model.codificarEstadoNodo
import com.example.pulsehome.model.codificarLectura
import com.example.pulsehome.model.comandoVigente
import com.example.pulsehome.model.decodificarComando
import com.example.pulsehome.model.decodificarConfirmacion
import com.example.pulsehome.model.esCodigoHogarValido
import com.example.pulsehome.model.leerJsonPlano
import com.example.pulsehome.model.valorDeComandoValido
import com.hivemq.client.mqtt.datatypes.MqttQos
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Une la configuración (rol y código de hogar) con la conexión MQTT y entrega a la app los
// dispositivos del hogar. Vive mientras viva la aplicación, para que la conexión no se corte
// al cambiar de pantalla.
//
//  - Rol NODO_SENSOR: genera las lecturas con el simulador, las publica y atiende comandos.
//  - Rol MONITOR: recibe lecturas y estado, y envía comandos desde la pantalla Activador.
//
// Los datos son simulados. En la EV3 el simulador se reemplaza por el ESP32 real.
@OptIn(ExperimentalCoroutinesApi::class)
class SesionHogar(
    private val scope: CoroutineScope,
    private val ajustes: Ajustes,
    private val simulador: FakeDeviceRepository,
    private val ahora: () -> Long = { System.currentTimeMillis() },
    // true mientras haya una sesión iniciada. Sin sesión no se abre ninguna conexión MQTT.
    private val autenticado: Flow<Boolean> = flowOf(true)
) : DevicesRepository {

    private val _dispositivos = MutableStateFlow(dispositivosDelHogar(null, false, false))
    private val _enLinea = MutableStateFlow(false)
    private val _actuadores = MutableStateFlow(ActuadoresNodo())
    private val _ultimaActividad = MutableStateFlow(0L)
    private val pendientes = ConcurrentHashMap<String, Pendiente>()

    @Volatile private var conexion: ConexionMqtt? = null
    @Volatile private var configActual: ConfigHogar? = null

    companion object {
        const val TIEMPO_ESPERA_MS = 5_000L
    }

    // true cuando este celular tiene conexión con el broker.
    val enLinea: StateFlow<Boolean> = _enLinea

    // Hora (ms) del último mensaje recibido (monitor) o de la última lectura enviada (nodo).
    // 0 si todavía no hubo actividad. Se muestra en el Activador como diagnóstico.
    val ultimaActividad: StateFlow<Long> = _ultimaActividad

    // Nodo: lo que el nodo tiene ahora. Monitor: lo último que el nodo confirmó.
    val actuadores: StateFlow<ActuadoresNodo> = _actuadores

    override fun observeDevices(): Flow<List<Device>> = _dispositivos

    fun iniciar() {
        scope.launch {
            combine(ajustes.config, autenticado) { cfg, ok -> if (ok) cfg else null }
                .collectLatest { cfg -> if (cfg == null) reiniciarEstado() else ejecutar(cfg) }
        }
    }

    // ---------- Monitor: enviar un comando ----------

    private class Pendiente(
        val comando: Comando,
        val respuesta: CompletableDeferred<Boolean> = CompletableDeferred()
    )

    // Envía el comando y espera la confirmación del nodo hasta TIEMPO_ESPERA_MS.
    // Solo funciona en rol monitor, con conexión y con un valor válido.
    suspend fun enviarComando(tipo: TipoComando, valor: String): EstadoComando {
        val cfg = configActual ?: return EstadoComando.SIN_RESPUESTA
        val con = conexion ?: return EstadoComando.SIN_RESPUESTA
        if (cfg.rol != Rol.MONITOR || !valorDeComandoValido(tipo, valor)) {
            return EstadoComando.SIN_RESPUESTA
        }
        val comando = Comando(UUID.randomUUID().toString(), tipo, valor, ahora())
        val pendiente = Pendiente(comando)
        pendientes[comando.id] = pendiente
        val enviado = con.publicar(
            Temas.comandos(cfg.codigoHogar), codificarComando(comando), MqttQos.AT_LEAST_ONCE
        )
        if (!enviado) {
            pendientes.remove(comando.id)
            return EstadoComando.SIN_RESPUESTA
        }
        // El finally asegura que el comando salga de la lista aunque se cancele la espera.
        val aceptado = try {
            withTimeoutOrNull(TIEMPO_ESPERA_MS) { pendiente.respuesta.await() }
        } finally {
            pendientes.remove(comando.id)
        }
        return when (aceptado) {
            true -> EstadoComando.CONFIRMADO
            false -> EstadoComando.RECHAZADO
            null -> EstadoComando.SIN_RESPUESTA
        }
    }

    // ---------- Ciclo de vida de la conexión ----------

    // Deja todo como al abrir la app por primera vez. También se usa al cerrar sesión.
    private fun reiniciarEstado() {
        configActual = null
        _actuadores.value = ActuadoresNodo()
        pendientes.clear()
        _dispositivos.value = dispositivosDelHogar(null, false, false)
        _enLinea.value = false
        _ultimaActividad.value = 0L
        simulador.forzarEscenario(null)
        SensorReading.gasMaxPercent = SensorReading.GAS_MAX_PERCENT
    }

    // Se lanza cuando el celular lleva demasiado tiempo sin conexión con el broker.
    private class ReintentarConexion : Exception("Reintentar conexión")

    private suspend fun ejecutar(cfg: ConfigHogar) {
        reiniciarEstado()
        configActual = cfg

        // Un código inválido nunca llega a un tema MQTT.
        if (!esCodigoHogarValido(cfg.codigoHogar)) return

        // Si la conexión no vuelve sola, se crea una conexión nueva con usuario y clave completos.
        while (true) {
            val reintentar = ejecutarUnaVez(cfg)
            if (!reintentar) return
            delay(1_000)
        }
    }

    // Abre una conexión y mantiene el rol hasta que se cancele. Devuelve true si debe reintentar.
    private suspend fun ejecutarUnaVez(cfg: ConfigHogar): Boolean {
        val con = ConexionMqtt(cfg.codigoHogar, cfg.rol)
        conexion = con
        try {
            con.conectar()
            coroutineScope {
                launch { con.conectado.collect { _enLinea.value = it } }
                launch { vigilarConexion(con) }
                if (cfg.rol == Rol.NODO_SENSOR) {
                    lanzarNodo(cfg.codigoHogar, con)
                } else {
                    lanzarMonitor(cfg.codigoHogar, con)
                }
            }
            return false
        } catch (e: ReintentarConexion) {
            return true
        } finally {
            conexion = null
            con.cerrar()
            _enLinea.value = false
        }
    }

    // Si pasan 15 segundos sin conexión, la reconexión automática de la librería falló
    // (por ejemplo, el broker rechaza el usuario al reconectar). Se pide una conexión nueva.
    private suspend fun vigilarConexion(con: ConexionMqtt) {
        con.conectado.collectLatest { ok ->
            if (!ok) {
                delay(15_000)
                throw ReintentarConexion()
            }
        }
    }

    // ---------- Rol monitor ----------

    private sealed interface Evento {
        data class Mensaje(val m: MensajeMqtt) : Evento
        data class Conexion(val ok: Boolean) : Evento
        data object Tic : Evento
    }

    private fun CoroutineScope.lanzarMonitor(codigo: String, con: ConexionMqtt) {
        val vista = VistaMonitor(codigo)
        val tics = flow {
            while (true) {
                delay(1_000)
                emit(Evento.Tic)
            }
        }
        // Todos los eventos pasan por un solo colector: no hay carreras con el estado.
        launch {
            merge(
                con.mensajes.map<MensajeMqtt, Evento> { Evento.Mensaje(it) },
                con.conectado.map<Boolean, Evento> { Evento.Conexion(it) },
                tics
            ).collect { evento ->
                val cambio = when (evento) {
                    is Evento.Mensaje -> {
                        _ultimaActividad.value = ahora()
                        procesarConfirmacion(evento.m)
                        procesarConfig(codigo, evento.m)
                        vista.alMensaje(evento.m.tema, evento.m.texto, ahora())
                    }
                    is Evento.Conexion -> vista.alCambiarConexion(evento.ok)
                    Evento.Tic -> vista.alTic(ahora())
                }
                if (cambio) _dispositivos.value = vista.dispositivos()
            }
        }
    }

    // Las confirmaciones del nodo llegan por el tema "estado".
    private fun procesarConfirmacion(m: MensajeMqtt) {
        val conf = decodificarConfirmacion(m.texto) ?: return
        val pendiente = pendientes[conf.idComando] ?: return // solo las que este celular pidió
        if (conf.aceptado) {
            val comando = pendiente.comando
            _actuadores.update { it.aplicar(comando) }
            if (comando.tipo == TipoComando.UMBRAL_GAS) {
                SensorReading.gasMaxPercent = comando.valor.toDouble()
            }
        }
        pendiente.respuesta.complete(conf.aceptado)
    }

    // El nodo informa su configuración vigente. El monitor la copia para mostrar el estado real,
    // también después de reiniciarse.
    private fun procesarConfig(codigo: String, m: MensajeMqtt) {
        if (m.tema != Temas.config(codigo)) return
        val config = decodificarConfig(m.texto) ?: return
        _actuadores.value = config
        SensorReading.gasMaxPercent = config.umbralGasPorcentaje.toDouble()
    }

    // ---------- Rol nodo sensor (simulado) ----------

    private fun CoroutineScope.lanzarNodo(codigo: String, con: ConexionMqtt) {
        val sensorConectado = AtomicBoolean(true)
        val procesados = LinkedHashSet<String>()
        // true mientras la última lectura estuvo fuera de rango (para activar la alarma una vez por episodio).
        // Variables que ya están fuera de rango. Cada una que entra de nuevo vuelve a activar la alarma.
        val enAlerta: MutableSet<SensorVariable> = ConcurrentHashMap.newKeySet()

        // El simulador genera las lecturas; cada una se publica en el broker.
        launch {
            var ultimoEstado: EstadoNodo? = null
            // Se combina con el estado del broker: si el celular pierde la conexión, los
            // dispositivos se muestran desconectados en vez de seguir "En línea".
            combine(simulador.observeDevices(), con.conectado) { lista, enLinea -> lista to enLinea }
                .collect { (lista, enLinea) ->
                val sensor = lista.firstOrNull { it.kind == DeviceKind.SENSOR_NODE }
                val conectado = sensor?.connection == ConnectionStatus.CONNECTED
                sensorConectado.set(conectado)
                val estado = if (conectado) EstadoNodo.CONECTADO else EstadoNodo.DESCONECTADO
                if (estado != ultimoEstado) {
                    ultimoEstado = estado
                    con.publicar(Temas.estado(codigo), codificarEstadoNodo(estado), MqttQos.AT_LEAST_ONCE, true)
                }
                sensor?.reading?.takeIf { conectado }?.let {
                    if (con.publicar(Temas.lecturas(codigo), codificarLectura(it), MqttQos.AT_MOST_ONCE)) {
                        _ultimaActividad.value = ahora()
                    }
                    respuestaAutomatica(codigo, con, it, enAlerta)
                }
                _dispositivos.value = lista.map { d ->
                    when {
                        !enLinea -> d.copy(connection = ConnectionStatus.DISCONNECTED)
                        d.kind == DeviceKind.SENSOR_NODE -> d
                        else -> d.copy(connection = ConnectionStatus.CONNECTED)
                    }
                }
            }
        }

        // Al conectarse (y al reconectarse) el nodo informa su estado actual.
        launch {
            con.conectado.collect { ok ->
                if (ok) {
                    val estado = if (sensorConectado.get()) EstadoNodo.CONECTADO else EstadoNodo.DESCONECTADO
                    con.publicar(Temas.estado(codigo), codificarEstadoNodo(estado), MqttQos.AT_LEAST_ONCE, true)
                    publicarConfig(codigo, con)
                }
            }
        }

        // Comandos que llegan del monitor.
        launch {
            con.mensajes.collect { m ->
                if (m.tema == Temas.comandos(codigo)) atenderComando(codigo, con, m.texto, procesados)
            }
        }
    }

    private fun atenderComando(
        codigo: String,
        con: ConexionMqtt,
        texto: String,
        procesados: MutableSet<String>
    ) {
        val comando = decodificarComando(texto)
        if (comando == null || !comandoVigente(comando, ahora())) {
            // Mensaje inválido o vencido: se rechaza (si trae un id legible, se avisa al monitor).
            val id = leerJsonPlano(texto)?.get("id")
            if (id != null && id.matches(Regex("^[A-Za-z0-9-]{1,36}$"))) {
                con.publicar(Temas.estado(codigo), codificarConfirmacion(Confirmacion(id, false)), MqttQos.AT_LEAST_ONCE)
            }
            return
        }
        // QoS 1 puede entregar el mismo comando dos veces: el segundo no se vuelve a aplicar.
        if (procesados.add(comando.id)) {
            if (procesados.size > 50) procesados.remove(procesados.first())
            _actuadores.update { it.aplicar(comando) }
            when (comando.tipo) {
                TipoComando.UMBRAL_GAS -> SensorReading.gasMaxPercent = comando.valor.toDouble()
                TipoComando.ESCENARIO -> simulador.forzarEscenario(_actuadores.value.escenario)
                else -> Unit
            }
        }
        con.publicar(Temas.estado(codigo), codificarConfirmacion(Confirmacion(comando.id, true)), MqttQos.AT_LEAST_ONCE)
        publicarConfig(codigo, con)
    }

    // Respuesta automática del nodo, sin esperar al monitor:
    //  - Si cualquiera de las tres variables sale de rango, activa la alarma (una vez por variable,
    //    así el monitor puede silenciarla sin que vuelva a sonar mientras esa variable siga fuera de rango).
    // Después publica su configuración (retenida) para que el monitor vea el estado real.
    // El prototipo solo alerta (alarma y notificación): no corta el gas ni corrige ninguna variable.
    private fun respuestaAutomatica(
        codigo: String,
        con: ConexionMqtt,
        lectura: SensorReading,
        enAlerta: MutableSet<SensorVariable>
    ) {
        // Una variable que sale de rango es una alerta nueva. Si ya había otra fuera de rango y se
        // silenció la alarma, la nueva vuelve a hacerla sonar. Las que siguen fuera de rango no repiten.
        val fuera = SensorVariable.entries.filter { lectura.isOutOfRange(it) }.toSet()
        val nuevas = fuera.filter { enAlerta.add(it) }
        enAlerta.retainAll(fuera)
        if (nuevas.isEmpty()) return
        _actuadores.update { it.copy(alarmaActiva = true) }
        publicarConfig(codigo, con)
    }

    // Se publica de a una: dos corrutinas no deben mandar la configuración al mismo tiempo con valores distintos.
    @Synchronized
    private fun publicarConfig(codigo: String, con: ConexionMqtt) {
        con.publicar(Temas.config(codigo), codificarConfig(_actuadores.value), MqttQos.AT_LEAST_ONCE, true)
    }
}
