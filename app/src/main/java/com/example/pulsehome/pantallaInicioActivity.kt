package com.example.pulsehome

import android.os.Bundle
import android.widget.TextView
import android.content.Intent
import android.widget.LinearLayout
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
import com.example.pulsehome.ui.viewModel.ConexionSistema
import com.example.pulsehome.ui.viewModel.DevicesUiState
import com.example.pulsehome.ui.viewModel.ResumenSistema
import com.example.pulsehome.ui.viewModel.formatTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import com.example.pulsehome.ui.viewModel.estadoLabel
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.formatValue
import com.example.pulsehome.ui.viewModel.statusLabel
import com.example.pulsehome.ui.viewModel.textoGas
import com.example.pulsehome.ui.viewModel.timeAgo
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

        // Mientras la pantalla está visible escucha al ViewModel; al salir, deja de escuchar.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Además de los cambios de datos, se redibuja cada 15 s para que el "hace X min" avance.
                val reloj = flow { while (true) { emit(Unit); delay(15_000L) } }
                combine(devicesViewModel.uiState, reloj) { estado, _ -> estado }
                    .collect { render(it) }
            }
        }
    }

    private fun render(state: DevicesUiState) {
        val (resumen, colorResumen) = when (state.resumen) {
            ResumenSistema.HAY_ALERTAS -> "Hay alertas" to R.color.ph_alerta_texto
            ResumenSistema.HAY_AVISOS -> "Hay avisos" to R.color.ph_atencion
            ResumenSistema.TODO_EN_ORDEN -> "Todo en orden" to R.color.ph_normal_texto
            ResumenSistema.SIN_DATOS -> "Sin datos del sensor" to R.color.ph_atencion
        }
        findViewById<TextView>(R.id.tvResumenEstado).apply {
            text = resumen
            setTextColor(ContextCompat.getColor(this@pantallaInicioActivity, colorResumen))
        }
        mostrarConexionSistema(state)
        dibujarUbicaciones(state)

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
        // Si el sensor no está enviando datos, la barra muestra cuándo fue la última lectura
        // (la hora real en que midió el Arduino), en gris, para que no se confunda con un dato actual.
        val lecturaGuardada = state.sensorNode?.reading
        val sinDatosActuales = state.conexion == ConexionSistema.NODO_SIN_CONEXION ||
            state.conexion == ConexionSistema.SIN_CONEXION
        val mostrarUltimaLectura = sinDatosActuales && lecturaGuardada != null
        findViewById<CardView>(R.id.cardUltimaAlerta).setCardBackgroundColor(
            ContextCompat.getColor(
                this,
                when {
                    // Sin datos del sensor no se puede decir "sin alertas": la barra se ve gris, no verde.
                    sinDatosActuales -> R.color.ph_borde
                    hayAlertaAhora -> R.color.ph_alerta
                    else -> R.color.ph_normal
                }
            )
        )
        findViewById<TextView>(R.id.tvUltimaAlerta).text =
            if (mostrarUltimaLectura) {
                "Última lectura: ${formatTime(lecturaGuardada.measuredAtMillis)} · " +
                    timeAgo(lecturaGuardada.measuredAtMillis, System.currentTimeMillis())
            } else if (sinDatosActuales && lastAlert == null) {
                "Sin datos del sensor por ahora"
            } else if (lastAlert == null) {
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
        val palabraGas = textoGas(variable, status, sensor?.reading)
        val gasSinSenal = palabraGas == "Sin señal"
        val colorRes = if (gasSinSenal) R.color.ph_borde else when (status) {
            SensorStatus.NORMAL -> R.color.ph_normal
            SensorStatus.WARNING -> R.color.ph_aviso
            SensorStatus.ALERT -> R.color.ph_alerta
            SensorStatus.OFFLINE -> R.color.ph_borde
        }
        findViewById<CardView>(cardId)
            .setCardBackgroundColor(ContextCompat.getColor(this, colorRes))
        findViewById<TextView>(valueId).text = when {
            gasSinSenal -> "--"
            palabraGas == "Aire limpio" -> "Sin gas"
            else -> formatValue(variable, sensor?.reading)
        }
        findViewById<TextView>(detailId).text =
            "Ver detalles · " + (if (gasSinSenal) "Sensor sin señal" else statusLabel(status))
        // La etiqueta de arriba a la derecha de la tarjeta sigue el estado real del sensor.
        findViewById<TextView>(estadoId).text = palabraGas ?: estadoLabel(status)
        // El punto bajo el nombre también sigue el estado real (antes decía "Activo" siempre).
        findViewById<TextView>(activoId).text =
            if (status == SensorStatus.OFFLINE) "● Inactivo" else if (gasSinSenal) "● Sin señal" else "● Activo"
    }

    // Un chip por dispositivo, con el nombre de su habitación. Tocar un chip cambia lo que muestran
    // Inicio y los detalles. Un ⚠ marca la habitación que tiene una alerta ahora. El último chip agrega otro.
    private fun dibujarUbicaciones(state: DevicesUiState) {
        val contenedor = findViewById<LinearLayout>(R.id.contenedorUbicaciones)
        contenedor.removeAllViews()
        val elegido = state.sensorNode?.id
        for (d in state.devices) {
            val texto = if (d.hasCurrentAlert) "⚠ ${d.location}" else d.location
            contenedor.addView(crearChip(texto, d.id == elegido) { devicesViewModel.seleccionar(d.id) })
        }
        contenedor.addView(crearChip("+ Agregar", false) {
            startActivity(Intent(this, AgregarDispositivoActivity::class.java))
        })
    }

    private fun crearChip(texto: String, resaltado: Boolean, alTocar: () -> Unit): CardView {
        val densidad = resources.displayMetrics.density
        val chip = CardView(this).apply {
            radius = 24 * densidad
            cardElevation = 0f
            setCardBackgroundColor(
                ContextCompat.getColor(
                    this@pantallaInicioActivity,
                    if (resaltado) R.color.ph_primario else R.color.ph_superficie_alta
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (48 * densidad).toInt()
            ).apply { marginEnd = (8 * densidad).toInt() }
            setOnClickListener { alTocar() }
        }
        chip.addView(TextView(this).apply {
            this.text = texto
            gravity = android.view.Gravity.CENTER
            textSize = 14f
            if (resaltado) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@pantallaInicioActivity, R.color.ph_texto))
            setPadding((16 * densidad).toInt(), 0, (16 * densidad).toInt(), 0)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        })
        return chip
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
