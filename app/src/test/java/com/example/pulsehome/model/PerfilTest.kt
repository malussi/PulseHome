package com.example.pulsehome.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfilTest {

    @Test fun perfilDaLaVuelta() {
        val p = PerfilUsuario("Nico Mellado", "n@correo.cl", Rol.NODO_SENSOR, "PH-7K3Q")
        assertEquals(p, perfilDesdeMapa(perfilAMapa(p)))
        val sinHogar = PerfilUsuario("Nico Mellado", "n@correo.cl")
        assertEquals(sinHogar, perfilDesdeMapa(perfilAMapa(sinHogar)))
        assertFalse(sinHogar.hogarConfigurado)
        assertTrue(p.hogarConfigurado)
    }

    @Test fun documentoInvalidoSeDescarta() {
        assertNull(perfilDesdeMapa(null))
        assertNull(perfilDesdeMapa(mapOf("nombre" to "<script>", "correo" to "n@correo.cl")))
        assertNull(perfilDesdeMapa(mapOf("correo" to "n@correo.cl")))
        assertNull(perfilDesdeMapa(mapOf("nombre" to 123)))
    }

    @Test fun camposMalosSeIgnoranSinRomperElPerfil() {
        val p = perfilDesdeMapa(
            mapOf("nombre" to "Nico Mellado", "correo" to "malo", "rol" to "jefe", "codigoHogar" to "a/b#c"),
            correoRespaldo = "respaldo@correo.cl"
        )
        assertEquals(PerfilUsuario("Nico Mellado", "respaldo@correo.cl", null, null), p)
        assertFalse(p!!.hogarConfigurado)
    }

    @Test fun mensajesDeErrorNoRevelanQueCorreosExisten() {
        val a = mensajeDeErrorAuth("ERROR_USER_NOT_FOUND")
        val b = mensajeDeErrorAuth("ERROR_WRONG_PASSWORD")
        val c = mensajeDeErrorAuth("ERROR_INVALID_CREDENTIAL")
        assertEquals(a, b)
        assertEquals(b, c)
        assertEquals("Ya existe una cuenta con ese correo", mensajeDeErrorAuth("ERROR_EMAIL_ALREADY_IN_USE"))
        assertTrue(mensajeDeErrorAuth("ERROR_NETWORK_REQUEST_FAILED").contains("conexión"))
        assertTrue(mensajeDeErrorAuth(null).isNotBlank())
        assertTrue(mensajeDeErrorAuth("ERROR_RARO").isNotBlank())
    }

    @Test fun limiteDeIntentos() {
        val l = LimiteIntentos(maxIntentos = 3, bloqueoMs = 30_000)
        assertEquals(0, l.segundosRestantes(1_000))
        l.registrarFallo(1_000); l.registrarFallo(2_000)
        assertEquals(0, l.segundosRestantes(2_500))
        l.registrarFallo(3_000) // tercer fallo: se bloquea
        assertEquals(30, l.segundosRestantes(3_000))
        assertEquals(10, l.segundosRestantes(23_000))
        assertEquals(0, l.segundosRestantes(33_000))
    }

    @Test fun unExitoReiniciaLosFallos() {
        val l = LimiteIntentos(maxIntentos = 3, bloqueoMs = 30_000)
        l.registrarFallo(1); l.registrarFallo(2)
        l.registrarExito()
        l.registrarFallo(3); l.registrarFallo(4)
        assertEquals(0, l.segundosRestantes(5)) // sigue sin bloquear: el éxito reinició la cuenta
    }

    @Test fun codigoOpcionalYCorreoNormalizado() {
        assertEquals(null, errorCodigoOpcional(""))
        assertEquals(null, errorCodigoOpcional("  "))
        assertEquals(null, errorCodigoOpcional("ph-ab12cd"))
        assertTrue(errorCodigoOpcional("a/b") != null)
        assertTrue(errorCodigoOpcional("corto") != null)
        assertEquals("nico@usach.cl", normalizarCorreo("  Nico@Usach.CL "))
        assertTrue(esErrorDeCredencial("ERROR_INVALID_LOGIN_CREDENTIALS"))
        assertFalse(esErrorDeCredencial("ERROR_NETWORK_REQUEST_FAILED"))
        assertEquals("Correo o contraseña incorrectos", mensajeDeErrorAuth("ERROR_INVALID_LOGIN_CREDENTIALS"))
    }
}
