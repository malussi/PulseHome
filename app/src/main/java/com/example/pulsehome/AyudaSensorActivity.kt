package com.example.pulsehome

import android.os.Bundle

// Guía del sensor: primeros pasos, qué significan las luces, la alarma sonora y qué revisar si algo falla.
// Es solo texto. Se abre desde Perfil y desde la guía de primer uso.
class AyudaSensorActivity : androidx.appcompat.app.AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_ayuda_sensor)
    }
}
