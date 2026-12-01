package com.example.pulsehome

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

// Colores que se pueden elegir para el avatar.
object ColoresAvatar {
    val lista: List<Int> = listOf("#1976D2", "#1F7A4D", "#C62F3A", "#E0A100", "#7E57C2", "#00897B")
        .map { Color.parseColor(it) }
}

// Perfil: cada fila abre su pantalla. Cerrar sesión pide confirmación.
class PerfilActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_perfil)
        setupBottomNav()

        abrirAlTocar(R.id.cardCambiarCuenta, EditarCuentaActivity::class.java)
        abrirAlTocar(R.id.cardCambiarContrasena, CambiarContrasenaActivity::class.java)
        // Quien entra solo con Google no tiene contraseña propia que cambiar.
        if (app.cuenta.usaSoloGoogle) findViewById<View>(R.id.cardCambiarContrasena).visibility = View.GONE
        abrirAlTocar(R.id.cardCambiarFoto, FotoPerfilActivity::class.java)
        abrirAlTocar(R.id.cardControlNotificaciones, ConfigNotificacionesActivity::class.java)
        abrirAlTocar(R.id.cardResumenSemanal, ResumenSemanalActivity::class.java)
        abrirAlTocar(R.id.cardEstadoCuenta, EstadoCuentaActivity::class.java)
        abrirAlTocar(R.id.cardAvisoPrivacidad, AvisoPrivacidadActivity::class.java)
        // La fila "Activador del hogar" se agrega pegando la tarjeta en activity_perfil.xml.
        // findViewById devuelve null si todavía no se pegó.
        findViewById<View?>(R.id.cardActivador)?.setOnClickListener {
            startActivity(Intent(this, ActivadorActivity::class.java))
        }
        findViewById<View?>(R.id.cardGuiaInicio)?.setOnClickListener { startActivity(android.content.Intent(this, AyudaSensorActivity::class.java)) }
        findViewById<View>(R.id.cardCerrarSesion).setOnClickListener { confirmarCierreDeSesion() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { mostrarConexionSistema(it) }
            }
        }
    }

    // Los datos pueden cambiar en las pantallas hijas, por eso se leen al volver.
    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.tvNombreUsuario).text = ajustes.nombreUsuario
        findViewById<TextView>(R.id.tvRolUsuario).text = ajustes.correoUsuario
        val posicion = ajustes.colorAvatar.coerceIn(0, ColoresAvatar.lista.size - 1)
        findViewById<CardView>(R.id.cardAvatar).setCardBackgroundColor(ColoresAvatar.lista[posicion])
        findViewById<TextView>(R.id.tvInicialesPerfil).text = com.example.pulsehome.model.iniciales(ajustes.nombreUsuario)
    }

    private fun abrirAlTocar(vistaId: Int, destino: Class<*>) {
        findViewById<View>(vistaId).setOnClickListener { startActivity(Intent(this, destino)) }
    }

    private fun confirmarCierreDeSesion() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Cerrar sesión")
            .setMessage("Vas a volver a la pantalla de inicio de sesión. ¿Continuar?")
            .setPositiveButton("Cerrar sesión") { _, _ ->
                // Cierra la sesión en Firebase y borra los datos de la cuenta en este celular.
                app.cerrarSesion()
                // Se vacía la pila de pantallas para que "atrás" no regrese a la sesión cerrada.
                startActivity(
                    Intent(this, LoginActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
