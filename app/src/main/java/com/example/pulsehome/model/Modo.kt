package com.example.pulsehome.model

// Modo de datos de la app. En la EV2 las lecturas las genera el simulador del nodo sensor.
// En la EV3, cuando el ESP32 publique datos reales, este valor pasa a false y desaparecen
// las etiquetas "datos simulados" de las pantallas.
object Modo {
    const val DATOS_SIMULADOS = true
}
