package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitesTest {

    private val centroVerano = recomendados(Zona.CENTRO, Estacion.VERANO)

    // ---------- Estaciones ----------

    @Test
    fun cadaMesTieneSuEstacion() {
        assertEquals(Estacion.VERANO, Estacion.deMes(12))
        assertEquals(Estacion.VERANO, Estacion.deMes(1))
        assertEquals(Estacion.VERANO, Estacion.deMes(2))
        assertEquals(Estacion.OTONO, Estacion.deMes(3))
        assertEquals(Estacion.OTONO, Estacion.deMes(5))
        assertEquals(Estacion.INVIERNO, Estacion.deMes(6))
        assertEquals(Estacion.INVIERNO, Estacion.deMes(8))
        assertEquals(Estacion.PRIMAVERA, Estacion.deMes(9))
        assertEquals(Estacion.PRIMAVERA, Estacion.deMes(11))
    }

    @Test
    fun laZonaSeLeePorSuClave() {
        assertEquals(Zona.AUSTRAL, Zona.deClave("austral"))
        assertEquals(null, Zona.deClave("luna"))
        assertEquals(null, Zona.deClave(null))
    }

    // ---------- Tabla recomendada ----------

    @Test
    fun tablaRecomendadaCoincideConElInforme() {
        val c = recomendados(Zona.CENTRO, Estacion.VERANO)
        assertEquals(18.0, c.tempAvisoMin, 0.0)
        assertEquals(28.0, c.tempAvisoMax, 0.0)
        assertEquals(16.0, c.tempAlertaMin, 0.0)
        assertEquals(32.0, c.tempAlertaMax, 0.0)
        assertEquals(60.0, c.humAvisoMax, 0.0)
        assertEquals(65.0, c.humAlertaMax, 0.0)
        assertEquals(10, c.gasAlertaPorcentaje)

        val inviernoCentro = recomendados(Zona.CENTRO, Estacion.INVIERNO)
        assertEquals(25.0, inviernoCentro.tempAvisoMax, 0.0)
        assertEquals(28.0, inviernoCentro.tempAlertaMax, 0.0)
        assertEquals(70.0, inviernoCentro.humAlertaMax, 0.0)

        val norte = recomendados(Zona.NORTE, Estacion.PRIMAVERA)
        assertEquals(27.0, norte.tempAvisoMax, 0.0)
        assertEquals(65.0, norte.humAvisoMax, 0.0)

        val austral = recomendados(Zona.AUSTRAL, Estacion.VERANO)
        assertEquals(25.0, austral.tempAvisoMax, 0.0)
        assertEquals(28.0, austral.tempAlertaMax, 0.0)
    }

    @Test
    fun todasLasRecomendacionesSonValidasYSinAdvertencias() {
        for (zona in Zona.entries) for (estacion in Estacion.entries) {
            val r = validarLimites(recomendados(zona, estacion))
            assertTrue("$zona $estacion: ${r.errores}", r.valido)
            assertTrue("$zona $estacion: ${r.advertencias}", r.advertencias.isEmpty())
        }
    }

    @Test
    fun elPisoDeFrioEsIgualEnTodoElPais() {
        for (zona in Zona.entries) for (estacion in Estacion.entries) {
            val l = recomendados(zona, estacion)
            assertEquals(18.0, l.tempAvisoMin, 0.0)
            assertEquals(16.0, l.tempAlertaMin, 0.0)
        }
    }

    // ---------- Niveles ----------

    @Test
    fun temperaturaTieneAvisoYAlerta() {
        assertEquals(NivelAlerta.NORMAL, centroVerano.nivelTemperatura(24.0))
        assertEquals(NivelAlerta.NORMAL, centroVerano.nivelTemperatura(28.0))
        assertEquals(NivelAlerta.AVISO, centroVerano.nivelTemperatura(29.0))
        assertEquals(NivelAlerta.AVISO, centroVerano.nivelTemperatura(17.0))
        assertEquals(NivelAlerta.ALERTA, centroVerano.nivelTemperatura(32.5))
        assertEquals(NivelAlerta.ALERTA, centroVerano.nivelTemperatura(15.0))
    }

    @Test
    fun humedadTieneAvisoYAlerta() {
        assertEquals(NivelAlerta.NORMAL, centroVerano.nivelHumedad(50.0))
        assertEquals(NivelAlerta.AVISO, centroVerano.nivelHumedad(62.0))
        assertEquals(NivelAlerta.ALERTA, centroVerano.nivelHumedad(66.0))
        assertEquals(NivelAlerta.AVISO, centroVerano.nivelHumedad(28.0))
        assertEquals(NivelAlerta.ALERTA, centroVerano.nivelHumedad(20.0))
    }

    @Test
    fun gasNoTieneAvisoIntermedio() {
        assertEquals(NivelAlerta.NORMAL, centroVerano.nivelGas(9.0))
        assertEquals(NivelAlerta.ALERTA, centroVerano.nivelGas(10.0))
        assertEquals(NivelAlerta.ALERTA, centroVerano.nivelGas(60.0))
    }

    @Test
    fun elAvisoNoCuentaComoAlertaPeroSiSeVeEnElEstado() {
        val d = com.example.pulsehome.ui.dispositivo(
            lectura = SensorReading(29.0, 50.0, 2.0, 1L),
            config = ConfigDispositivo(limites = centroVerano)
        )
        assertFalse(d.hasCurrentAlert)
        assertTrue(d.hasCurrentWarning)
        assertEquals(SensorStatus.WARNING, d.statusOf(SensorVariable.TEMPERATURE))
        assertEquals(SensorStatus.NORMAL, d.statusOf(SensorVariable.HUMIDITY))
        // una alerta pasa por encima del aviso
        val alerta = com.example.pulsehome.ui.dispositivo(
            lectura = SensorReading(33.0, 50.0, 2.0, 1L),
            config = ConfigDispositivo(limites = centroVerano)
        )
        assertTrue(alerta.hasCurrentAlert)
        assertFalse(alerta.hasCurrentWarning)
    }

    // ---------- Validación ----------

    private fun conTemp(min: Double = 18.0, max: Double = 28.0, aMin: Double = 16.0, aMax: Double = 32.0) =
        centroVerano.copy(tempAvisoMin = min, tempAvisoMax = max, tempAlertaMin = aMin, tempAlertaMax = aMax)

    @Test
    fun loImposibleSeBloquea() {
        assertFalse(validarLimites(conTemp(min = 30.0, max = 20.0)).valido) // mínimo mayor que máximo
        assertFalse(validarLimites(conTemp(aMin = 19.0)).valido) // alerta de frío mayor que el aviso
        assertFalse(validarLimites(conTemp(aMax = 26.0)).valido) // alerta de calor menor que el aviso
        assertFalse(validarLimites(conTemp(min = 5.0, aMin = 4.0)).valido) // temperatura fuera de 10 a 40
        assertFalse(validarLimites(conTemp(max = 45.0, aMax = 46.0)).valido)
        assertFalse(validarLimites(centroVerano.copy(humAlertaMax = 120.0)).valido)
        assertFalse(validarLimites(centroVerano.copy(humAvisoMin = 10.0, humAlertaMin = 5.0)).valido)
        assertFalse(validarLimites(centroVerano.copy(gasAlertaPorcentaje = 5)).valido)
        assertFalse(validarLimites(centroVerano.copy(gasAlertaPorcentaje = 41)).valido)
        assertFalse(validarLimites(conTemp(min = Double.NaN)).valido)
    }

    @Test
    fun loRaroSoloAdvierte() {
        val calor = validarLimites(conTemp(max = 31.0, aMax = 36.0))
        assertTrue(calor.valido)
        assertTrue(calor.advertencias.isNotEmpty())

        val frio = validarLimites(conTemp(min = 15.0, aMin = 12.0))
        assertTrue(frio.valido)
        assertTrue(frio.advertencias.size >= 2)

        val humedad = validarLimites(centroVerano.copy(humAvisoMax = 72.0, humAlertaMax = 78.0))
        assertTrue(humedad.valido)
        assertEquals(2, humedad.advertencias.size)

        val gas = validarLimites(centroVerano.copy(gasAlertaPorcentaje = 30))
        assertTrue(gas.valido)
        assertTrue(gas.advertencias.single().contains("detectores certificados"))
    }

    @Test
    fun gasEntre10Y25EsLoRecomendado() {
        for (g in listOf(10, 15, 20, 25)) {
            assertTrue(validarLimites(centroVerano.copy(gasAlertaPorcentaje = g)).advertencias.isEmpty())
        }
    }

    // ---------- Textos ----------

    @Test
    fun losNumerosSeEscribenSinCerosInutiles() {
        assertEquals("18", formatoNumero(18.0))
        assertEquals("18.5", formatoNumero(18.5))
        assertTrue(resumenDeLimites(centroVerano).contains("Temperatura 18 a 28 °C"))
        assertNotEquals(resumenDeLimites(centroVerano), resumenDeLimites(recomendados(Zona.CENTRO, Estacion.INVIERNO)))
    }
}

class PlausibilidadTest {

    private fun lectura(t: Double, h: Double, g: Double, ms: Long) = SensorReading(t, h, g, ms)

    @Test
    fun unaTemperaturaNoSubeCincoGradosEnTresSegundos() {
        val saltos = saltosBruscos(lectura(24.0, 50.0, 2.0, 1_000L), lectura(31.0, 50.0, 2.0, 4_000L))
        assertEquals(listOf(SensorVariable.TEMPERATURE), saltos.map { it.variable })
    }

    @Test
    fun unCambioLentoNoEsBrusco() {
        // 7 grados en 5 minutos es posible
        assertTrue(saltosBruscos(lectura(24.0, 50.0, 2.0, 0L), lectura(31.0, 50.0, 2.0, 300_000L)).isEmpty())
        // 2 grados en 3 segundos tampoco
        assertTrue(saltosBruscos(lectura(24.0, 50.0, 2.0, 0L), lectura(26.0, 50.0, 2.0, 3_000L)).isEmpty())
    }

    @Test
    fun laHumedadNoCambiaVeintePuntosEnPocosSegundos() {
        val saltos = saltosBruscos(lectura(24.0, 40.0, 2.0, 0L), lectura(24.0, 75.0, 2.0, 5_000L))
        assertEquals(listOf(SensorVariable.HUMIDITY), saltos.map { it.variable })
    }

    @Test
    fun soloSeCuentanLasSubidasDeGas() {
        assertEquals(
            listOf(SensorVariable.GAS),
            saltosBruscos(lectura(24.0, 50.0, 2.0, 0L), lectura(24.0, 50.0, 40.0, 2_000L)).map { it.variable }
        )
        // una bajada brusca de gas es buena noticia, no una alerta
        assertTrue(saltosBruscos(lectura(24.0, 50.0, 40.0, 0L), lectura(24.0, 50.0, 2.0, 2_000L)).isEmpty())
    }

    @Test
    fun sinLecturaAnteriorOConRelojAtrasadoNoHaySalto() {
        assertTrue(saltosBruscos(null, lectura(50.0, 50.0, 2.0, 0L)).isEmpty())
        assertTrue(saltosBruscos(lectura(24.0, 50.0, 2.0, 5_000L), lectura(50.0, 50.0, 2.0, 1_000L)).isEmpty())
        assertTrue(saltosBruscos(lectura(24.0, 50.0, 2.0, 5_000L), lectura(50.0, 50.0, 2.0, 5_000L)).isEmpty())
    }

    @Test
    fun unSaltoDeTemperaturaSeReportaComoFallaDelSensorYNoComoAlertaDeRango() {
        val eventos = newAlerts(lectura(24.0, 50.0, 2.0, 0L), lectura(45.0, 50.0, 2.0, 3_000L))
        assertEquals(1, eventos.size)
        assertEquals(TipoAlerta.CAMBIO_BRUSCO, eventos.single().tipo)
        assertTrue(eventos.single().title.contains("revisa el sensor"))
    }

    @Test
    fun unSaltoDeGasEsUnaAlertaRealDeSeguridad() {
        val eventos = newAlerts(lectura(24.0, 50.0, 2.0, 0L), lectura(24.0, 50.0, 45.0, 3_000L))
        assertEquals(1, eventos.size)
        assertEquals(TipoAlerta.CAMBIO_BRUSCO, eventos.single().tipo)
        assertEquals("Aumento brusco de gas", eventos.single().title)
    }

    @Test
    fun conLecturasEspaciadasSeUsaLaAlertaDeRangoNormal() {
        val eventos = newAlerts(lectura(24.0, 50.0, 2.0, 0L), lectura(33.0, 50.0, 2.0, 60_000L))
        assertEquals(TipoAlerta.FUERA_DE_RANGO, eventos.single().tipo)
        assertEquals("Temperatura alta", eventos.single().title)
    }

    // ---------- Punto de rocío ----------

    @Test
    fun puntoDeRocioConocido() {
        // A 20 °C y 50 % de humedad el punto de rocío es cerca de 9,3 °C
        assertEquals(9.3, puntoDeRocio(20.0, 50.0), 0.3)
        // Con 100 % de humedad el punto de rocío es la temperatura del aire
        assertEquals(20.0, puntoDeRocio(20.0, 100.0), 0.1)
    }

    @Test
    fun elRiesgoDeCondensacionSubeConLaHumedad() {
        assertEquals(RiesgoCondensacion.BAJO, riesgoDeCondensacion(22.0, 45.0))
        assertEquals(RiesgoCondensacion.MEDIO, riesgoDeCondensacion(20.0, 75.0))
        assertEquals(RiesgoCondensacion.ALTO, riesgoDeCondensacion(18.0, 90.0))
    }
}

class SeguimientoRecuperacionTest {
    @Test
    fun avisaCuandoUnaVariableVuelveALaNormalidadDespuesDeHaberAvisado() {
        val seguimiento = SeguimientoAlertas(tiempos = { mapOf(SensorVariable.GAS to 0L) })
        val limites = LimitesAlerta.POR_DEFECTO
        seguimiento.actualizar(SensorReading(24.0, 50.0, 40.0, 1_000L), limites) // gas alto: avisa al instante
        assertTrue(seguimiento.recuperadas.isEmpty())
        seguimiento.actualizar(SensorReading(24.0, 50.0, 2.0, 61_000L), limites) // vuelve a la normalidad
        assertEquals(listOf(SensorVariable.GAS), seguimiento.recuperadas)
        seguimiento.actualizar(SensorReading(24.0, 50.0, 2.0, 121_000L), limites)
        assertTrue(seguimiento.recuperadas.isEmpty())
    }

    @Test
    fun noAvisaLaNormalidadSiNuncaSeAviso() {
        val seguimiento = SeguimientoAlertas(tiempos = { mapOf(SensorVariable.GAS to 600_000L) })
        seguimiento.actualizar(SensorReading(24.0, 50.0, 40.0, 1_000L))
        seguimiento.actualizar(SensorReading(24.0, 50.0, 2.0, 5_000L))
        assertTrue(seguimiento.recuperadas.isEmpty())
    }
}
