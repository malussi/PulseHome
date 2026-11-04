package com.example.pulsehome.data

import com.example.pulsehome.model.ActuadoresNodo
import com.example.pulsehome.model.Comando
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.Escenario
import com.example.pulsehome.model.SensorReading
import com.example.pulsehome.model.Temas
import com.example.pulsehome.model.TipoComando
import com.example.pulsehome.model.aplicar
import com.example.pulsehome.model.codificarEstadoNodo
import com.example.pulsehome.model.codificarLectura
import com.example.pulsehome.model.comandoVigente
import com.example.pulsehome.model.EstadoNodo
import com.example.pulsehome.model.esCodigoHogarValido
import com.example.pulsehome.model.faseDelSimulador
import com.example.pulsehome.model.generarCodigoHogar
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VistaMonitorTest {
    private val codigo = "PH-7K3Q"
    private fun lectura(ts: Long, gas: Double = 8.0) =
        codificarLectura(SensorReading(24.0, 45.0, gas, ts))
    private fun sensor(v: VistaMonitor) = v.dispositivos().first { it.kind == DeviceKind.SENSOR_NODE }

    @Test
    fun alInicioTodoEstaDesconectado() {
        val v = VistaMonitor(codigo)
        assertTrue(v.dispositivos().all { it.connection == ConnectionStatus.DISCONNECTED })
        assertNull(sensor(v).reading)
    }

    @Test
    fun conBrokerYLecturaElSensorQuedaConectado() {
        val v = VistaMonitor(codigo)
        v.alCambiarConexion(true)
        assertTrue(v.alMensaje(Temas.lecturas(codigo), lectura(1_000), 5_000))
        assertEquals(ConnectionStatus.CONNECTED, sensor(v).connection)
        // la hora es la de llegada al monitor (5_000), no la que trae el mensaje (1_000)
        assertEquals(5_000L, sensor(v).reading?.measuredAtMillis)
    }

    @Test
    fun lecturasConRelojDistintoEnElNodo_seAceptanSiempre() {
        val v = VistaMonitor(codigo)
        v.alCambiarConexion(true)
        assertTrue(v.alMensaje(Temas.lecturas(codigo), lectura(2_000), 10))
        // el reloj del nodo retrocedió: igual se acepta y se estampa con la hora del monitor
        assertTrue(v.alMensaje(Temas.lecturas(codigo), lectura(1_000), 20))
        assertEquals(20L, sensor(v).reading?.measuredAtMillis)
    }

    @Test
    fun mensajeInvalidoOTemaAjeno_noCambiaNada() {
        val v = VistaMonitor(codigo)
        v.alCambiarConexion(true)
        assertFalse(v.alMensaje(Temas.lecturas(codigo), "basura", 0))
        assertFalse(v.alMensaje(Temas.lecturas(codigo), "{\"t\":900,\"h\":1,\"g\":1,\"ts\":5}", 0))
        assertFalse(v.alMensaje(Temas.lecturas("OTRO-HOGAR"), lectura(3_000), 0))
        assertNull(sensor(v).reading)
    }

    @Test
    fun testamentoDelNodo_loMarcaDesconectadoYConservaLaUltimaLectura() {
        val v = VistaMonitor(codigo)
        v.alCambiarConexion(true)
        v.alMensaje(Temas.lecturas(codigo), lectura(1_000, gas = 62.0), 0)
        assertTrue(v.alMensaje(Temas.estado(codigo), codificarEstadoNodo(EstadoNodo.DESCONECTADO), 10))
        assertEquals(ConnectionStatus.DISCONNECTED, sensor(v).connection)
        assertEquals(62.0, sensor(v).reading?.gasPercent ?: 0.0, 0.0)
        assertFalse(sensor(v).hasCurrentAlert) // desconectado no cuenta como alerta vigente
    }

    @Test
    fun sinLecturasPorMuchoTiempo_seMarcaDesconectado() {
        val v = VistaMonitor(codigo, tiempoSinLecturasMs = 10_000)
        v.alCambiarConexion(true)
        v.alMensaje(Temas.lecturas(codigo), lectura(1_000), 100_000)
        assertFalse(v.alTic(105_000))
        assertTrue(v.alTic(111_000))
        assertEquals(ConnectionStatus.DISCONNECTED, sensor(v).connection)
        assertFalse(v.alTic(112_000)) // no repite
    }

    @Test
    fun siSePierdeElBroker_todoQuedaDesconectado() {
        val v = VistaMonitor(codigo)
        v.alCambiarConexion(true)
        v.alMensaje(Temas.lecturas(codigo), lectura(1_000), 0)
        assertTrue(v.alCambiarConexion(false))
        assertTrue(v.dispositivos().all { it.connection == ConnectionStatus.DISCONNECTED })
        assertFalse(v.alCambiarConexion(false))
    }

    @Test
    fun comandosActualizanElEstadoDelNodo() {
        var a = ActuadoresNodo()
        a = a.aplicar(Comando("2", TipoComando.ALARMA, "activar", 1))
        a = a.aplicar(Comando("3", TipoComando.UMBRAL_GAS, "30", 1))
        a = a.aplicar(Comando("4", TipoComando.ESCENARIO, "fuga_gas", 1))
        assertEquals(ActuadoresNodo(true, 30, Escenario.FUGA_GAS), a)
        a = a.aplicar(Comando("5", TipoComando.ALARMA, "silenciar", 2))
        assertFalse(a.alarmaActiva)
    }

    @Test
    fun escenariosApuntanAFasesDelSimulador() {
        assertEquals(0, Escenario.NORMAL.faseDelSimulador())
        assertEquals(2, Escenario.TEMPERATURA_ALTA.faseDelSimulador())
        assertEquals(3, Escenario.HUMEDAD_BAJA.faseDelSimulador())
        assertEquals(4, Escenario.FUGA_GAS.faseDelSimulador())
    }

    @Test
    fun comandoVencidoNoEsVigente() {
        val c = Comando("1", TipoComando.ALARMA, "activar", 1_000_000)
        assertTrue(comandoVigente(c, 1_050_000))
        assertTrue(comandoVigente(c, 950_000))
        assertTrue(comandoVigente(c, 1_500_000))
        assertFalse(comandoVigente(c, 1_700_000))
        assertFalse(comandoVigente(c, 300_000))
    }

    @Test
    fun codigoGeneradoEsValidoYTieneFormato() {
        repeat(200) {
            val c = generarCodigoHogar(Random(it))
            assertTrue(c, esCodigoHogarValido(c))
            assertTrue(c.startsWith("PH-") && c.length == 9)
        }
    }

    @Test
    fun umbralDeGasConfigurableCambiaLaAlerta() {
        try {
            val lectura = SensorReading(24.0, 45.0, 25.0, 1)
            assertTrue(lectura.isGasOutOfRange) // 25 > 20
            SensorReading.gasMaxPercent = 30.0
            assertFalse(lectura.isGasOutOfRange)
        } finally {
            SensorReading.gasMaxPercent = SensorReading.GAS_MAX_PERCENT
        }
    }
}
