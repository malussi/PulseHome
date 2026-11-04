package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.model.errorCorreo
import com.example.pulsehome.model.normalizarCorreo
import kotlinx.coroutines.launch

// Pedir a Firebase que envíe el correo para crear una contraseña nueva. El mensaje es el mismo
// exista o no la cuenta, para no revelar qué correos están registrados.
class RecuperarContrasenaActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_recuperar_contrasena)

        val correo = findViewById<EditText>(R.id.etCorreo)
        findViewById<View>(R.id.btnEnviar).setOnClickListener {
            val error = errorCorreo(correo.text.toString())
            if (error != null) {
                mostrarMensaje(R.id.tvMensaje, error, esError = true)
                return@setOnClickListener
            }
            it.isEnabled = false
            lifecycleScope.launch {
                when (val r = app.cuenta.recuperar(normalizarCorreo(correo.text.toString()))) {
                    ResultadoOp.Ok -> mostrarMensaje(
                        R.id.tvMensaje,
                        "Si el correo está registrado, recibirás un enlace para crear una contraseña nueva.",
                        esError = false
                    )
                    is ResultadoOp.Error -> mostrarMensaje(R.id.tvMensaje, r.mensaje, esError = true)
                }
                it.isEnabled = true
            }
        }
        findViewById<View>(R.id.tvVolverLogin).setOnClickListener { finish() }
    }
}
