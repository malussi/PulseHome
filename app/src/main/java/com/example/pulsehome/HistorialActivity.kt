package com.example.pulsehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.model.etiquetaDia
import com.example.pulsehome.model.filtrarAlertas
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.formatTime
import kotlinx.coroutines.launch

// Historial de alertas con filtro por variable. Cada fila abre el detalle de la alerta.
// Por ahora muestra las alertas que la app tiene en memoria; en la siguiente parte se leen
// desde Firestore con esta misma pantalla.
class HistorialActivity : AppCompatActivity() {

    private var filtro: SensorVariable? = null // null = todas
    private var ultimoEstado = DevicesUiState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_historial)
        setupBottomNav()

        val chips: List<Triple<Int, Int, SensorVariable?>> = listOf(
            Triple(R.id.chipTodos, R.id.tvChipTodos, null),
            Triple(R.id.chipTemp, R.id.tvChipTemp, SensorVariable.TEMPERATURE),
            Triple(R.id.chipGas, R.id.tvChipGas, SensorVariable.GAS),
            Triple(R.id.chipHum, R.id.tvChipHum, SensorVariable.HUMIDITY)
        )
        for ((chipId, _, variable) in chips) {
            findViewById<CardView>(chipId).setOnClickListener {
                filtro = variable
                pintarChips(chips)
                render(ultimoEstado)
            }
        }
        pintarChips(chips)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect {
                    ultimoEstado = it
                    render(it)
                }
            }
        }
    }

    // El chip elegido se ve azul y con texto blanco; los demás, grises.
    private fun pintarChips(chips: List<Triple<Int, Int, SensorVariable?>>) {
        for ((chipId, textoId, variable) in chips) {
            val activo = variable == filtro
            findViewById<CardView>(chipId).setCardBackgroundColor(
                ContextCompat.getColor(this, if (activo) R.color.ph_primario else R.color.ph_superficie)
            )
            findViewById<TextView>(textoId).setTextColor(
                ContextCompat.getColor(this, if (activo) R.color.ph_texto else R.color.ph_texto_secundario)
            )
        }
    }

    private fun render(estado: DevicesUiState) {
        mostrarConexionSistema(estado)
        val contenedor = findViewById<LinearLayout>(R.id.contenedorEventos)
        contenedor.removeAllViews()
        val alertas = filtrarAlertas(estado.alerts, ajustes.prefsNotificacion, filtro)
        findViewById<View>(R.id.tvSinEventos).visibility = if (alertas.isEmpty()) View.VISIBLE else View.GONE

        val ahora = System.currentTimeMillis()
        val inflador = LayoutInflater.from(this)
        var grupoAnterior: String? = null
        for (alerta in alertas) {
            val grupo = etiquetaDia(alerta.measuredAtMillis, ahora)
            if (grupo != grupoAnterior) {
                grupoAnterior = grupo
                val encabezado = inflador.inflate(R.layout.item_grupo_dia, contenedor, false) as TextView
                encabezado.text = grupo
                contenedor.addView(encabezado)
            }
            val fila = inflador.inflate(R.layout.item_evento, contenedor, false)
            fila.findViewById<TextView>(R.id.tvHoraEvento).text = formatTime(alerta.measuredAtMillis)
            fila.findViewById<TextView>(R.id.tvTituloEvento).text = alerta.title
            fila.findViewById<TextView>(R.id.tvDetalleEvento).text =
                "Casa monitoreada · ${formatNumber(alerta.variable, alerta.value)}"
            fila.setOnClickListener { startActivity(DetalleAlertaActivity.crearIntent(this, alerta)) }
            contenedor.addView(fila)
        }
    }
}
