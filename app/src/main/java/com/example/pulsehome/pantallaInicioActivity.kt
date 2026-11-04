package com.example.pulsehome

import android.os.Bundle
import android.widget.TextView
import android.content.Intent
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.model.AlertEvent
import com.example.pulsehome.model.SensorStatus
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.ResumenSistema
import com.example.pulsehome.ui.viewModel.estadoLabel
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.formatValue
import com.example.pulsehome.ui.viewModel.statusLabel
import com.example.pulsehome.ui.viewModel.timeAgo
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class pantallaInicioActivity : AppCompatActivity() {

    private var ultimaAlerta: AlertEvent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen(R.layout.activity_pantalla_inicio)
        setupBottomNav()
        // La guía de primer uso se muestra una sola vez; al cerrarla se pide el permiso de avisos.
        mostrarGuiaDeInicio(this, siempre = false) { pedirPermisoNotificaciones() }

        findViewById<CardView>(R.id.cardTemperatura).setOnClickListener {
            startActivity(android.content.Intent(this, DetalleTemperaturaActivity::class.java))
        }
        findViewById<CardView>(R.id.cardHumedad).setOnClickListener {
            startActivity(android.content.Intent(this, DetalleHumedadActivity::class.java))
        }
        findViewById<CardView>(R.id.cardGas).setOnClickListener {
            startActivity(android.content.Intent(this, DetalleGasActivity::class.java))
        }

        enlazarBotonSilenciarAlarma(findViewById(R.id.btnSilenciarInicio))

        // La tarjeta de última alerta abre el detalle de esa alerta.
        findViewById<CardView>(R.id.cardUltimaAlerta).setOnClickListener {
            val alerta = ultimaAlerta
            if (alerta == null) {
                Toast.makeText(this, "Aún no hay alertas", Toast.LENGTH_SHORT).show()
            } else {
                startActivity(DetalleAlertaActivity.crearIntent(this, alerta))
            }
        }

        // Casa monitoreada es la ubicación con sensores. Las otras ofrecen agregar uno.
        findViewById<View>(R.id.chipCocina).setOnClickListener { ofrecerAgregarSensor("Cocina") }
        findViewById<View>(R.id.chipPieza).setOnClickListener { ofrecerAgregarSensor("Pieza") }

        // Mientras la pantalla está visible escucha al ViewModel; al salir, deja de escuchar.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { render(it) }
            }
        }
    }

    private fun render(state: DevicesUiState) {
        val (resumen, colorResumen) = when (state.resumen) {
            ResumenSistema.HAY_ALERTAS -> "Hay alertas" to R.color.ph_alerta_texto
            ResumenSistema.TODO_EN_ORDEN -> "Todo en orden" to R.color.ph_normal_texto
            ResumenSistema.SIN_DATOS -> "Sin datos del sensor" to R.color.ph_atencion
        }
        findViewById<TextView>(R.id.tvResumenEstado).apply {
            text = resumen
            setTextColor(ContextCompat.getColor(this@pantallaInicioActivity, colorResumen))
        }
        mostrarConexionSistema(state)

        bindSensor(R.id.cardTemperatura, R.id.tvValorTemperatura, R.id.tvDetallesTemperatura,
            R.id.tvEstadoTemperatura, R.id.tvActivoTemperatura, SensorVariable.TEMPERATURE, state)
        bindSensor(R.id.cardHumedad, R.id.tvValorHumedad, R.id.tvDetallesHumedad,
            R.id.tvEstadoHumedad, R.id.tvActivoHumedad, SensorVariable.HUMIDITY, state)
        bindSensor(R.id.cardGas, R.id.tvValorGas, R.id.tvDetallesGas,
            R.id.tvEstadoGas, R.id.tvActivoGas, SensorVariable.GAS, state)

        // Con una alerta vigente se muestra la más reciente de una variable que sigue fuera de rango.
        // Si ninguna sigue en alerta, se muestra la última del historial como dato pasado.
        val lastAlert = state.alerts.firstOrNull { sensorEnAlerta(it.variable, state) } ?: state.alerts.firstOrNull()
        ultimaAlerta = lastAlert
        // Rojo solo mientras alguna variable sigue en alerta. Si ya volvió todo a la normalidad,
        // la barra se ve verde y muestra la última alerta como un dato del pasado.
        val hayAlertaAhora = state.resumen == ResumenSistema.HAY_ALERTAS
        findViewById<CardView>(R.id.cardUltimaAlerta).setCardBackgroundColor(
            ContextCompat.getColor(this, if (hayAlertaAhora) R.color.ph_alerta else R.color.ph_normal)
        )
        findViewById<TextView>(R.id.tvUltimaAlerta).text =
            if (lastAlert == null) {
                "Sin alertas por ahora"
            } else {
                val prefijo = if (hayAlertaAhora) "" else "Última alerta: "
                "$prefijo${lastAlert.title}: ${formatNumber(lastAlert.variable, lastAlert.value)} · " +
                    timeAgo(lastAlert.measuredAtMillis, System.currentTimeMillis())
            }
    }

    private fun sensorEnAlerta(variable: SensorVariable, state: DevicesUiState): Boolean =
        state.sensorNode?.statusOf(variable) == SensorStatus.ALERT

    private fun bindSensor(
        cardId: Int, valueId: Int, detailId: Int, estadoId: Int, activoId: Int,
        variable: SensorVariable, state: DevicesUiState
    ) {
        val sensor = state.sensorNode
        val status = sensor?.statusOf(variable) ?: SensorStatus.OFFLINE
        val colorRes = when (status) {
            SensorStatus.NORMAL -> R.color.ph_normal
            SensorStatus.ALERT -> R.color.ph_alerta
            SensorStatus.OFFLINE -> R.color.ph_borde
        }
        findViewById<CardView>(cardId)
            .setCardBackgroundColor(ContextCompat.getColor(this, colorRes))
        findViewById<TextView>(valueId).text = formatValue(variable, sensor?.reading)
        findViewById<TextView>(detailId).text = "Ver detalles · ${statusLabel(status)}"
        // La etiqueta de arriba a la derecha de la tarjeta sigue el estado real del sensor.
        findViewById<TextView>(estadoId).text = estadoLabel(status)
        // El punto bajo el nombre también sigue el estado real (antes decía "Activo" siempre).
        findViewById<TextView>(activoId).text =
            if (status == SensorStatus.OFFLINE) "● Inactivo" else "● Activo"
    }

    private fun ofrecerAgregarSensor(ubicacion: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(ubicacion)
            .setMessage("Todavía no hay sensores en esta ubicación. ¿Quieres agregar un dispositivo?")
            .setPositiveButton("Agregar") { _, _ ->
                startActivity(
                    Intent(this, AgregarDispositivoActivity::class.java)
                        .putExtra(AgregarDispositivoActivity.EXTRA_UBICACION, ubicacion)
                )
            }
            .setNegativeButton("Ahora no", null)
            .show()
    }

    // Android 13 o superior pide permiso para mostrar notificaciones. Se pregunta al entrar a
    // Inicio; si la persona dice que no, las alertas igual se ven dentro de la app.
    private val solicitudNotificaciones =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }

    private fun pedirPermisoNotificaciones() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            solicitudNotificaciones.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
