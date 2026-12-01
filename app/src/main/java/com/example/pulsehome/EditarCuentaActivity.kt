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
import com.example.pulsehome.data.ResultadoGoogle
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.data.pedirCredencialGoogle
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
        correo.alpha = 0.6f

        findViewById<View>(R.id.btnEliminarCuenta).setOnClickListener { pedirContrasenaYEliminar() }
        findViewById<View>(R.id.btnBorrarDatos).setOnClickListener { confirmarBorrarDatos() }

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

    // Borra los dispositivos, sus lecturas y el historial de alertas, pero deja la cuenta.
    private fun confirmarBorrarDatos() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Borrar mis datos")
            .setMessage(
                "Se borrarán todos tus dispositivos, sus lecturas, sus límites y tu historial de alertas. " +
                    "Tu cuenta sigue y puedes agregar dispositivos de nuevo. No se puede deshacer."
            )
            .setPositiveButton("Borrar") { _, _ ->
                lifecycleScope.launch {
                    when (val r = app.borrado.borrarTodo()) {
                        ResultadoOp.Ok -> {
                            devicesViewModel.seleccionar(null)
                            mostrarMensaje(R.id.tvMensaje, "Tus datos se borraron", esError = false)
                        }
                        is ResultadoOp.Error -> mostrarMensaje(R.id.tvMensaje, r.mensaje, esError = true)
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Lleva a Inicio de sesión después de eliminar la cuenta, o muestra el error.
    private fun terminarEliminacion(r: ResultadoOp) {
        when (r) {
            ResultadoOp.Ok -> {
                app.cerrarSesion()
                startActivity(
                    Intent(this, LoginActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            }
            is ResultadoOp.Error -> mostrarMensaje(R.id.tvMensaje, r.mensaje, esError = true)
        }
    }

    // Las cuentas que entran con Google no tienen contraseña: se confirma eligiendo la cuenta de Google.
    private fun confirmarEliminarConGoogle() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Eliminar cuenta")
            .setMessage(
                "Se borrarán tu perfil, tus dispositivos con sus lecturas, tu historial de alertas y tu acceso. " +
                    "No se puede deshacer. Confirma con tu cuenta de Google."
            )
            .setPositiveButton("Confirmar con Google") { _, _ ->
                lifecycleScope.launch {
                    when (val g = pedirCredencialGoogle(this@EditarCuentaActivity)) {
                        is ResultadoGoogle.Ok ->
                            terminarEliminacion(
                                app.cuenta.eliminarCuentaConGoogle(g.credencial) { app.borrado.borrarTodoOFallar() }
                            )
                        is ResultadoGoogle.Error -> mostrarMensaje(R.id.tvMensaje, g.mensaje, esError = true)
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // Pide la contraseña, avisa qué se borra y elimina la cuenta con todos sus datos.
    private fun pedirContrasenaYEliminar() {
        if (app.cuenta.usaSoloGoogle) {
            confirmarEliminarConGoogle()
            return
        }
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
                "Se borrarán tu perfil, tus dispositivos con sus lecturas, tu historial de alertas y tu acceso. " +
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
                    terminarEliminacion(
                        app.cuenta.eliminarCuenta(contrasena) { app.borrado.borrarTodoOFallar() }
                    )
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
