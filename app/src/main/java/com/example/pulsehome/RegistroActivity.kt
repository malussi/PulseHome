package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.model.PerfilUsuario
import com.example.pulsehome.model.errorDominio
import com.example.pulsehome.model.errorRegistro
import com.example.pulsehome.model.normalizarCorreo
import kotlinx.coroutines.launch

// Crear cuenta en Firebase Authentication. El nombre y el correo quedan además en su perfil de Cloud Firestore.
class RegistroActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_registro)

        val nombre = findViewById<EditText>(R.id.etNombre)
        val correo = findViewById<EditText>(R.id.etCorreo)
        val contrasena = findViewById<EditText>(R.id.etContrasena)
        val repetir = findViewById<EditText>(R.id.etRepetirContrasena)
        agregarMostrarContrasena(contrasena, repetir)
        val boton = findViewById<Button>(R.id.btnCrearCuenta)

        boton.setOnClickListener {
            mostrarError(R.id.tvError, null)
            // Primero el formato del formulario y después que el dominio del correo esté autorizado.
            val error = errorRegistro(
                nombre.text.toString(), correo.text.toString(),
                contrasena.text.toString(), repetir.text.toString()
            ) ?: errorDominio(correo.text.toString())
            if (error != null) {
                mostrarError(R.id.tvError, error)
                return@setOnClickListener
            }

            val perfil = PerfilUsuario(nombre.text.toString().trim(), normalizarCorreo(correo.text.toString()))

            boton.isEnabled = false
            boton.text = "Creando cuenta..."
            lifecycleScope.launch {
                when (val resultado = app.cuenta.registrar(perfil, contrasena.text.toString())) {
                    ResultadoOp.Ok -> {
                        ajustes.aplicarPerfil(perfil)
                        app.cuenta.marcarSesionLista()
                        contrasena.text.clear(); repetir.text.clear()
                        irAInicio()
                    }
                    is ResultadoOp.Error -> {
                        mostrarError(R.id.tvError, resultado.mensaje)
                        boton.isEnabled = true
                        boton.text = "Crear cuenta"
                    }
                }
            }
        }
        findViewById<View>(R.id.tvVerAviso).setOnClickListener {
            startActivity(android.content.Intent(this, AvisoPrivacidadActivity::class.java))
        }
        findViewById<View>(R.id.tvIrLogin).setOnClickListener { finish() }
    }
}
