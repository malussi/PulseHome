package com.example.pulsehome.data

import com.example.pulsehome.model.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

// Pruebas de los lectores de datos de Firestore (estático) y de la Realtime Database (dinámico).
// No usan Firebase.
class DeviceSnapshotMapperTest {

    private fun dinamico(lectura: Any? = mapOf(
        "temperatureCelsius" to 22L,
        "relativeHumidity" to 48.5,
        "measuredAtMillis" to 1_794_236_400_000L
    ), conectado: Any = true) = mapOf("connected" to conectado, "reading" to lectura)

    private val estatico = DispositivoEstatico("dev-01", "Laboratorio", "Sala 1")

    @Test fun parteEstaticaLeeNombreYUbicacion() {
        val e = parseEstatico("dev-01", mapOf("name" to "Laboratorio", "location" to "Sala 1"))
        assertEquals(estatico, e)
    }

    @Test fun parteEstaticaRechazaIdFaltanteYCamposVacios() {
        assertThrows(IllegalArgumentException::class.java) { parseEstatico(null, mapOf("name" to "a", "location" to "b")) }
        assertThrows(IllegalArgumentException::class.java) { parseEstatico("x", null) }
        assertThrows(IllegalArgumentException::class.java) { parseEstatico("x", mapOf("name" to "  ", "location" to "b")) }
        assertThrows(IllegalArgumentException::class.java) { parseEstatico("x", mapOf("name" to "a")) }
    }

    @Test fun aceptaEnterosYDecimalesEnLaParteDinamica() {
        val d = combinarDispositivo(estatico, parseDinamico(dinamico()))
        assertEquals("dev-01", d.id)
        assertEquals(ConnectionStatus.CONNECTED, d.connection)
        assertEquals(22.0, d.reading!!.temperatureCelsius, 0.0)
        assertEquals(48.5, d.reading!!.relativeHumidity, 0.0)
        assertEquals(1_794_236_400_000L, d.reading!!.measuredAtMillis)
    }

    @Test fun dispositivoSinNodoDinamicoQuedaSinConexionYSinLectura() {
        val d = combinarDispositivo(estatico, null)
        assertEquals(ConnectionStatus.DISCONNECTED, d.connection)
        assertNull(d.reading)
        assertFalse(d.hasCurrentAlert)
    }

    @Test fun sinGasInformaCeroYNoGeneraAlerta() {
        val d = combinarDispositivo(estatico, parseDinamico(dinamico()))
        assertEquals(0.0, d.reading!!.gasPercent, 0.0)
        assertFalse(d.hasCurrentAlert)
    }

    @Test fun leeElGasCuandoViene() {
        val d = combinarDispositivo(estatico, parseDinamico(dinamico(mapOf(
            "temperatureCelsius" to 22, "relativeHumidity" to 48,
            "gasPercent" to 35.0, "measuredAtMillis" to 123L))))
        assertEquals(35.0, d.reading!!.gasPercent, 0.0)
        assertTrue(d.hasCurrentAlert)
    }

    @Test fun laLecturaAusenteNoSeInventaComoCero() {
        assertNull(parseDinamico(mapOf("connected" to true)).reading)
    }

    @Test fun ignoraElCampoSourceDeLasLecturasManuales() {
        val d = combinarDispositivo(estatico, parseDinamico(dinamico(mapOf(
            "temperatureCelsius" to 34.0, "relativeHumidity" to 75.0,
            "measuredAtMillis" to 123L, "source" to "manual"))))
        assertTrue(d.hasCurrentAlert)
    }

    @Test fun dispositivoDesconectadoConservaLecturaSinAlertaActual() {
        val d = combinarDispositivo(estatico, parseDinamico(dinamico(mapOf(
            "temperatureCelsius" to 40.0, "relativeHumidity" to 80.0,
            "measuredAtMillis" to 123L), conectado = false)))
        assertNotNull(d.reading)
        assertFalse(d.hasCurrentAlert)
    }

    @Test fun rechazaLecturasConTiposOFuerasDeRango() {
        val invalidas = listOf(
            mapOf("temperatureCelsius" to "22", "relativeHumidity" to 50, "measuredAtMillis" to 123L),
            mapOf("temperatureCelsius" to Double.NaN, "relativeHumidity" to 50, "measuredAtMillis" to 123L),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to 101, "measuredAtMillis" to 123L),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to -1, "measuredAtMillis" to 123L),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to 50, "measuredAtMillis" to 0),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to 50, "measuredAtMillis" to 123.5),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to 50),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to 50, "measuredAtMillis" to 123L, "gasPercent" to 101),
            mapOf("temperatureCelsius" to 22, "relativeHumidity" to 50, "measuredAtMillis" to 123L, "gasPercent" to -5)
        )
        invalidas.forEach { lectura ->
            assertThrows(IllegalArgumentException::class.java) { parseDinamico(dinamico(lectura)) }
        }
    }

    @Test fun aceptaLosLimitesFisicosDeLaHumedad() {
        listOf(0, 100).forEach { humedad ->
            val d = parseDinamico(dinamico(mapOf(
                "temperatureCelsius" to 20, "relativeHumidity" to humedad, "measuredAtMillis" to 123L)))
            assertEquals(humedad.toDouble(), d.reading!!.relativeHumidity, 0.0)
        }
    }

    @Test fun rechazaDatosDinamicosMalFormados() {
        assertThrows(IllegalArgumentException::class.java) { parseDinamico("mal") }
        assertThrows(IllegalArgumentException::class.java) { parseDinamico(dinamico("mal")) }
        assertThrows(IllegalArgumentException::class.java) { parseDinamico(dinamico(conectado = "true")) }
    }

    // ---------- config (alarma y umbral de gas, escritos por el Arduino) ----------

    @Test fun sinConfigUsaLosValoresPorDefecto() {
        val d = combinarDispositivo(estatico, parseDinamico(dinamico()))
        assertFalse(d.config.alarmaActiva)
        assertEquals(10, d.config.umbralGasPorcentaje)
    }

    @Test fun leeLaConfigDelDispositivo() {
        val valor = dinamico() + ("config" to mapOf("alarmActive" to true, "gasThresholdPercent" to 30L))
        val d = combinarDispositivo(estatico, parseDinamico(valor))
        assertTrue(d.config.alarmaActiva)
        assertEquals(30, d.config.umbralGasPorcentaje)
    }

    @Test fun configIncompletaCompletaConLosValoresPorDefecto() {
        val valor = dinamico() + ("config" to mapOf("alarmActive" to true))
        val d = combinarDispositivo(estatico, parseDinamico(valor))
        assertTrue(d.config.alarmaActiva)
        assertEquals(10, d.config.umbralGasPorcentaje)
    }

    @Test fun rechazaConfigInvalida() {
        listOf<Any>(
            "mal",
            mapOf("alarmActive" to "si"),
            mapOf("gasThresholdPercent" to 99),
            mapOf("gasThresholdPercent" to 25.5)
        ).forEach { config ->
            assertThrows(IllegalArgumentException::class.java) { parseDinamico(dinamico() + ("config" to config)) }
        }
    }

    @Test fun dispositivoQuePuedeEstarSoloConConnected() {
        // Un Arduino que acaba de encenderse puede escribir solo connected: sin lectura todavía.
        val d = combinarDispositivo(estatico, parseDinamico(mapOf("connected" to true)))
        assertEquals(ConnectionStatus.CONNECTED, d.connection)
        assertNull(d.reading)
    }
}
