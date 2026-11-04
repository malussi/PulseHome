package com.example.pulsehome

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

// Pantalla de arranque: si Firebase recuerda una sesión iniciada y la cuenta sigue vigente va
// directo a Inicio; si no, al Login. La comprobación espera como máximo 4 segundos.
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val vigente = app.cuenta.sesionIniciada && app.cuenta.sesionSigueVigente()
            if (app.cuenta.sesionIniciada && !vigente) {
                // La cuenta ya no existe o fue deshabilitada: se limpia todo lo guardado en el celular.
                app.cerrarSesion()
            }
            val destino = if (vigente) pantallaInicioActivity::class.java else LoginActivity::class.java
            startActivity(Intent(this@MainActivity, destino))
            finish()
        }
    }
}
