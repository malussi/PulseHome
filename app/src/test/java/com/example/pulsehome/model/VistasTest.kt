package com.example.pulsehome.model

import com.example.pulsehome.ui.viewModel.withDevices
import java.util.TimeZone
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VistasTest {

    // ---------- Cuenta ----------
    @Test fun nombres() {
        assertTrue(esNombreValido("Nicolás Mellado"))
        assertTrue(esNombreValido("  Ana  "))
        assertTrue(esNombreValido("María-José O'Higgins"))
        assertFalse(esNombreValido("Al"))
        assertFalse(esNombreValido("A.."))
        assertFalse(esNombreValido("Nico123"))
        assertFalse(esNombreValido("<script>"))
        assertFalse(esNombreValido("A".repeat(61)))
    }

    @Test fun correos() {
        assertTrue(esCorreoValido("nicolas.mellado.c@usach.cl"))
        assertTrue(esCorreoValido(" a+b@correo.com "))
        assertFalse(esCorreoValido("sinarroba.cl"))
        assertFalse(esCorreoValido("a@b"))
        assertFalse(esCorreoValido("a b@correo.cl"))
        assertFalse(esCorreoValido("a@correo..cl@x.cl"))
        assertFalse(esCorreoValido("a@b..cl"))
        assertFalse(esCorreoValido("a@-b.cl"))
        assertFalse(esCorreoValido(".a@b.cl"))
        assertFalse(esCorreoValido("a..b@b.cl"))
        assertFalse(esCorreoValido("a.@b.cl"))
        assertTrue(esCorreoValido("a.b-c@sub.correo.cl"))
        assertFalse(esCorreoValido(""))
    }

    @Test fun contrasenas() {
        assertNull(errorContrasena("Clave1234"))
        assertNotNull(errorContrasena("corta1"))
        assertNotNull(errorContrasena("soloLetrasAqui"))
        assertNotNull(errorContrasena("1234567890"))
        assertNotNull(errorContrasena("a1".repeat(40)))
    }

    @Test fun registro() {
        assertNull(errorRegistro("Nico Mellado", "n@correo.cl", "Clave1234", "Clave1234"))
        assertEquals("Las contraseñas no coinciden",
            errorRegistro("Nico Mellado", "n@correo.cl", "Clave1234", "Clave12345"))
        assertNotNull(errorRegistro("N", "n@correo.cl", "Clave1234", "Clave1234"))
        assertNotNull(errorRegistro("Nico Mellado", "malo", "Clave1234", "Clave1234"))
    }

    @Test fun cambioDeContrasena() {
        assertNull(errorCambioContrasena("Vieja1234", "Nueva1234", "Nueva1234"))
        assertNotNull(errorCambioContrasena("", "Nueva1234", "Nueva1234"))
        assertNotNull(errorCambioContrasena("Vieja1234", "Vieja1234", "Vieja1234"))
        assertNotNull(errorCambioContrasena("Vieja1234", "Nueva1234", "Otra12345"))
        assertNotNull(errorCambioContrasena("Vieja1234", "corta", "corta"))
    }

    @Test fun inicialesDelAvatar() {
        assertEquals("JL", iniciales("Jorge López Araya"))
        assertEquals("NM", iniciales("  nicolás   mellado "))
        assertEquals("A", iniciales("Ana"))
        assertEquals("?", iniciales(""))
        assertEquals("?", iniciales("123"))
    }

    // ---------- Dispositivos ----------
    private fun disp(n: String, u: String = "Cocina") =
        DispositivoPropio(generarIdDispositivo(Random(n.hashCode())), TipoDispositivo.SENSOR, n, u)

    @Test fun dispositivosDanLaVuelta() {
        val lista = listOf(disp("Sensor cocina"), disp("Sensor sala", "Pieza"))
        assertEquals(lista, decodificarDispositivos(codificarDispositivos(lista)))
        assertEquals(emptyList<DispositivoPropio>(), decodificarDispositivos(""))
        assertEquals(emptyList<DispositivoPropio>(), decodificarDispositivos(null))
    }

    @Test fun decodificarIgnoraLineasMalas() {
        val buena = disp("Sensor cocina")
        val texto = codificarDispositivos(listOf(buena)) + "\nbasura\nd-XXXXXX|sensor|a|b\nd-abcdef|raro|Nombre|Lugar"
        assertEquals(listOf(buena), decodificarDispositivos(texto))
    }

    @Test fun validacionDeNuevoDispositivo() {
        assertNull(errorNuevoDispositivo("Sensor cocina", "Cocina", emptyList()))
        assertNotNull(errorNuevoDispositivo("a|b", "Cocina", emptyList()))
        assertNotNull(errorNuevoDispositivo("Sensor", "", emptyList()))
        assertNotNull(errorNuevoDispositivo("<b>", "Cocina", emptyList()))
        assertNotNull(errorNuevoDispositivo("sensor COCINA", "Cocina", listOf(disp("Sensor cocina"))))
        val llena = (1..MAX_DISPOSITIVOS_PROPIOS).map { disp("Sensor $it") }
        assertNotNull(errorNuevoDispositivo("Otro", "Cocina", llena))
    }

    @Test fun idsGeneradosSonValidos() {
        repeat(100) { assertTrue(Regex("^d-[a-z0-9]{6}$").matches(generarIdDispositivo(Random(it)))) }
    }

    // ---------- Alertas ----------
    private fun alerta(v: SensorVariable, ts: Long, t: String = "x") = AlertEvent(v, 1.0, ts, t)
    private val dia = 86_400_000L

    @Test fun filtroPorPreferenciasYVariable() {
        val a = listOf(
            alerta(SensorVariable.TEMPERATURE, 1), alerta(SensorVariable.GAS, 2), alerta(SensorVariable.HUMIDITY, 3)
        )
        assertEquals(3, filtrarAlertas(a, PrefsNotificacion()).size)
        assertEquals(2, filtrarAlertas(a, PrefsNotificacion(gas = false)).size)
        assertEquals(1, filtrarAlertas(a, PrefsNotificacion(), SensorVariable.GAS).size)
        assertEquals(0, filtrarAlertas(a, PrefsNotificacion(gas = false), SensorVariable.GAS).size)
    }

    @Test fun resumenSemanal() {
        val ahora = 100 * dia
        val a = listOf(
            alerta(SensorVariable.GAS, ahora - 1 * dia),
            alerta(SensorVariable.GAS, ahora - 2 * dia),
            alerta(SensorVariable.TEMPERATURE, ahora - 6 * dia),
            alerta(SensorVariable.HUMIDITY, ahora - 8 * dia),   // fuera de la semana
            alerta(SensorVariable.HUMIDITY, ahora + 1 * dia)    // futura: se ignora
        )
        val r = resumenDeAlertas(a, ahora)
        assertEquals(3, r.total)
        assertEquals(2, r.porVariable[SensorVariable.GAS])
        assertEquals(1, r.porVariable[SensorVariable.TEMPERATURE])
        assertEquals(0, r.porVariable[SensorVariable.HUMIDITY])
        assertEquals(ahora - 1 * dia, r.ultima?.measuredAtMillis)
        assertNull(resumenDeAlertas(emptyList(), ahora).ultima)
    }

    @Test fun etiquetasDeDia() {
        val utc = TimeZone.getTimeZone("UTC")
        val ahora = 100 * dia + 15 * 3_600_000L // 15:00
        assertEquals("Hoy", etiquetaDia(ahora - 5 * 3_600_000L, ahora, utc))
        assertEquals("Ayer", etiquetaDia(ahora - 20 * 3_600_000L, ahora, utc))
        assertEquals("Ayer", etiquetaDia(ahora - dia, ahora, utc))
        assertEquals("08/04/1970", etiquetaDia(ahora - 3 * dia, ahora, utc))
        assertEquals("Hoy", etiquetaDia(ahora + 3_600_000L, ahora, utc))
    }

    @Test fun recomendaciones() {
        assertTrue(recomendacionDeAlerta(SensorVariable.GAS, "Gas alto").contains("Bomberos"))
        assertTrue(recomendacionDeAlerta(SensorVariable.TEMPERATURE, "Temperatura baja").contains("calefacción"))
        assertTrue(recomendacionDeAlerta(SensorVariable.TEMPERATURE, "Temperatura alta").contains("calor"))
        assertTrue(recomendacionDeAlerta(SensorVariable.HUMIDITY, "Humedad baja").isNotBlank())
        assertTrue(recomendacionDeAlerta(SensorVariable.TEMPERATURE, "Temperatura alta", 58.0).contains("Bomberos"))
        assertTrue(recomendacionDeAlerta(SensorVariable.TEMPERATURE, "Temperatura alta", 35.0).contains("calor"))
    }
}

class RestriccionesNuevasTest {
    @org.junit.Test
    fun escenarioAutomaticoEsValido() {
        org.junit.Assert.assertTrue(valorDeComandoValido(TipoComando.ESCENARIO, "auto"))
        org.junit.Assert.assertFalse(valorDeComandoValido(TipoComando.ESCENARIO, "cualquiera"))
    }

    @org.junit.Test
    fun codigosDebilesSeRechazan() {
        org.junit.Assert.assertTrue(esCodigoDebil("123456"))
        org.junit.Assert.assertTrue(esCodigoDebil("AAAAAA"))
        org.junit.Assert.assertFalse(esCodigoDebil("PH-K7M2QX"))
        org.junit.Assert.assertNotNull(errorCodigoOpcional("123456"))
        org.junit.Assert.assertNull(errorCodigoOpcional(""))
    }
}

class ResumenLecturasTest {
    @org.junit.Test
    fun calculaMinimoPromedioYMaximo() {
        val lecturas = listOf(20.0, 24.0, 28.0).mapIndexed { i, t -> SensorReading(t, 40.0, 5.0, 1_000L + i) }
        val r = com.example.pulsehome.ui.viewModel.resumenDeLecturas(SensorVariable.TEMPERATURE, lecturas)!!
        org.junit.Assert.assertEquals(3, r.cantidad)
        org.junit.Assert.assertEquals(20.0, r.minimo, 0.001)
        org.junit.Assert.assertEquals(24.0, r.promedio, 0.001)
        org.junit.Assert.assertEquals(28.0, r.maximo, 0.001)
        org.junit.Assert.assertNull(com.example.pulsehome.ui.viewModel.resumenDeLecturas(SensorVariable.GAS, emptyList()))
    }

    @org.junit.Test
    fun elEstadoConservaSoloLasUltimasLecturas() {
        var estado = com.example.pulsehome.ui.viewModel.DevicesUiState()
        for (i in 1..30) {
            val l = SensorReading(24.0, 45.0, 8.0, 1_000L * i)
            estado = estado.withDevices(com.example.pulsehome.data.dispositivosDelHogar(l, true, true))
        }
        org.junit.Assert.assertEquals(com.example.pulsehome.ui.viewModel.DevicesUiState.MAX_LECTURAS, estado.lecturas.size)
        org.junit.Assert.assertEquals(30_000L, estado.lecturas.last().measuredAtMillis)
    }
}
