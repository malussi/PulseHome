package com.example.pulsehome

import android.os.Bundle

// Aviso y privacidad: qué datos guarda la app, dónde y cómo se eliminan. Es solo texto.
class AvisoPrivacidadActivity : androidx.appcompat.app.AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_aviso_privacidad)
    }
}
