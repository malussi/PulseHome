package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.model.PerfilUsuario
import com.example.pulsehome.model.Rol
import com.example.pulsehome.model.errorCodigoOpcional
import com.example.pulsehome.model.errorRegistro
import com.example.pulsehome.model.generarCodigoHogar
import com.example.pulsehome.model.normalizarCorreo
import kotlinx.coroutines.launch

// Crear cuenta en Firebase Authentication. Además del nombre, el correo y la contraseña,
// el usuario elige el papel de su celular (monitor o nodo sensor simulado) y, si quiere,
// el código del hogar al que se une. Esos datos quedan en su perfil de Cloud Firestore.
class RegistroActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_registro)

        val nombre = findViewById<EditText>(R.id.etNombre)
        val correo = findViewById<EditText>(R.id.etCorreo)
        val contrasena = findViewById<EditText>(R.id.etContrasena)
        val repetir = findViewById<EditText>(R.id.etRepetirContrasena)
        agregarMostrarContrasena(contrasena, repetir)
        val codigo = findViewById<EditText>(R.id.etCodigoHogar)
        val boton = findViewById<Button>(R.id.btnCrearCuenta)

        boton.setOnClickListener {
            mostrarError(R.id.tvError, null)
            val error = errorRegistro(
                nombre.text.toString(), correo.text.toString(),
                contrasena.text.toString(), repetir.text.toString()
            ) ?: errorCodigoOpcional(codigo.text.toString())
            if (error != null) {
                mostrarError(R.id.tvError, error)
                return@setOnClickListener
            }

            val rol = if (findViewById<RadioGroup>(R.id.rgRol).checkedRadioButtonId == R.id.rbRolNodo)
                Rol.NODO_SENSOR else Rol.MONITOR
            val codigoHogar = codigo.text.toString().trim().uppercase().ifEmpty { generarCodigoHogar() }
            val perfil = PerfilUsuario(
                nombre.text.toString().trim(), normalizarCorreo(correo.text.toString()), rol, codigoHogar
            )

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
