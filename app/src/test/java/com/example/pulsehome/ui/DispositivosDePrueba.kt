package com.example.pulsehome.ui

import com.example.pulsehome.model.ConfigDispositivo
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.SensorReading

// Dispositivos armados a mano para las pruebas (no hay simulador en la app).
fun dispositivo(
    id: String = "arduino-sala",
    ubicacion: String = "Sala",
    lectura: SensorReading? = null,
    enLinea: Boolean = true,
    config: ConfigDispositivo = ConfigDispositivo()
) = Device(
    id = id,
    name = "Arduino $ubicacion",
    location = ubicacion,
    connection = if (enLinea) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED,
    reading = lectura,
    config = config
)
