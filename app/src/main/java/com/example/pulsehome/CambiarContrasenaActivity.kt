package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.model.errorCambioContrasena
import kotlinx.coroutines.launch

// Cambiar la contraseña: Firebase vuelve a verificar la contraseña actual antes de aceptar la
// nueva. Ninguna contraseña se guarda en el celular.
class CambiarContrasenaActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_cambiar_contrasena)

        val actual = findViewById<EditText>(R.id.etActual)
        val nueva = findViewById<EditText>(R.id.etNueva)
        val repetir = findViewById<EditText>(R.id.etRepetir)
        agregarMostrarContrasena(actual, nueva, repetir)

        findViewById<View>(R.id.btnGuardar).setOnClickListener {
            val error = errorCambioContrasena(
                actual.text.toString(), nueva.text.toString(), repetir.text.toString()
            )
            if (error != null) {
                mostrarMensaje(R.id.tvMensaje, error, esError = true)
                return@setOnClickListener
            }
            it.isEnabled = false
            lifecycleScope.launch {
                when (val r = app.cuenta.cambiarContrasena(actual.text.toString(), nueva.text.toString())) {
                    ResultadoOp.Ok -> {
                        // Se borran los campos para no dejar contraseñas en pantalla.
                        actual.text.clear(); nueva.text.clear(); repetir.text.clear()
                        mostrarMensaje(R.id.tvMensaje, "Contraseña actualizada", esError = false)
                    }
                    is ResultadoOp.Error -> mostrarMensaje(R.id.tvMensaje, r.mensaje, esError = true)
                }
                it.isEnabled = true
            }
        }
    }
}
