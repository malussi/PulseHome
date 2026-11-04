package com.example.pulsehome.model

// Texto de diagnóstico del Activador: cuánto hace que este celular recibió o envió datos.
// Sirve para ver de un vistazo si la comunicación entre los dos celulares está viva.
fun textoActividad(rol: Rol, ultimaMs: Long, ahoraMs: Long): String {
    if (ultimaMs <= 0L) {
        return if (rol == Rol.NODO_SENSOR) "aún no se envían lecturas" else "aún no llegan datos del sensor"
    }
    val segundos = ((ahoraMs - ultimaMs) / 1000).coerceAtLeast(0)
    val hace = if (segundos < 120) "$segundos s" else "${segundos / 60} min"
    return if (rol == Rol.NODO_SENSOR) "última lectura enviada hace $hace" else "último dato recibido hace $hace"
}
