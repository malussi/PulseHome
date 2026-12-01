package com.example.pulsehome.model

// Órdenes que la app le manda a un dispositivo. Se escriben en la Realtime Database,
// en users/{uid}/commands/{deviceId}/{clave}, y el Arduino las lee y las ejecuta.
// Cuando termina, deja el resultado en users/{uid}/devices/{deviceId}/config (la app lo muestra).
enum class TipoComando(val clave: String) {
    ALARMA("alarm")
}

// Estados por los que pasa una orden enviada desde la pantalla Activador.
enum class EstadoComando(val etiqueta: String) {
    ENVIANDO("Enviando..."),
    CONFIRMADO("Confirmado"),
    SIN_RESPUESTA("Sin respuesta")
}

// Valores permitidos: la alarma se activa, se silencia o se prueba (suena 3 segundos sin cambiar su estado).
fun valorDeComandoValido(tipo: TipoComando, valor: String): Boolean = when (tipo) {
    TipoComando.ALARMA -> valor == "activate" || valor == "silence" || valor == "test"
}
