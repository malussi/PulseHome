package com.example.pulsehome

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.pulsehome.data.ResultadoGoogle
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.data.pedirCredencialGoogle
import com.example.pulsehome.model.LimiteIntentos
import com.example.pulsehome.model.errorCorreo
import com.example.pulsehome.model.normalizarCorreo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Inicio de sesión con Firebase Authentication (correo y contraseña).
// Además de la validación de Firebase, la app bloquea el botón unos segundos tras varios
// intentos fallidos seguidos y muestra una cuenta regresiva.
class LoginActivity : AppCompatActivity() {

    // Cuenta regresiva del bloqueo (se cancela y se vuelve a crear cuando hace falta).
    private var cuentaRegresiva: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_login)

        val correo = findViewById<EditText>(R.id.etCorreo)
        val contrasena = findViewById<EditText>(R.id.etContrasena)
        agregarMostrarContrasena(contrasena)
        val boton = findViewById<Button>(R.id.btnIngresar)

        // Si el bloqueo sigue activo al volver a esta pantalla, se retoma la cuenta regresiva.
        if (limite.segundosRestantes(SystemClock.elapsedRealtime()) > 0) mostrarCuentaRegresiva()

        boton.setOnClickListener {
            val espera = limite.segundosRestantes(SystemClock.elapsedRealtime())
            if (espera > 0) {
                mostrarCuentaRegresiva()
                return@setOnClickListener
            }
            cuentaRegresiva?.cancel()
            mostrarError(R.id.tvError, null)
            val error = errorCorreo(correo.text.toString())
                ?: if (contrasena.text.isEmpty()) "Escribe tu contraseña" else null
            if (error != null) {
                mostrarError(R.id.tvError, error)
                return@setOnClickListener
            }

            boton.isEnabled = false
            boton.text = "Ingresando..."
            lifecycleScope.launch {
                val resultado = app.cuenta.ingresar(
                    normalizarCorreo(correo.text.toString()), contrasena.text.toString()
                )
                when (resultado) {
                    ResultadoOp.Ok -> {
                        limite.registrarExito()
                        contrasena.text.clear()
                        terminarInicio()
                    }
                    is ResultadoOp.Error -> {
                        // Solo las credenciales incorrectas cuentan para el bloqueo: un fallo de red no.
                        if (resultado.porCredenciales) limite.registrarFallo(SystemClock.elapsedRealtime())
                        boton.isEnabled = true
                        boton.text = "Ingresar"
                        // Si este fallo activó el bloqueo, se muestra la cuenta regresiva.
                        // Si no, se muestra el error normal.
                        if (limite.segundosRestantes(SystemClock.elapsedRealtime()) > 0) {
                            mostrarCuentaRegresiva()
                        } else {
                            mostrarError(R.id.tvError, resultado.mensaje)
                        }
                    }
                }
            }
        }
        findViewById<android.view.View>(R.id.btnGoogle).setOnClickListener { iniciarConGoogle(it) }
        findViewById<android.view.View>(R.id.tvOlvidoContrasena).setOnClickListener {
            startActivity(Intent(this, RecuperarContrasenaActivity::class.java))
        }
        findViewById<android.view.View>(R.id.tvIrRegistro).setOnClickListener {
            startActivity(Intent(this, RegistroActivity::class.java))
        }
    }

    // Trae de la nube el nombre y el correo de la cuenta y entra a Inicio.
    // Lo comparten el login con contraseña y el login con Google.
    private suspend fun terminarInicio() {
        val perfil = app.cuenta.cargarPerfil()
        if (perfil != null) {
            ajustes.aplicarPerfil(perfil)
        } else {
            ajustes.guardarPerfil(
                app.cuenta.nombreEnAuth.ifBlank { "Usuario" }, app.cuenta.correo
            )
            Toast.makeText(
                this,
                "No se pudo cargar tu perfil. Revisa tu conexión a internet.",
                Toast.LENGTH_LONG
            ).show()
        }
        app.cuenta.marcarSesionLista()
        irAInicio()
    }

    // Muestra el selector de cuentas de Google y entra con la cuenta elegida.
    private fun iniciarConGoogle(boton: android.view.View) {
        mostrarError(R.id.tvError, null)
        boton.isEnabled = false
        lifecycleScope.launch {
            when (val g = pedirCredencialGoogle(this@LoginActivity)) {
                is ResultadoGoogle.Ok -> when (val r = app.cuenta.ingresarConGoogle(g.credencial)) {
                    ResultadoOp.Ok -> terminarInicio()
                    is ResultadoOp.Error -> mostrarError(R.id.tvError, r.mensaje)
                }
                is ResultadoGoogle.Error -> mostrarError(R.id.tvError, g.mensaje)
            }
            boton.isEnabled = true
        }
    }

    // Actualiza el mensaje cada segundo ("Espera 29 segundos", "Espera 28 segundos"...)
    // y lo borra cuando termina el bloqueo.
    private fun mostrarCuentaRegresiva() {
        cuentaRegresiva?.cancel()
        cuentaRegresiva = lifecycleScope.launch {
            while (true) {
                val espera = limite.segundosRestantes(SystemClock.elapsedRealtime())
                if (espera <= 0) {
                    mostrarError(R.id.tvError, null)
                    break
                }
                val unidad = if (espera == 1) "segundo" else "segundos"
                mostrarError(R.id.tvError, "Demasiados intentos. Espera $espera $unidad")
                delay(1_000)
            }
        }
    }

    companion object {
        // Compartido por toda la app mientras el proceso esté vivo.
        private val limite = LimiteIntentos()
    }
}
