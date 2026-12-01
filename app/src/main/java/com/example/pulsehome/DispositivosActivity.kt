package com.example.pulsehome

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.ui.viewModel.DevicesUiState
import kotlinx.coroutines.launch

// Lista de dispositivos. Salen de Firestore (nombre y ubicación) y de la Realtime Database
// (conexión y última lectura), y se actualizan solos cuando el Arduino cambia algo.
class DispositivosActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_dispositivos)
        setupBottomNav()

        findViewById<android.view.View>(R.id.btnAgregarDispositivo).setOnClickListener {
            startActivity(Intent(this, AgregarDispositivoActivity::class.java))
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { mostrarDispositivos(it) }
            }
        }
    }

    // Dibuja una fila por cada dispositivo, con su estado en línea / sin conexión.
    private fun mostrarDispositivos(estado: DevicesUiState) {
        mostrarConexionSistema(estado)
        val contenedor = findViewById<LinearLayout>(R.id.contenedorPropios)
        contenedor.removeAllViews()
        val inflador = LayoutInflater.from(this)
        if (estado.devices.isEmpty()) {
            contenedor.addView(TextView(this).apply {
                text = "Aún no hay dispositivos. Agrega uno con el botón de abajo."
                setTextColor(ContextCompat.getColor(this@DispositivosActivity, R.color.ph_texto_secundario))
                textSize = 14f
                setPadding(0, 0, 0, 24)
            })
            return
        }
        for (d in estado.devices) {
            val fila = inflador.inflate(R.layout.item_dispositivo_propio, contenedor, false)
            fila.findViewById<TextView>(R.id.tvNombreDispositivo).text = d.name
            fila.findViewById<TextView>(R.id.tvDetalleDispositivo).text = "${d.location} · ${d.id}"
            val enLinea = d.connection == ConnectionStatus.CONNECTED
            fila.findViewById<TextView>(R.id.tvEstadoDispositivo).apply {
                text = if (enLinea) "En línea" else "Sin conexión"
                setTextColor(
                    ContextCompat.getColor(
                        this@DispositivosActivity,
                        if (enLinea) R.color.ph_normal_texto else R.color.ph_alerta_texto
                    )
                )
            }
            fila.setOnClickListener { startActivity(DetalleDispositivoActivity.crearIntent(this, d.id)) }
            contenedor.addView(fila)
        }
    }
}
