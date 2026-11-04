package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MensajesTest {

    @Test
    fun lecturaDaLaVueltaSinPerderDatos() {
        val original = SensorReading(24.6, 44.0, 10.0, 1_760_000_000_000L)
        assertEquals(original, decodificarLectura(codificarLectura(original)))
    }

    @Test
    fun lecturaFueraDeRangoFisicoSeDescarta() {
        assertNull(decodificarLectura("{\"t\":300,\"h\":40,\"g\":5,\"ts\":1000}"))
        assertNull(decodificarLectura("{\"t\":20,\"h\":140,\"g\":5,\"ts\":1000}"))
        assertNull(decodificarLectura("{\"t\":20,\"h\":40,\"g\":-1,\"ts\":1000}"))
        assertNull(decodificarLectura("{\"t\":20,\"h\":40,\"g\":5,\"ts\":0}"))
    }

    @Test
    fun mensajesMalFormadosSeDescartan() {
        assertNull(decodificarLectura(""))
        assertNull(decodificarLectura("hola"))
        assertNull(decodificarLectura("{\"t\":20,\"h\":40,\"g\":5}"))              // falta ts
        assertNull(decodificarLectura("{\"t\":\"abc\",\"h\":40,\"g\":5,\"ts\":1}"))
        assertNull(decodificarLectura("{\"t\":20,\"h\":40,\"g\":5,\"ts\":1,\"x\":[1]}"))
        assertNull(decodificarLectura("{\"t\":20,\"t\":21,\"h\":40,\"g\":5,\"ts\":1}")) // clave repetida
        assertNull(decodificarLectura("{\"t\":20,\"h\":40,\"g\":5,\"ts\":1} basura"))
        assertNull(decodificarLectura("{" + "\"t\":20,".repeat(100) + "}"))        // demasiado largo
    }

    @Test
    fun estadoDelNodo() {
        assertEquals(EstadoNodo.DESCONECTADO,
            decodificarEstadoNodo(codificarEstadoNodo(EstadoNodo.DESCONECTADO)))
        assertEquals(EstadoNodo.CONECTADO,
            decodificarEstadoNodo(codificarEstadoNodo(EstadoNodo.CONECTADO)))
        assertNull(decodificarEstadoNodo("{\"nodo\":\"quemado\"}"))
    }

    @Test
    fun comandoDaLaVuelta() {
        val c = Comando("a1b2-c3", TipoComando.UMBRAL_GAS, "25", 1_760_000_000_000L)
        assertEquals(c, decodificarComando(codificarComando(c)))
        val v = Comando("x1", TipoComando.ALARMA, "silenciar", 5L)
        assertEquals(v, decodificarComando(codificarComando(v)))
    }

    @Test
    fun comandoConValorInvalidoSeRechaza() {
        assertNull(decodificarComando("{\"id\":\"a\",\"cmd\":\"valvula_gas\",\"valor\":\"cortar\",\"ts\":1}"))
        assertNull(decodificarComando("{\"id\":\"a\",\"cmd\":\"umbral_gas\",\"valor\":\"5\",\"ts\":1}"))
        assertNull(decodificarComando("{\"id\":\"a\",\"cmd\":\"umbral_gas\",\"valor\":\"90\",\"ts\":1}"))
        assertNull(decodificarComando("{\"id\":\"a\",\"cmd\":\"formatear\",\"valor\":\"x\",\"ts\":1}"))
        assertNull(decodificarComando("{\"id\":\"a b\",\"cmd\":\"alarma\",\"valor\":\"activar\",\"ts\":1}"))
        assertNull(decodificarComando("{\"cmd\":\"alarma\",\"valor\":\"activar\",\"ts\":1}"))
    }

    @Test
    fun valoresDeComandoValidos() {
        assertTrue(valorDeComandoValido(TipoComando.ALARMA, "silenciar"))
        assertTrue(valorDeComandoValido(TipoComando.UMBRAL_GAS, "10"))
        assertTrue(valorDeComandoValido(TipoComando.UMBRAL_GAS, "40"))
        assertFalse(valorDeComandoValido(TipoComando.UMBRAL_GAS, "45"))
        assertTrue(valorDeComandoValido(TipoComando.ESCENARIO, "fuga_gas"))
        assertFalse(valorDeComandoValido(TipoComando.ESCENARIO, "terremoto"))
    }

    @Test
    fun confirmacionDaLaVuelta() {
        assertEquals(Confirmacion("c-1", true), decodificarConfirmacion(codificarConfirmacion(Confirmacion("c-1", true))))
        assertEquals(Confirmacion("c-1", false), decodificarConfirmacion(codificarConfirmacion(Confirmacion("c-1", false))))
        assertNull(decodificarConfirmacion("{\"conf\":\"c-1\",\"res\":\"tal vez\"}"))
    }

    @Test
    fun temasUsanElCodigoDeHogar() {
        assertEquals("pulsehome/PH-7K3Q/lecturas", Temas.lecturas("PH-7K3Q"))
        assertEquals("pulsehome/PH-7K3Q/comandos", Temas.comandos("PH-7K3Q"))
    }

    @Test
    fun codigoDeHogar() {
        assertTrue(esCodigoHogarValido("PH-7K3Q"))
        assertFalse(esCodigoHogarValido("casa1"))
        assertFalse(esCodigoHogarValido("casa 1234"))
        assertFalse(esCodigoHogarValido("casa_1234"))
        assertFalse(esCodigoHogarValido("a/b/c/d/e"))
        assertFalse(esCodigoHogarValido("#".repeat(8)))
        assertFalse(esCodigoHogarValido("A".repeat(33)))
    }
}
