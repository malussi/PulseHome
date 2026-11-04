package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticoTest {
    @Test fun sinActividadTodavia() {
        assertEquals("aún no llegan datos del sensor", textoActividad(Rol.MONITOR, 0, 5_000))
        assertEquals("aún no se envían lecturas", textoActividad(Rol.NODO_SENSOR, 0, 5_000))
    }

    @Test fun segundosYMinutos() {
        assertEquals("último dato recibido hace 3 s", textoActividad(Rol.MONITOR, 10_000, 13_400))
        assertEquals("última lectura enviada hace 0 s", textoActividad(Rol.NODO_SENSOR, 10_000, 10_500))
        assertEquals("último dato recibido hace 4 min", textoActividad(Rol.MONITOR, 0 + 1, 241_000))
    }

    @Test fun relojAtrasadoNoDaNumerosNegativos() {
        assertEquals("último dato recibido hace 0 s", textoActividad(Rol.MONITOR, 20_000, 10_000))
    }
}
