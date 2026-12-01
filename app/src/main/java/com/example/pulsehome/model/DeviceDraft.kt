package com.example.pulsehome.model

// Datos estáticos de un dispositivo nuevo (id, nombre y ubicación), ya validados.
// El constructor es privado: la única forma de crear un borrador es DeviceDraft.create,
// así la validación vive en un solo lugar (formulario y repositorio la comparten).
// El id es el que usa el Arduino para escribir en la Realtime Database (users/{uid}/devices/{id}).
class DeviceDraft private constructor(val id: String, val name: String, val location: String) {

    companion object {
        const val MAX_NAME_LENGTH = 60
        const val MAX_LOCATION_LENGTH = 120
        private val ID_VALIDO = Regex("^[A-Za-z0-9_-]{3,40}$")

        fun esIdValido(id: String): Boolean = ID_VALIDO.matches(id)

        fun create(id: String, name: String, location: String): DeviceDraft {
            val idLimpio = id.trim()
            val nombreLimpio = name.trim()
            val ubicacionLimpia = location.trim()
            require(esIdValido(idLimpio)) {
                "El ID usa de 3 a 40 letras, números, guion o guion bajo, sin espacios."
            }
            require(nombreLimpio.isNotBlank()) { "Escribe el nombre del dispositivo." }
            require(ubicacionLimpia.isNotBlank()) { "Escribe la ubicación del dispositivo." }
            require(nombreLimpio.length <= MAX_NAME_LENGTH) {
                "El nombre admite hasta 60 caracteres."
            }
            require(ubicacionLimpia.length <= MAX_LOCATION_LENGTH) {
                "La ubicación admite hasta 120 caracteres."
            }
            require(nombreLimpio.none { it.isISOControl() } && ubicacionLimpia.none { it.isISOControl() }) {
                "Usa una sola línea para el nombre y la ubicación."
            }
            return DeviceDraft(idLimpio, nombreLimpio, ubicacionLimpia)
        }
    }
}
