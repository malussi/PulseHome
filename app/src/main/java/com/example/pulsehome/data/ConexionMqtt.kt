package com.example.pulsehome.data

import android.util.Log
import com.example.pulsehome.model.EstadoNodo
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.Temas
import com.example.pulsehome.model.codificarEstadoNodo
import com.example.pulsehome.BuildConfig
import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import com.hivemq.client.mqtt.mqtt3.Mqtt3ClientBuilder

data class MensajeMqtt(val tema: String, val texto: String)

// Conexión MQTT de este celular con el broker, por WiFi y cifrada con TLS (puerto 8883).
// El nodo sensor simulado se suscribe a "comandos"; el monitor, a "lecturas", "estado" y "config".
// Si la conexión se cae, la librería reintenta sola (1 s, 2 s, 4 s... hasta un máximo de 10 s)
// y la suscripción se repite en cada reconexión.
class ConexionMqtt(
    private val codigoHogar: String,
    private val rol: Rol
) {
    private val _conectado = MutableStateFlow(false)
    val conectado: StateFlow<Boolean> = _conectado

    private val _mensajes = MutableSharedFlow<MensajeMqtt>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val mensajes: SharedFlow<MensajeMqtt> = _mensajes

    private val temasSuscritos: List<String> = when (rol) {
        Rol.NODO_SENSOR -> listOf(Temas.comandos(codigoHogar))
        Rol.MONITOR -> listOf(Temas.lecturas(codigoHogar), Temas.estado(codigoHogar), Temas.config(codigoHogar))
    }

    private val cliente: Mqtt3AsyncClient = crearCliente()

    private fun crearCliente(): Mqtt3AsyncClient {
        var constructor: Mqtt3ClientBuilder = MqttClient.builder()
            .useMqttVersion3()
            .identifier("ph-${rol.clave}-${UUID.randomUUID().toString().take(8)}")
            .serverHost(BROKER_HOST)
            .serverPort(BROKER_PUERTO_TLS)
            .sslWithDefaultConfig()
            .automaticReconnect()
            .initialDelay(1, TimeUnit.SECONDS)
            .maxDelay(10, TimeUnit.SECONDS)
            .applyAutomaticReconnect()
            .addConnectedListener {
                Log.i(TAG, "Conectado al broker")
                _conectado.value = true
                suscribir()
            }
            .addDisconnectedListener { contexto ->
                _conectado.value = false
                // Se registra el motivo para poder diagnosticar cortes (Logcat, filtro "PulseHomeMqtt").
                Log.w(TAG, "Desconectado. Origen=${contexto.source} Causa=${contexto.cause}")
            }

        // Estos valores los usa la librería al RECONECTAR automáticamente.
        if (BROKER_USUARIO.isNotEmpty()) {
            constructor = constructor.simpleAuth()
                .username(BROKER_USUARIO)
                .password(BROKER_CLAVE.toByteArray(StandardCharsets.UTF_8))
                .applySimpleAuth()
        }
        if (rol == Rol.NODO_SENSOR) {
            constructor = constructor.willPublish()
                .topic(Temas.estado(codigoHogar))
                .payload(codificarEstadoNodo(EstadoNodo.DESCONECTADO).toByteArray(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .applyWillPublish()
        }
        return constructor.buildAsync()
    }

    fun conectar() {
        val testamento = codificarEstadoNodo(EstadoNodo.DESCONECTADO).toByteArray(StandardCharsets.UTF_8)
        val base = cliente.connectWith().keepAlive(20)
        // Si hay usuario y contraseña configurados (broker privado), se envían al conectar.
        val conAutenticacion = if (BROKER_USUARIO.isNotEmpty()) {
            base.simpleAuth()
                .username(BROKER_USUARIO)
                .password(BROKER_CLAVE.toByteArray(StandardCharsets.UTF_8))
                .applySimpleAuth()
        } else {
            base
        }
        val futuro = if (rol == Rol.NODO_SENSOR) {
            // Testamento (last will): si el nodo se cae sin avisar, el broker publica "desconectado".
            conAutenticacion
                .willPublish()
                .topic(Temas.estado(codigoHogar))
                .payload(testamento)
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .applyWillPublish()
                .send()
        } else {
            conAutenticacion.send()
        }
        futuro.whenComplete { _, error ->
            if (error != null) Log.w(TAG, "No se pudo conectar al broker: ${error.message}")
        }
    }

    private fun suscribir() {
        for (tema in temasSuscritos) {
            cliente.subscribeWith()
                .topicFilter(tema)
                .qos(MqttQos.AT_LEAST_ONCE)
                .callback { publicacion ->
                    // Se descarta lo que no sea un mensaje corto de texto.
                    val bytes = publicacion.payloadAsBytes
                    if (bytes.size <= MAX_BYTES) {
                        _mensajes.tryEmit(
                            MensajeMqtt(
                                publicacion.topic.toString(),
                                String(bytes, StandardCharsets.UTF_8)
                            )
                        )
                    }
                }
                .send()
        }
    }

    // Publica un mensaje. Si no hay conexión devuelve false y no hace nada.
    fun publicar(tema: String, texto: String, qos: MqttQos, retener: Boolean = false): Boolean {
        if (!_conectado.value) return false
        cliente.publishWith()
            .topic(tema)
            .payload(texto.toByteArray(StandardCharsets.UTF_8))
            .qos(qos)
            .retain(retener)
            .send()
            .whenComplete { _, error ->
                if (error != null) Log.w(TAG, "No se pudo publicar en $tema: ${error.message}")
            }
        return true
    }

    // Cierre ordenado: el nodo avisa "desconectado" antes de irse.
    fun cerrar() {
        if (rol == Rol.NODO_SENSOR && _conectado.value) {
            publicar(Temas.estado(codigoHogar), codificarEstadoNodo(EstadoNodo.DESCONECTADO), MqttQos.AT_LEAST_ONCE, true)
        }
        cliente.disconnect()
        _conectado.value = false
    }

    companion object {
        private const val TAG = "PulseHomeMqtt"
        private const val MAX_BYTES = 512

        // Los datos del broker vienen de local.properties (ver app/build.gradle.kts).
        // Por defecto es el broker público de pruebas. Solo viajan datos simulados.
        val BROKER_HOST: String = BuildConfig.MQTT_HOST
        private val BROKER_USUARIO: String = BuildConfig.MQTT_USUARIO
        private val BROKER_CLAVE: String = BuildConfig.MQTT_CLAVE
        const val BROKER_PUERTO_TLS = 8883
    }
}