package com.example.pulsehome

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.data.ResultadoOp
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.timeAgo
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

// Detalle de un dispositivo de la Realtime Database, con su última lectura en vivo.
class DetalleDispositivoActivity : AppCompatActivity() {

    private lateinit var idDispositivo: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_detalle_dispositivo)

        idDispositivo = intent.getStringExtra(EXTRA_ID).orEmpty()
        // Los dispositivos vienen de Firestore (nombre y ubicación) y de la Realtime Database (lecturas).
        if (idDispositivo.isEmpty()) {
            finish()
            return
        }

        findViewById<android.view.View>(R.id.btnEliminarDispositivo).setOnClickListener { confirmarEliminar() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { estado ->
                    estado.devices.firstOrNull { it.id == idDispositivo }?.let { mostrar(it) }
                }
            }
        }
    }

    // Pregunta antes de borrar: se pierden las lecturas, el historial y los límites de este dispositivo.
    private fun confirmarEliminar() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Eliminar dispositivo")
            .setMessage(
                "Se borrarán sus lecturas, su historial y sus límites de alerta. " +
                    "Las alertas que ya están en tu historial se conservan. No se puede deshacer."
            )
            .setPositiveButton("Eliminar") { _, _ -> eliminar() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun eliminar() {
        val boton = findViewById<android.view.View>(R.id.btnEliminarDispositivo)
        boton.isEnabled = false
        lifecycleScope.launch {
            when (val r = app.borrado.eliminarDispositivo(idDispositivo)) {
                ResultadoOp.Ok -> {
                    devicesViewModel.seleccionar(null)
                    Toast.makeText(this@DetalleDispositivoActivity, "Dispositivo eliminado", Toast.LENGTH_SHORT).show()
                    finish()
                }
                is ResultadoOp.Error -> {
                    boton.isEnabled = true
                    Toast.makeText(this@DetalleDispositivoActivity, r.mensaje, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun mostrar(d: Device) {
        findViewById<TextView>(R.id.tvNombre).text = d.name
        findViewById<TextView>(R.id.tvTipo).text = "Sensor (mide temperatura, humedad y gas)"
        findViewById<TextView>(R.id.tvUbicacion).text = d.location
        // El estado lleva color: verde si está en línea, ámbar si no llegan lecturas.
        val enLinea = d.connection == ConnectionStatus.CONNECTED
        findViewById<TextView>(R.id.tvEstado).apply {
            text = if (enLinea) "En línea" else "Sin conexión"
            setTextColor(androidx.core.content.ContextCompat.getColor(
                this@DetalleDispositivoActivity, if (enLinea) R.color.ph_normal_texto else R.color.ph_atencion
            ))
        }
        findViewById<TextView>(R.id.tvIdentificador).text = d.id

        val lectura = d.reading
        findViewById<TextView>(R.id.tvLectura).text = if (lectura == null) {
            "Sin lecturas"
        } else {
            "${formatNumber(SensorVariable.TEMPERATURE, lectura.temperatureCelsius)} · " +
                "${formatNumber(SensorVariable.HUMIDITY, lectura.relativeHumidity)} humedad · " +
                "${formatNumber(SensorVariable.GAS, lectura.gasPercent)} gas " +
                "(${timeAgo(lectura.measuredAtMillis, System.currentTimeMillis())})"
        }
        findViewById<TextView>(R.id.tvSenalWifi).text = textoSenalWifi(d.reading?.wifiDbm)
        findViewById<TextView>(R.id.tvDescripcion).text =
            "El sensor envía sus lecturas por internet cada pocos segundos. Si pasan más de 30 segundos sin " +
                "recibir ninguna, el dispositivo aparece como Sin conexión."
    }

    // Convierte los dBm del Wi-Fi en una palabra que se entienda. Cuanto más cerca de 0, mejor la señal.
    private fun textoSenalWifi(dbm: Int?): String = when {
        dbm == null -> "Sin dato"
        dbm >= -60 -> "Buena ($dbm dBm)"
        dbm >= -70 -> "Aceptable ($dbm dBm)"
        dbm >= -80 -> "Débil ($dbm dBm). Acerca el sensor al router"
        else -> "Muy débil ($dbm dBm). Acerca el sensor al router"
    }

    companion object {
        private const val EXTRA_ID = "id_dispositivo"

        fun crearIntent(contexto: Context, id: String): Intent =
            Intent(contexto, DetalleDispositivoActivity::class.java).putExtra(EXTRA_ID, id)
    }
}
