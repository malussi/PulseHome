package com.example.pulsehome

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.pulsehome.data.FakeDeviceRepository
import com.example.pulsehome.model.ConnectionStatus
import com.example.pulsehome.model.Device
import com.example.pulsehome.model.DeviceKind
import com.example.pulsehome.model.SensorVariable
import com.example.pulsehome.ui.viewModel.formatNumber
import com.example.pulsehome.ui.viewModel.timeAgo
import kotlinx.coroutines.launch

// Detalle de un dispositivo: los tres del sistema (datos en vivo) o uno agregado por el usuario.
class DetalleDispositivoActivity : AppCompatActivity() {

    private lateinit var idDispositivo: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupSubScreen(R.layout.activity_detalle_dispositivo)

        idDispositivo = intent.getStringExtra(EXTRA_ID).orEmpty()
        val propio = ajustes.dispositivosPropios().firstOrNull { it.id == idDispositivo }
        val esDelSistema = idDispositivo in IDS_DEL_SISTEMA
        if (propio == null && !esDelSistema) {
            finish()
            return
        }

        if (propio != null) {
            // Dispositivo agregado por el usuario: aún no tiene conexión ni lecturas.
            findViewById<TextView>(R.id.tvNombre).text = propio.nombre
            findViewById<TextView>(R.id.tvTipo).text = propio.tipo.etiqueta
            findViewById<TextView>(R.id.tvUbicacion).text = propio.ubicacion
            findViewById<TextView>(R.id.tvEstado).text = "Sin conexión"
            findViewById<TextView>(R.id.tvLectura).text = "Sin lecturas"
            findViewById<TextView>(R.id.tvIdentificador).text = propio.id
            findViewById<TextView>(R.id.tvDescripcion).text =
                "Dispositivo registrado por ti. Se podrá vincular al hogar cuando tenga hardware real."
            return
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                devicesViewModel.uiState.collect { estado ->
                    estado.devices.firstOrNull { it.id == idDispositivo }?.let { mostrar(it) }
                }
            }
        }
    }

    private fun mostrar(d: Device) {
        findViewById<TextView>(R.id.tvNombre).text =
            if (d.kind == DeviceKind.PHONE) nombreDelCelular() else d.name
        findViewById<TextView>(R.id.tvTipo).text = when (d.kind) {
            DeviceKind.SENSOR_NODE -> "Sensor de la casa (mide temperatura, humedad y gas)"
            DeviceKind.CENTRAL_NODE -> "Central de alertas (recibe los datos y avisa al familiar)"
            DeviceKind.PHONE -> "Celular con la app PulseHome"
        }
        findViewById<TextView>(R.id.tvUbicacion).text = d.location
        findViewById<TextView>(R.id.tvEstado).text =
            if (d.connection == ConnectionStatus.CONNECTED) "En línea" else "Sin conexión"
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
        findViewById<TextView>(R.id.tvDescripcion).text =
            if (d.kind == DeviceKind.SENSOR_NODE) "Los datos son simulados. En la siguiente evaluación vendrán del ESP32." else ""
    }

    companion object {
        private const val EXTRA_ID = "id_dispositivo"
        private val IDS_DEL_SISTEMA = setOf(
            FakeDeviceRepository.SENSOR_NODE_ID,
            FakeDeviceRepository.CENTRAL_NODE_ID,
            FakeDeviceRepository.PHONE_ID
        )

        fun crearIntent(contexto: Context, id: String): Intent =
            Intent(contexto, DetalleDispositivoActivity::class.java).putExtra(EXTRA_ID, id)
    }
}
