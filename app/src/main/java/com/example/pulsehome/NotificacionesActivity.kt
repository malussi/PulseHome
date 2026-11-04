package com.example.pulsehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.etiquetaDia
import com.example.pulsehome.model.filtrarAlertas
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.formatTime
import kotlinx.coroutines.launch

// Centro de notificaciones: una tarjeta por alerta, sin las variables que el usuario silenció
// en Perfil > Control de notificaciones. Cada tarjeta abre el detalle de la alerta.
class NotificacionesActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_notificaciones)
        setupBottomNav()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { render(it) }
            }
        }
    }

    private fun render(estado: DevicesUiState) {
        mostrarConexionSistema(estado)
        val contenedor = findViewById<LinearLayout>(R.id.contenedorNotificaciones)
        contenedor.removeAllViews()
        val alertas = filtrarAlertas(estado.alerts, ajustes.prefsNotificacion)
        findViewById<View>(R.id.tvSinNotificaciones).visibility =
            if (alertas.isEmpty()) View.VISIBLE else View.GONE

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
            val fila = inflador.inflate(R.layout.item_notificacion, contenedor, false)
            fila.findViewById<TextView>(R.id.tvTituloNotificacion).text = alerta.title
            fila.findViewById<TextView>(R.id.tvDescripcionNotificacion).text =
                "Casa monitoreada · ${formatNumber(alerta.variable, alerta.value)}"
            fila.findViewById<TextView>(R.id.tvHoraNotificacion).text = formatTime(alerta.measuredAtMillis)
            fila.setOnClickListener { startActivity(DetalleAlertaActivity.crearIntent(this, alerta)) }
            contenedor.addView(fila)
        }
    }
}
