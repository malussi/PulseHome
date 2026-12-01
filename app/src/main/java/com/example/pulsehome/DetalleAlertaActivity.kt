package com.example.pulsehome

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.pulsehome.model.AlertEvent
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.etiquetaDia
import com.example.pulsehome.model.LimitesAlerta
import com.example.pulsehome.model.recomendacionDeAlerta
import com.example.pulsehome.ui.viewModel.formatLimit
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.formatTime
import com.example.pulsehome.ui.viewModel.timeAgo

// Detalle de una alerta. Se abre desde Inicio, Historial y Notificaciones.
class DetalleAlertaActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_detalle_alerta)

        // Los datos llegan por el Intent. Si falta alguno o es inválido, se cierra la pantalla.
        val variable = SensorVariable.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_VARIABLE) }
        val valor = intent.getDoubleExtra(EXTRA_VALOR, Double.NaN)
        val instante = intent.getLongExtra(EXTRA_INSTANTE, 0L)
        val titulo = intent.getStringExtra(EXTRA_TITULO)?.take(60)
        if (variable == null || valor.isNaN() || instante <= 0L || titulo.isNullOrBlank()) {
            finish()
            return
        }

        val ahora = System.currentTimeMillis()
        findViewById<TextView>(R.id.tvTituloAlerta).text = titulo
        findViewById<TextView>(R.id.tvValorAlerta).text = formatNumber(variable, valor)
        findViewById<TextView>(R.id.tvCuando).text =
            "${etiquetaDia(instante, ahora)} · ${formatTime(instante)} (${timeAgo(instante, ahora)})"
        findViewById<TextView>(R.id.tvLimite).text =
            formatLimit(variable, devicesViewModel.uiState.value.sensorNode?.limites ?: LimitesAlerta.POR_DEFECTO)
        findViewById<TextView>(R.id.tvRecomendacion).text = recomendacionDeAlerta(variable, titulo, valor)

        configurarSilenciarAlarma()

        // Solo las alertas de gas ofrecen ir directo al Panel de control (alarma y umbral).
        findViewById<View>(R.id.btnIrActivador).apply {
            visibility = if (variable == SensorVariable.GAS) View.VISIBLE else View.GONE
            setOnClickListener { startActivity(Intent(this@DetalleAlertaActivity, ActivadorActivity::class.java)) }
        }
        findViewById<View>(R.id.btnVerHistorial).setOnClickListener {
            startActivity(
                Intent(this, HistorialActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        }
    }

    // Botón para silenciar la alarma sin ir al Panel de control. La lógica (visibilidad, confirmación
    // y envío de la orden) es la misma que en Inicio, por eso vive en SubScreen.kt.
    private fun configurarSilenciarAlarma() {
        enlazarBotonSilenciarAlarma(findViewById(R.id.btnSilenciarAlarma))
    }

    companion object {
        private const val EXTRA_VARIABLE = "variable"
        private const val EXTRA_VALOR = "valor"
        private const val EXTRA_INSTANTE = "instante"
        private const val EXTRA_TITULO = "titulo"

        fun crearIntent(contexto: Context, alerta: AlertEvent): Intent =
            Intent(contexto, DetalleAlertaActivity::class.java)
                .putExtra(EXTRA_VARIABLE, alerta.variable.name)
                .putExtra(EXTRA_VALOR, alerta.value)
                .putExtra(EXTRA_INSTANTE, alerta.measuredAtMillis)
                .putExtra(EXTRA_TITULO, alerta.title)
    }
}
