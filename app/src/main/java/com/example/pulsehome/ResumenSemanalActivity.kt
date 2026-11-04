package com.example.pulsehome

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.filtrarAlertas
import com.example.pulsehome.model.resumenDeAlertas
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.formatTime
import kotlinx.coroutines.launch

// Resumen de las alertas de los últimos 7 días, sin las variables silenciadas.
class ResumenSemanalActivity : AppCompatActivity() {

    private var ultima: com.example.pulsehome.model.AlertEvent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_resumen_semanal)

        // Tocar la última alerta abre su detalle.
        findViewById<View>(R.id.cardUltimaAlerta).setOnClickListener {
            ultima?.let { startActivity(DetalleAlertaActivity.crearIntent(this, it)) }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { render(it) }
            }
        }
    }

    private fun render(estado: DevicesUiState) {
        val visibles = filtrarAlertas(estado.alerts, ajustes.prefsNotificacion)
        val resumen = resumenDeAlertas(visibles, System.currentTimeMillis())
        ultima = resumen.ultima

        findViewById<TextView>(R.id.tvTotalAlertas).text = resumen.total.toString()
        findViewById<TextView>(R.id.tvConteoTemperatura).text =
            resumen.porVariable[SensorVariable.TEMPERATURE].toString()
        findViewById<TextView>(R.id.tvConteoHumedad).text =
            resumen.porVariable[SensorVariable.HUMIDITY].toString()
        findViewById<TextView>(R.id.tvConteoGas).text =
            resumen.porVariable[SensorVariable.GAS].toString()
        findViewById<TextView>(R.id.tvUltimaAlerta).text = resumen.ultima?.let {
            "${it.title}: ${formatNumber(it.variable, it.value)} · ${formatTime(it.measuredAtMillis)}"
        } ?: "Sin alertas por ahora"
    }
}
