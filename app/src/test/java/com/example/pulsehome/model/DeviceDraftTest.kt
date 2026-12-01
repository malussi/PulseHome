package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

// Pruebas de la validación de ID, nombre y ubicación de un dispositivo nuevo.
class DeviceDraftTest {

    @Test fun recortaLosEspaciosYConservaLasTildes() {
        val borrador = DeviceDraft.create(" arduino-jardin ", "  Sensor jardín  ", " Patio sur ")
        assertEquals("arduino-jardin", borrador.id)
        assertEquals("Sensor jardín", borrador.name)
        assertEquals("Patio sur", borrador.location)
    }

    @Test fun rechazaCamposVaciosOMuyLargos() {
        listOf(
            Triple("arduino-1", " ", "Sala"), Triple("arduino-1", "Sensor", "\t"),
            Triple("arduino-1", "a".repeat(61), "Sala"), Triple("arduino-1", "Sensor", "a".repeat(121))
        ).forEach { (id, nombre, ubicacion) ->
            assertThrows(IllegalArgumentException::class.java) { DeviceDraft.create(id, nombre, ubicacion) }
        }
    }

    @Test fun aceptaLosLargosMaximosExactos() {
        val borrador = DeviceDraft.create("a".repeat(40), "a".repeat(60), "b".repeat(120))
        assertEquals(40, borrador.id.length)
        assertEquals(60, borrador.name.length)
        assertEquals(120, borrador.location.length)
    }

    @Test fun elIdSoloAceptaLetrasNumerosGuionYGuionBajo() {
        assertTrue(DeviceDraft.esIdValido("arduino_cocina-01"))
        listOf("ab", "con espacio", "con/barra", "punto.id", "ñandú", "a".repeat(41), "", "id\$1", "id#1", "id[1]")
            .forEach { assertFalse(it, DeviceDraft.esIdValido(it)) }
        assertThrows(IllegalArgumentException::class.java) { DeviceDraft.create("con/barra", "Sensor", "Sala") }
    }

    @Test fun rechazaSaltosDeLinea() {
        assertThrows(IllegalArgumentException::class.java) { DeviceDraft.create("arduino-1", "Sensor\nuno", "Sala") }
        assertThrows(IllegalArgumentException::class.java) { DeviceDraft.create("arduino-1", "Sensor", "Sala\nsur") }
    }
}
