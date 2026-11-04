package com.example.pulsehome

import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.model.errorNombre
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

// Cambiar el nombre de la cuenta. El correo se muestra pero no se edita: es el identificador
// con el que la persona inicia sesión.
class EditarCuentaActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_editar_cuenta)

        val nombre = findViewById<EditText>(R.id.etNombre)
        val correo = findViewById<EditText>(R.id.etCorreo)
        nombre.setText(ajustes.nombreUsuario)
        correo.setText(app.cuenta.correo.ifBlank { ajustes.correoUsuario })
        correo.isEnabled = false

        findViewById<View>(R.id.btnEliminarCuenta).setOnClickListener { pedirContrasenaYEliminar() }

        findViewById<View>(R.id.btnGuardar).setOnClickListener {
            val error = errorNombre(nombre.text.toString())
            if (error != null) {
                mostrarMensaje(R.id.tvMensaje, error, esError = true)
                return@setOnClickListener
            }
            val nuevo = nombre.text.toString().trim()
            it.isEnabled = false
            lifecycleScope.launch {
                when (val r = app.cuenta.actualizarNombre(nuevo)) {
                    ResultadoOp.Ok -> {
                        ajustes.guardarPerfil(nuevo, correo.text.toString())
                        mostrarMensaje(R.id.tvMensaje, "Cambios guardados", esError = false)
                    }
                    is ResultadoOp.Error -> mostrarMensaje(R.id.tvMensaje, r.mensaje, esError = true)
                }
                it.isEnabled = true
            }
        }
    }

    // Pide la contraseña, avisa qué se borra y elimina la cuenta con todos sus datos.
    private fun pedirContrasenaYEliminar() {
        val campo = EditText(this).apply {
            hint = "Tu contraseña"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(64))
        }
        val margen = (20 * resources.displayMetrics.density).toInt()
        val contenedor = FrameLayout(this).apply {
            setPadding(margen, margen / 2, margen, 0)
            addView(campo)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Eliminar cuenta")
            .setMessage(
                "Se borrarán tu perfil, tu historial de alertas y tu acceso. " +
                    "No se puede deshacer. Escribe tu contraseña para confirmar."
            )
            .setView(contenedor)
            .setPositiveButton("Eliminar") { _, _ ->
                val contrasena = campo.text.toString()
                if (contrasena.isEmpty()) {
                    mostrarMensaje(R.id.tvMensaje, "Escribe tu contraseña para eliminar la cuenta", esError = true)
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    when (val r = app.cuenta.eliminarCuenta(contrasena)) {
                        ResultadoOp.Ok -> {
                            app.cerrarSesion()
                            startActivity(
                                Intent(this@EditarCuentaActivity, LoginActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            )
                        }
                        is ResultadoOp.Error -> mostrarMensaje(R.id.tvMensaje, r.mensaje, esError = true)
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
